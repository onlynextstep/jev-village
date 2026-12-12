package dev.zyzy.jev.city.durability;

import net.minecraft.nbt.*;
import net.minecraft.util.Identifier;
import java.io.IOException;
import java.util.*;

/** Pure bounded NBT projection. No registries, live stacks, entities or world access.
 * Item validity/ancestry still requires the current-map journal's historical image.
 * An absent UUID in this projection alone is never a terminal or disk-save proof.
 */
public final class FoodEndpointSnapshot {
    private FoodEndpointSnapshot() {}
    public record Cell(int x,int y,int z) {}
    public record Position(double x,double y,double z) {}
    public record Endpoint(FoodEndpointReceipt receipt,FoodInventoryImage image) {}
    public record BirthEndpoint(FoodEndpointBirth birth,FoodInventoryImage image) {}
    public record CancellationEndpoint(FoodBirthCancellation cancellation,FoodInventoryImage image) {}
    public record Projection(List<Endpoint> endpoints,Set<UUID> entities,Set<Cell> blockEntities,Map<UUID,Position> positions,List<BirthEndpoint> births,List<CancellationEndpoint> cancellations,FoodScatterGroupProjection.Projection scatterItems) {
        public Projection(List<Endpoint> endpoints,Set<UUID> entities,Set<Cell> blockEntities,Map<UUID,Position> positions,List<BirthEndpoint> births,List<CancellationEndpoint> cancellations) {
            this(endpoints,entities,blockEntities,positions,births,cancellations,FoodScatterGroupProjection.Projection.EMPTY);
        }
        public Projection(List<Endpoint> endpoints,Set<UUID> entities,Set<Cell> blockEntities,Map<UUID,Position> positions) {
            this(endpoints,entities,blockEntities,positions,List.of());
        }
        public Projection(List<Endpoint> endpoints,Set<UUID> entities,Set<Cell> blockEntities,Map<UUID,Position> positions,List<BirthEndpoint> births) {
            this(endpoints,entities,blockEntities,positions,births,List.of());
        }
        public Projection {
            endpoints=List.copyOf(endpoints);births=List.copyOf(births);cancellations=List.copyOf(cancellations);entities=Set.copyOf(entities);blockEntities=Set.copyOf(blockEntities);positions=Map.copyOf(positions);Objects.requireNonNull(scatterItems);
        }
    }
    private static final int MAX_ENTITIES=4096,MAX_BLOCK_ENTITIES=4096,MAX_ENDPOINTS=256,MAX_DEPTH=64;
    public static Projection capture(String dimension,String storageType,int chunkX,int chunkZ,byte[] payload,boolean deletion) {
        return capture(dimension,storageType,chunkX,chunkZ,payload,deletion,FoodScatterGroupProjection.Scope.EMPTY);
    }
    public static Projection capture(String dimension,String storageType,int chunkX,int chunkZ,byte[] payload,boolean deletion,FoodScatterGroupProjection.Scope scatterScope) {
        Objects.requireNonNull(scatterScope);
        var dimensionId=dimension==null?null:Identifier.tryParse(dimension);
        if(dimensionId==null || !dimension.equals(dimensionId.toString()) || !Set.of("chunk","entities").contains(storageType))throw invalid();
        if(deletion){if(payload==null || payload.length!=0)throw invalid();return new Projection(List.of(),Set.of(),Set.of(),Map.of());}
        final NbtCompound root;
        try {root=FoodSaveAdmissionBridge.decode(Objects.requireNonNull(payload));}catch(IOException|RuntimeException malformed){throw invalid();}
        var endpoints=new ArrayList<Endpoint>();var births=new ArrayList<BirthEndpoint>();var cancellations=new ArrayList<CancellationEndpoint>();var entities=new HashSet<UUID>();var blocks=new HashSet<Cell>();var positions=new HashMap<UUID,Position>();
        var endpointIds=new HashSet<UUID>();var scatterItems=new HashMap<UUID,FoodScatterGroupProjection.Item>();int[] ordinaryEntities={0};
        if(storageType.equals("entities")){
            if(!root.contains("Position",11))throw invalid();var route=root.getIntArray("Position");
            if(route.length!=2 || route[0]!=chunkX || route[1]!=chunkZ)throw invalid();
            var saveRoute=new FoodEndpointSaveWitness.Route(dimension,storageType,chunkX,chunkZ);
            for(var entity:list(root,"Entities",true))entity((NbtCompound)entity,0,dimension,endpoints,births,cancellations,endpointIds,entities,positions,saveRoute,scatterScope,scatterItems,ordinaryEntities);
        }else{
            if(!root.contains("xPos",3)||!root.contains("zPos",3)||root.getInt("xPos")!=chunkX||root.getInt("zPos")!=chunkZ)throw invalid();
            for(var value:list(root,"block_entities",true)){
                var block=(NbtCompound)value;
                if(!block.contains("x",3)||!block.contains("y",3)||!block.contains("z",3)||!block.contains("id",8))throw invalid();
                var cell=new Cell(block.getInt("x"),block.getInt("y"),block.getInt("z"));
                if((cell.x>>4)!=chunkX||(cell.z>>4)!=chunkZ||!blocks.add(cell)||blocks.size()>MAX_BLOCK_ENTITIES)throw invalid();
                if(block.contains(FoodScatterItemOrigin.TAG))throw invalid();
                if(hasEvidence(block)){
                    var endpoint=project(block,FoodEndpointReceipt.Kind.BARREL,dimension,null,cell);
                    if(!"minecraft:barrel".equals(block.getString("id")))throw invalid();add(endpoints,births,cancellations,endpointIds,endpoint);
                }
            }
        }
        return new Projection(endpoints,entities,blocks,positions,births,cancellations,new FoodScatterGroupProjection.Projection(scatterItems));
    }
    private static void entity(NbtCompound n,int depth,String dimension,List<Endpoint> endpoints,List<BirthEndpoint> births,List<CancellationEndpoint> cancellations,Set<UUID> endpointIds,
                               Set<UUID> entities,Map<UUID,Position> positions,FoodEndpointSaveWitness.Route route,
                               FoodScatterGroupProjection.Scope scope,Map<UUID,FoodScatterGroupProjection.Item> scatterItems,int[] ordinaryEntities){
        if(depth>=MAX_DEPTH||!n.contains("id",8)||!n.contains("UUID",11)||!n.containsUuid("UUID"))throw invalid();
        var uuid=n.getUuid("UUID");if(!entities.add(uuid))throw invalid();
        boolean scoped=n.contains(FoodScatterItemOrigin.TAG)||scope.member(uuid)!=null;
        if(scoped){
            var item=FoodScatterGroupProjection.project(n,route,scope,depth!=0);
            if(scatterItems.put(uuid,item)!=null||scatterItems.size()>FoodScatterGroupProjection.MAX_REGISTERED)throw invalid();
        }else if(++ordinaryEntities[0]>MAX_ENTITIES)throw invalid();
        if(!n.contains("Pos",9))throw invalid();var pos=(NbtList)n.get("Pos");
        if(pos.size()!=3||pos.getHeldType()!=6)throw invalid();
        var position=new Position(pos.getDouble(0),pos.getDouble(1),pos.getDouble(2));
        if(!Double.isFinite(position.x)||!Double.isFinite(position.y)||!Double.isFinite(position.z))throw invalid();positions.put(uuid,position);
        if(!scoped&&hasEvidence(n)){
            FoodEndpointReceipt.Kind kind;
            if("minecraft:villager".equals(n.getString("id")))kind=FoodEndpointReceipt.Kind.RESIDENT;
            else if("minecraft:item".equals(n.getString("id")))kind=FoodEndpointReceipt.Kind.ITEM;
            else throw invalid();
            add(endpoints,births,cancellations,endpointIds,project(n,kind,dimension,uuid,null));
        }
        // Passengers are saved in their root vehicle's chunk, even across a position boundary.
        for(var passenger:list(n,"Passengers",false))entity((NbtCompound)passenger,depth+1,dimension,endpoints,births,cancellations,endpointIds,entities,positions,route,scope,scatterItems,ordinaryEntities);
    }
    private record Projected(FoodEndpointReceipt receipt,FoodEndpointBirth birth,FoodBirthCancellation cancellation,FoodInventoryImage image) {}
    private static void add(List<Endpoint> endpoints,List<BirthEndpoint> births,List<CancellationEndpoint> cancellations,Set<UUID> ids,Projected endpoint){
        var identity=endpoint.receipt!=null?endpoint.receipt.identity():endpoint.birth!=null?endpoint.birth.identity():endpoint.cancellation.identity();
        if(ids.size()>=MAX_ENDPOINTS || !ids.add(identity.endpointId()))throw invalid();
        if(endpoint.receipt!=null)endpoints.add(new Endpoint(endpoint.receipt,endpoint.image));
        if(endpoint.birth!=null)births.add(new BirthEndpoint(endpoint.birth,endpoint.image));
        if(endpoint.cancellation!=null)cancellations.add(new CancellationEndpoint(endpoint.cancellation,endpoint.image));
    }
    private static boolean hasEvidence(NbtCompound n){return n.contains(FoodEndpointReceipt.TAG)||n.contains(FoodEndpointBirth.TAG)||n.contains(FoodBirthCancellation.TAG)||n.contains(FoodEndpointState.INVENTORY_TAG);}
    private static Projected project(NbtCompound n,FoodEndpointReceipt.Kind kind,String dimension,UUID uuid,Cell cell){
        var receipt=n.contains(FoodEndpointReceipt.TAG)?FoodEndpointReceipt.fromNbt(n.get(FoodEndpointReceipt.TAG)):null;
        var birth=n.contains(FoodEndpointBirth.TAG)?FoodEndpointBirth.fromNbt(n.get(FoodEndpointBirth.TAG)):null;
        var cancellation=n.contains(FoodBirthCancellation.TAG)?FoodBirthCancellation.fromNbt(n.get(FoodBirthCancellation.TAG)):null;
        if(receipt==null&&birth==null&&cancellation==null || cancellation!=null&&(receipt!=null||birth!=null))throw invalid();
        if(receipt!=null&&birth!=null&&(!receipt.identity().equals(birth.identity())||!receipt.journalId().equals(birth.journalId())))throw invalid();
        var identity=receipt!=null?receipt.identity():birth!=null?birth.identity():cancellation.identity();
        if(identity.kind()!=kind||!identity.dimension().equals(dimension)
                || (uuid!=null&&!uuid.equals(identity.endpointId()))
                || (cell!=null&&(cell.x!=identity.x()||cell.y!=identity.y()||cell.z!=identity.z()))
                || receipt!=null&&(receipt.phase()==FoodEndpointReceipt.Phase.DESTROYED||receipt.phase()==FoodEndpointReceipt.Phase.SCATTERED)
                || !(n.get(FoodEndpointState.INVENTORY_TAG) instanceof NbtByteArray bytes))throw invalid();
        var image=FoodInventoryImage.fromBytes(bytes.getByteArray());int expected=kind==FoodEndpointReceipt.Kind.BARREL?27:kind==FoodEndpointReceipt.Kind.RESIDENT?8:1;
        if(image.size()!=expected || kind==FoodEndpointReceipt.Kind.BARREL&&n.contains("LootTable"))throw invalid();
        var mirror=FoodInventoryImage.readCanonical(image.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10);
        if(kind==FoodEndpointReceipt.Kind.BARREL){
            var slots=new HashMap<Integer,NbtCompound>();
            for(var value:list(n,"Items",true)){
                var item=((NbtCompound)value).copy();if(!item.contains("Slot",1))throw invalid();int slot=item.getByte("Slot")&255;item.remove("Slot");
                if(slot>=27||slots.put(slot,item)!=null)throw invalid();
            }
            for(int slot=0;slot<27;slot++)match(mirror.getCompound(slot),slots.get(slot));
        }else if(kind==FoodEndpointReceipt.Kind.RESIDENT){
            var items=list(n,"Inventory",true);int index=0;
            for(int slot=0;slot<8;slot++)if(mirror.getCompound(slot).contains("stack")){
                if(index>=items.size())throw invalid();match(mirror.getCompound(slot),(NbtCompound)items.get(index++));
            }
            if(index!=items.size())throw invalid();
        }else{
            if(!n.contains("Item",10))throw invalid();match(mirror.getCompound(0),n.getCompound("Item"));
        }
        return new Projected(receipt,birth,cancellation,image);
    }
    private static void match(NbtCompound slot,NbtCompound actual){
        if(slot.contains("empty")){if(actual!=null)throw invalid();return;}
        if(actual==null || !Arrays.equals(FoodInventoryImage.canonicalBytes(slot.getCompound("stack"),FoodInventoryImage.MAX_BYTES),
                FoodInventoryImage.canonicalBytes(actual,FoodInventoryImage.MAX_BYTES)))throw invalid();
    }
    private static NbtList list(NbtCompound n,String key,boolean required){
        if(!n.contains(key)){if(required)throw invalid();return new NbtList();}
        if(!(n.get(key) instanceof NbtList list)||(!list.isEmpty()&&list.getHeldType()!=10))throw invalid();return list;
    }
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("food-endpoint-snapshot-invalid");}
}
