package dev.zyzy.jev.city.build;

import dev.zyzy.jev.city.CityRegistryState;
import dev.zyzy.jev.city.LoadedBlockView;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.security.MessageDigest;
import java.util.*;
import net.minecraft.block.*;
import net.minecraft.block.enums.BedPart;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.nbt.*;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Property;
import net.minecraft.state.property.Properties;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.*;
import net.minecraft.world.World;

/** One audited vanilla house. Produces no placement, task, navigation, inventory or population changes. */
public final class VanillaHousePreview {
    public static final Identifier TEMPLATE=Identifier.ofVanilla("village/plains/houses/plains_small_house_1");
    public static final String HOUSE_HASH="0b81243ffc93fa65a644cb36c9b02ee2cb0a8bff5977242f71fc0c523f21c6a3";
    private static final Map<String,String> RECIPES=Map.of(
            "oak_planks","ac38d8fa60ecb5be436b85489fdbd8b39da5d21c1c97771d33277093bc613a2f",
            "oak_stairs","ea04f411208f746a0c175bc02c6930fb90bda44b60f02342d51c9c3782e3be75",
            "oak_door","690e573c0779775f0334f0f9931e5105f70f4c0f0dfca2268c707188538ba7e2",
            "white_bed","1102703e4473fe62cdd2f9959af935db877dd8fbd9eaaaa20292d2ab062405a7",
            "glass_pane","3b318aadaeb9bc3582509e32b6f4aad55b6243ed3d206bfe641e2dc3e7db65ea",
            "glass","20b7b0e6ebf7a8e821bad3fc4a8fea89b7bf91624ca5c9f21e9c25dcd8a48a56",
            "torch","cd103960536ef1467d537194703c63d1cf7e6ae97e0e5cdf17631104e34160ef",
            "stick","66eefc0e1e1ff5440e874c7497810324e3c5e619675c6bb6b84ce3383eb4195d");
    private static final Map<String,Integer> MATERIALS=Map.of("minecraft:cobblestone",43,"minecraft:oak_planks",34,
            "minecraft:oak_stairs",50,"minecraft:stripped_oak_log",16,"minecraft:glass_pane",3,
            "minecraft:torch",3,"minecraft:oak_door",1,"minecraft:white_bed",1);
    private VanillaHousePreview(){}

    /** Only bytes already read from the selected source; caller mutations cannot change a compiled request. */
    public record Input(byte[] house,Map<String,byte[]> recipes,boolean generatedOverride,String source){
        public Input{house=house.clone();var copy=new TreeMap<String,byte[]>();recipes.forEach((k,v)->copy.put(k,v.clone()));recipes=Collections.unmodifiableMap(copy);Objects.requireNonNull(source);}
        @Override public byte[] house(){return house.clone();}
        @Override public Map<String,byte[]> recipes(){var copy=new TreeMap<String,byte[]>();recipes.forEach((k,v)->copy.put(k,v.clone()));return Collections.unmodifiableMap(copy);}
    }
    /** Bounded current-world reads only. A reason prevents all block/entity reads for this request. */
    public interface Site {
        String unavailable(BlockPos position);
        BlockState block(BlockPos position);
        boolean supports(BlockPos position);
        boolean hasEntity(Box box);
    }
    public record Target(BlockPos local,BlockPos offset,BlockState state){public Target{local=local.toImmutable();offset=offset.toImmutable();}}
    public record Pair(String item,List<BlockPos> positions){public Pair{positions=List.copyOf(positions);}}
    public record RecipeBatch(int batches,int produced,int surplus){}
    public record Plan(String source,String templateSha256,String rotation,List<Target> targets,List<Pair> pairs,
                       Map<String,Integer> materials,Map<String,RecipeBatch> recipeBatches,Map<String,String> recipeSources,
                       BlockPos entranceFeet,List<BlockPos> emptyCells,List<BlockPos> foundations){
        public Plan{targets=List.copyOf(targets);pairs=List.copyOf(pairs);materials=Map.copyOf(materials);
            recipeBatches=Map.copyOf(recipeBatches);recipeSources=Map.copyOf(recipeSources);emptyCells=List.copyOf(emptyCells);foundations=List.copyOf(foundations);}
    }
    public record Problem(BlockPos position,String reason){public Problem{position=position.toImmutable();}}
    public record Preview(Plan plan,List<Problem> problems,boolean geometryFits,boolean constructionAuthorized){public Preview{problems=List.copyOf(problems);}}

