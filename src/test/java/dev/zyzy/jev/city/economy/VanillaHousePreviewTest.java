package dev.zyzy.jev.city.economy;

import dev.zyzy.jev.city.build.VanillaHousePreview;
import java.util.*;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class VanillaHousePreviewTest {
    @Test void realVanillaHouseHasFourWholeRotationsAndOneDoorAndBed() throws Throwable {run("realVanillaHouseHasFourWholeRotationsAndOneDoorAndBed");}
    @Test void sourceOverridesAndUnknownTransformsFailBeforeWorldReads() throws Throwable {run("sourceOverridesAndUnknownTransformsFailBeforeWorldReads");}
    @Test void readOnlySiteReportsObstaclesUnknownAndEntityWithoutClearingThem() throws Throwable {run("readOnlySiteReportsObstaclesUnknownAndEntityWithoutClearingThem");}
    private void run(String name)throws Throwable{EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.VanillaHousePreviewChecks",name);}
}

class VanillaHousePreviewChecks {
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();}
    private byte[] vanillaResource(String name) throws java.io.IOException {
        try (var stream = getClass().getResourceAsStream("/data/minecraft/" + name)) {
            assertNotNull(stream, "Missing vanilla resource " + name);
            return stream.readAllBytes();
        }
    }
    private VanillaHousePreview.Input input() throws Exception {
        byte[] house = vanillaResource("structure/village/plains/houses/plains_small_house_1.nbt");
        var recipes = new LinkedHashMap<String, byte[]>();
        for (var item : List.of("oak_planks","oak_stairs","oak_door","white_bed","glass_pane","glass","torch","stick"))
            recipes.put(item, vanillaResource("recipe/" + item + ".json"));
        return new VanillaHousePreview.Input(house, recipes, false, "actual-local-1.21.1-jar");
    }
    private static class Site implements VanillaHousePreview.Site {
        final Map<BlockPos,BlockState> occupied=new HashMap<>();String unavailable;boolean entity;int reads;
        public String unavailable(BlockPos p){return unavailable;}
        public BlockState block(BlockPos p){reads++;return occupied.getOrDefault(p,p.getY()<64?Blocks.STONE.getDefaultState():Blocks.AIR.getDefaultState());}
        public boolean supports(BlockPos p){return block(p).isOf(Blocks.STONE);}
        public boolean hasEntity(Box box){return entity;}
    }
    void realVanillaHouseHasFourWholeRotationsAndOneDoorAndBed()throws Exception{
        var source=input();var origin=new BlockPos(0,64,0);
        for(var turn:List.of("R0","R90","R180","R270")){
            var site=new Site();var preview=VanillaHousePreview.preview(source,site,origin,turn,"NONE");
            assertTrue(preview.geometryFits());assertEquals(153,preview.plan().targets().size());
            assertEquals(151,preview.plan().materials().values().stream().mapToInt(Integer::intValue).sum());
            assertEquals(1,preview.plan().materials().get("minecraft:oak_door"));assertEquals(1,preview.plan().materials().get("minecraft:white_bed"));
            assertEquals(50,preview.plan().materials().get("minecraft:oak_stairs"));assertEquals(2,preview.plan().pairs().size());
            assertTrue(preview.plan().pairs().stream().allMatch(p->p.positions().size()==2));
            assertFalse(preview.plan().targets().stream().anyMatch(b->b.state().isOf(Blocks.JIGSAW)));
            assertEquals(2,preview.plan().recipeBatches().get("oak_stairs").surplus());
            assertEquals(13,preview.plan().recipeBatches().get("glass_pane").surplus());
            var stair=preview.plan().targets().stream().filter(b->b.local().equals(new BlockPos(0,0,3))).findFirst().orElseThrow();
            assertEquals(switch(turn){case "R0"->new BlockPos(0,0,3);case "R90"->new BlockPos(-3,0,0);case "R180"->new BlockPos(0,0,-3);default->new BlockPos(3,0,0);},stair.offset());
            assertEquals(switch(turn){case "R0"->"east";case "R90"->"south";case "R180"->"west";default->"north";},stair.state().get(net.minecraft.state.property.Properties.HORIZONTAL_FACING).asString());
            assertTrue(site.occupied.isEmpty());assertFalse(preview.constructionAuthorized());
        }
    }
    void sourceOverridesAndUnknownTransformsFailBeforeWorldReads()throws Exception{
        var input=input();var site=new Site();
        assertThrows(IllegalArgumentException.class,()->VanillaHousePreview.preview(new VanillaHousePreview.Input(input.house(),input.recipes(),true,input.source()),site,BlockPos.ORIGIN,"R0","NONE"));
        byte[] changed=input.house();changed[changed.length-1]^=1;
        assertThrows(IllegalArgumentException.class,()->VanillaHousePreview.preview(new VanillaHousePreview.Input(changed,input.recipes(),false,input.source()),site,BlockPos.ORIGIN,"R0","NONE"));
        assertThrows(IllegalArgumentException.class,()->VanillaHousePreview.preview(input,site,BlockPos.ORIGIN,"R45","NONE"));
        assertThrows(IllegalArgumentException.class,()->VanillaHousePreview.preview(input,site,BlockPos.ORIGIN,"R0","FRONT_BACK"));
        var badRecipes=new HashMap<>(input.recipes());badRecipes.put("oak_stairs",new byte[]{1});
        assertThrows(IllegalArgumentException.class,()->VanillaHousePreview.preview(new VanillaHousePreview.Input(input.house(),badRecipes,false,input.source()),site,BlockPos.ORIGIN,"R0","NONE"));
        assertEquals(0,site.reads);
    }
    void readOnlySiteReportsObstaclesUnknownAndEntityWithoutClearingThem()throws Exception{
        var input=input();var origin=new BlockPos(0,64,0);var site=new Site();site.occupied.put(origin.up(2),Blocks.CHEST.getDefaultState());
        assertFalse(VanillaHousePreview.preview(input,site,origin,"R0","NONE").geometryFits());assertEquals(Blocks.CHEST.getDefaultState(),site.occupied.get(origin.up(2)));
        site=new Site();site.unavailable="unknown:unloaded";var unknown=VanillaHousePreview.preview(input,site,origin,"R0","NONE");
        assertFalse(unknown.geometryFits());assertEquals(0,site.reads);assertTrue(unknown.problems().stream().anyMatch(p->p.reason().equals("unknown:unloaded")));
        site=new Site();site.entity=true;assertFalse(VanillaHousePreview.preview(input,site,origin,"R0","NONE").geometryFits());
        // The audited NBT has a cobblestone foundation at local (1,0,2); corner (0,0,0) is air.
        site=new Site();site.occupied.put(origin.add(1,-1,2),Blocks.AIR.getDefaultState());
        var missing=VanillaHousePreview.preview(input,site,origin,"R0","NONE");assertFalse(missing.geometryFits());assertTrue(missing.problems().stream().anyMatch(p->p.reason().contains("foundation")));
    }
}