    public static Preview preview(Input input,Site site,BlockPos anchor,String rotation,String mirror){
        if(!"NONE".equals(mirror))throw invalid("mirror-unsupported");
        var turn=switch(rotation){case "R0"->BlockRotation.NONE;case "R90"->BlockRotation.CLOCKWISE_90;
            case "R180"->BlockRotation.CLOCKWISE_180;case "R270"->BlockRotation.COUNTERCLOCKWISE_90;default->throw invalid("rotation-unsupported");};
        Plan plan=compile(input,turn,rotation);var problems=new ArrayList<Problem>();
        var positions=new LinkedHashSet<BlockPos>();plan.emptyCells().forEach(p->positions.add(p.add(anchor)));
        plan.foundations().forEach(p->positions.add(p.add(anchor)));positions.add(plan.entranceFeet().add(anchor));positions.add(plan.entranceFeet().up().add(anchor));positions.add(plan.entranceFeet().down().add(anchor));
        for(var p:positions){var unavailable=site.unavailable(p);if(unavailable!=null)problems.add(new Problem(p,unavailable));}
        if(!problems.isEmpty())return new Preview(plan,problems,false,false);
        for(var p:plan.emptyCells())if(!site.block(p.add(anchor)).isAir())problems.add(new Problem(p.add(anchor),"conflict:occupied-no-clearing"));
        for(var p:plan.foundations())if(!site.supports(p.add(anchor)))problems.add(new Problem(p.add(anchor),"unsupported:existing-foundation-required"));
        var entry=plan.entranceFeet().add(anchor);
        if(!site.block(entry).isAir()||!site.block(entry.up()).isAir()||!site.supports(entry.down()))problems.add(new Problem(entry,"conflict:entrance-standing-space"));
        int minX=plan.emptyCells().stream().mapToInt(BlockPos::getX).min().orElseThrow(),maxX=plan.emptyCells().stream().mapToInt(BlockPos::getX).max().orElseThrow();
        int minZ=plan.emptyCells().stream().mapToInt(BlockPos::getZ).min().orElseThrow(),maxZ=plan.emptyCells().stream().mapToInt(BlockPos::getZ).max().orElseThrow();
        if(site.hasEntity(new Box(Vec3d.of(anchor.add(minX,0,minZ)),Vec3d.of(anchor.add(maxX+1,7,maxZ+1))))||site.hasEntity(new Box(entry).stretch(0,1,0)))problems.add(new Problem(anchor,"conflict:entity-occupancy"));
        return new Preview(plan,problems,problems.isEmpty(),false);
    }

    private static Plan compile(Input input,BlockRotation rotation,String label){
        if(input.generatedOverride())throw invalid("generated-template-override");
        var raw=input.house();if(raw.length>262144||!sha(raw).equals(HOUSE_HASH))throw invalid("template-source-mismatch");
        var recipes=input.recipes();if(!recipes.keySet().equals(RECIPES.keySet()))throw invalid("recipe-set-mismatch");
        var recipeSources=new TreeMap<String,String>();for(var entry:RECIPES.entrySet()){
            var bytes=recipes.get(entry.getKey());if(bytes.length>8192||!sha(bytes).equals(entry.getValue()))throw invalid("recipe-source-mismatch");
            recipeSources.put(entry.getKey(),new String(bytes,java.nio.charset.StandardCharsets.UTF_8));
        }
        NbtCompound root;try{root=NbtIo.readCompressed(new ByteArrayInputStream(raw),NbtSizeTracker.of(1048576));}catch(IOException malformed){throw invalid("template-nbt-invalid");}
        if(root.getInt("DataVersion")!=3955||root.contains("palettes")||!root.getList("entities",10).isEmpty())throw invalid("template-shape-unsupported");
        var size=root.getList("size",3);if(size.size()!=3||size.getInt(0)!=7||size.getInt(1)!=7||size.getInt(2)!=7)throw invalid("template-size-mismatch");
        var palette=root.getList("palette",10);var blocks=root.getList("blocks",10);if(palette.size()!=24||blocks.size()!=343)throw invalid("template-layout-mismatch");
        var states=new ArrayList<BlockState>();for(int i=0;i<palette.size();i++)states.add(state(palette.getCompound(i)));
        var targets=new ArrayList<Target>();var empty=new ArrayList<BlockPos>();var foundations=new ArrayList<BlockPos>();var seen=new HashSet<BlockPos>();var material=new TreeMap<String,Integer>();
        for(int i=0;i<blocks.size();i++){
            var row=blocks.getCompound(i);var p=row.getList("pos",3);if(p.size()!=3)throw invalid("template-position-invalid");
            var local=new BlockPos(p.getInt(0),p.getInt(1),p.getInt(2));if(local.getX()<0||local.getX()>6||local.getY()<0||local.getY()>6||local.getZ()<0||local.getZ()>6||!seen.add(local))throw invalid("template-position-invalid");
            int index=row.getInt("state");if(index<0||index>=states.size())throw invalid("template-state-invalid");var s=states.get(index);
            if(s.isOf(Blocks.JIGSAW)){
                String expected=local.equals(new BlockPos(0,0,3))?"minecraft:oak_stairs[facing=east,half=bottom,shape=straight,waterlogged=false]":local.equals(new BlockPos(3,0,3))?"minecraft:oak_planks":null;
                if(expected==null||!row.getCompound("nbt").getString("final_state").equals(expected))throw invalid("jigsaw-unsupported");
                s=local.getX()==0?Blocks.OAK_STAIRS.getDefaultState().with(Properties.HORIZONTAL_FACING,Direction.EAST):Blocks.OAK_PLANKS.getDefaultState();
            }else if(row.contains("nbt")&&(!s.isOf(Blocks.WHITE_BED)||!row.getCompound("nbt").getKeys().equals(Set.of("id"))||!row.getCompound("nbt").getString("id").equals("minecraft:bed")))throw invalid("template-nbt-unsupported");
            var rotated=local.rotate(rotation);empty.add(rotated);if(s.isAir())continue;
            var item=item(s);s=s.rotate(rotation);targets.add(new Target(local,rotated,s));
            if(local.getY()==0)foundations.add(rotated.down());
            if(!(s.isOf(Blocks.WHITE_BED)&&s.get(BedBlock.PART)==BedPart.HEAD)&&!(s.isOf(Blocks.OAK_DOOR)&&s.get(DoorBlock.HALF)==DoubleBlockHalf.UPPER))material.merge(item,1,Integer::sum);
        }
        if(targets.size()!=153||!material.equals(MATERIALS))throw invalid("template-material-mismatch");
        var byPosition=new HashMap<BlockPos,BlockState>();for(var b:targets)byPosition.put(b.offset(),b.state());var pairs=new ArrayList<Pair>();
        for(var b:targets){var s=b.state();if(s.isOf(Blocks.WHITE_BED)&&s.get(BedBlock.PART)==BedPart.FOOT){var head=b.offset().offset(s.get(BedBlock.FACING));
                if(!s.with(BedBlock.PART,BedPart.HEAD).equals(byPosition.get(head)))throw invalid("bed-pair-invalid");pairs.add(new Pair("minecraft:white_bed",List.of(b.offset(),head)));}
            if(s.isOf(Blocks.OAK_DOOR)&&s.get(DoorBlock.HALF)==DoubleBlockHalf.LOWER){var upper=b.offset().up();if(!s.with(DoorBlock.HALF,DoubleBlockHalf.UPPER).equals(byPosition.get(upper)))throw invalid("door-pair-invalid");pairs.add(new Pair("minecraft:oak_door",List.of(b.offset(),upper)));}}
        if(pairs.size()!=2)throw invalid("template-pairs-invalid");
        return new Plan(input.source(),HOUSE_HASH,label,targets,pairs,material,Map.of("oak_stairs",new RecipeBatch(13,52,2),"oak_door",new RecipeBatch(1,3,2),
                "white_bed",new RecipeBatch(1,1,0),"glass_pane",new RecipeBatch(1,16,13),"torch",new RecipeBatch(1,4,1)),recipeSources,new BlockPos(-1,0,3).rotate(rotation),empty,foundations);
    }
    private static String item(BlockState state){
        if(state.isOf(Blocks.COBBLESTONE)||state.isOf(Blocks.OAK_PLANKS)||state.isOf(Blocks.OAK_STAIRS)||state.isOf(Blocks.STRIPPED_OAK_LOG)||state.isOf(Blocks.GLASS_PANE)||state.isOf(Blocks.OAK_DOOR)||state.isOf(Blocks.WHITE_BED))return Registries.BLOCK.getId(state.getBlock()).toString();
        if(state.isOf(Blocks.WALL_TORCH))return "minecraft:torch";throw invalid("block-material-unsupported");
    }
    private static BlockState state(NbtCompound nbt){
        var id=Identifier.tryParse(nbt.getString("Name"));var block=id==null?null:Registries.BLOCK.getOrEmpty(id).orElse(null);if(block==null)throw invalid("block-unknown");
        var state=block.getDefaultState();var properties=nbt.getCompound("Properties");
        if(!properties.getKeys().equals(state.getProperties().stream().map(Property::getName).collect(java.util.stream.Collectors.toSet())))throw invalid("block-properties-incomplete");
        for(var key:properties.getKeys())state=with(state,block.getStateManager().getProperty(key),properties.getString(key));return state;
    }
    private static <T extends Comparable<T>> BlockState with(BlockState state,Property<T> property,String value){if(property==null)throw invalid("block-property-unknown");return state.with(property,property.parse(value).orElseThrow(()->invalid("block-property-invalid")));}
    private static String sha(byte[] bytes){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}catch(java.security.NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}}
    private static IllegalArgumentException invalid(String reason){return new IllegalArgumentException("house-preview-"+reason);}

    /** Live adapter reads only existing chunks and existing city edit scope; no registration or automatic site selection. */
    public static Map<String,Object> inspect(ServerWorld world,String cityName,BlockPos anchor,String rotation){
        if(!world.getServer().isOnThread()||!world.getRegistryKey().equals(World.OVERWORLD))throw invalid("overworld-server-thread-required");
        var registry=CityRegistryState.lookup(world);var city=registry==null?null:registry.find(cityName);
        if(registry==null||!registry.writable()||city==null)throw invalid("city-unavailable");
        if(!city.style().equals("plains")||city.styleFallback())throw invalid("city-style-unsupported");
        Input input;try{
            var manager=world.getServer().getResourceManager();var resource=manager.getResource(Identifier.ofVanilla("structure/"+TEMPLATE.getPath()+".nbt")).orElseThrow(()->invalid("template-missing"));
            byte[] house;try(var in=resource.getInputStream()){house=in.readNBytes(262145);}
            var recipes=new TreeMap<String,byte[]>();for(var name:RECIPES.keySet())try(var in=manager.open(Identifier.ofVanilla("recipe/"+name+".json"))){recipes.put(name,in.readNBytes(8193));}
            input=new Input(house,recipes,Files.exists(world.getStructureTemplateManager().getTemplatePath(TEMPLATE,".nbt"),LinkOption.NOFOLLOW_LINKS),resource.getPackId());
        }catch(IOException failure){throw invalid("resource-unavailable");}
        var loaded=new LoadedBlockView(world);var site=new Site(){
            public String unavailable(BlockPos p){
                if(world.isOutOfHeightLimit(p)||!world.getWorldBorder().contains(p))return "conflict:world-boundary";
                if(!city.allowsEdit(p))return "unknown:outside-existing-city-edit-scope";
                if(registry.all().stream().anyMatch(c->!c.id().equals(city.id())&&c.contains(p)))return "conflict:other-city";
                if(city.barrels().contains(p)||registry.cropPlots(city.id()).stream().anyMatch(c->c.pos().equals(p)))return "conflict:registered-facility";
                if(!world.isChunkLoaded(p)||world.getChunkManager().getWorldChunk(p.getX()>>4,p.getZ()>>4)==null)return "unknown:unloaded";
                return null;
            }
            public BlockState block(BlockPos p){return loaded.getBlockState(p);}
            public boolean supports(BlockPos p){var s=block(p);return !s.isOf(Blocks.MAGMA_BLOCK)&&s.getFluidState().isEmpty()&&!s.hasBlockEntity()&&s.isSideSolidFullSquare(loaded,p,Direction.UP);}
            public boolean hasEntity(Box box){return !world.getOtherEntities(null,box,e->!e.isRemoved()).isEmpty();}
        };
        var answer=preview(input,site,anchor,rotation,"NONE");if(!loaded.complete())throw invalid("loaded-view-changed");
        var result=new LinkedHashMap<String,Object>();result.put("template",TEMPLATE.toString());result.put("version","1.21.1");result.put("source",answer.plan().source());result.put("sha256",HOUSE_HASH);
        result.put("rotation",rotation);result.put("mirror","NONE");result.put("city",city.id().toString());result.put("dimension",world.getRegistryKey().getValue().toString());result.put("observedTick",world.getTime());result.put("anchor",coordinates(anchor));
        result.put("templateCompiled",true);result.put("geometryFitsWithinExistingEditScope",answer.geometryFits());result.put("constructionAuthorized",false);
        result.put("problems",answer.problems().stream().map(p->Map.of("position",coordinates(p.position()),"reason",p.reason())).toList());
        result.put("materials",answer.plan().materials());result.put("targetBlocks",153);result.put("finishedItems",151);result.put("rawPaletteOnly",true);result.put("mossifyApplied",false);
        result.put("targets",answer.plan().targets().stream().map(b->Map.of("local",coordinates(b.local()),"offset",coordinates(b.offset()),"state",b.state().toString())).toList());
        result.put("pairs",answer.plan().pairs().stream().map(p->Map.of("item",p.item(),"offsets",p.positions().stream().map(VanillaHousePreview::coordinates).toList())).toList());
        result.put("entranceFeetOffset",coordinates(answer.plan().entranceFeet()));result.put("recipeBatches",answer.plan().recipeBatches());result.put("verifiedRecipeJson",answer.plan().recipeSources());
        result.put("candidateStages",List.of("existing-authorized-support-required","foundation-and-structural-shell","supported-decoration","whole-door-and-bed-pairs"));
        result.put("scope","Read-only local geometry, not a construction permit, route, usable POI, settlement or autonomous building decision. No clearing, placement, entities, money, inventory or navigation changes.");
        result.put("unknownCosts",List.of("raw-resource-availability","tools-and-durability","fuel-and-workstations","transport-and-wages","earthworks-and-foundation-additions","road-connection","resident-poi-and-full-path"));
        return Collections.unmodifiableMap(result);
    }
    private static List<Integer> coordinates(BlockPos p){return List.of(p.getX(),p.getY(),p.getZ());}
}
