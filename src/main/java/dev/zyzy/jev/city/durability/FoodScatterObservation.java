package dev.zyzy.jev.city.durability;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtSizeTracker;

/** Immutable observation of a completed native scatter. No receipt, WAL claim,
 * save permission, durable proof, or instruction to recreate dropped items. */
public final class FoodScatterObservation {
    public static final String TAG="jev_food_scatter_observation_v1";
    public static final int MAX_SPLITS=270,MAX_BYTES=96*1024;
    // NBT's allocation accounting includes map entries, keys and boxed values,
    // not just wire bytes. The full270-event shape exceeds the image reader's
    //256KiB budget; keep this observation's larger budget separate and bounded.
    public static final int MAX_DECODE_MEMORY_BYTES=512*1024;
    private static final Set<String> FIELDS=Set.of("schema","observation","dimension","sourceX","sourceY","sourceZ","worldTick","before","after","receipt","splits");
    private static final Set<String> SPLIT_FIELDS=Set.of("ordinal","slot","before","after","quantity","child","x","y","z","chunkX","chunkZ","attempted","spawned");
    /** All three images are actual one-slot captures, including the emptied
     * remainder. spawn=false records an attempted failure, never a saved child. */
    public record Split(int ordinal,int slot,FoodInventoryImage before,FoodInventoryImage after,
            FoodInventoryImage stack,UUID childUuid,double childX,double childY,double childZ,
            FoodEndpointSaveWitness.Route childRoute,boolean spawnAttempted,boolean spawned) {
        public Split {
            if(ordinal<1||ordinal>MAX_SPLITS||slot<0||slot>=27||before==null||after==null||stack==null
                    ||before.size()!=1||after.size()!=1||stack.size()!=1||childUuid==null||childRoute==null||!spawnAttempted
                    ||!Double.isFinite(childX)||!Double.isFinite(childY)||!Double.isFinite(childZ)
                    ||!"entities".equals(childRoute.storageType())||childRoute.chunkX()!=chunk(childX)||childRoute.chunkZ()!=chunk(childZ))throw invalid();
            int b=count(before),a=count(after),q=count(stack);
            if(b<1||q<Math.min(10,b)||q>Math.min(30,b)||a!=b-q
                    ||!same(withCount(before,q),stack)||!same(withCount(before,a),after))throw invalid();
        }
    }
    private final UUID observationId;
    private final String dimension;
    private final int sourceX,sourceY,sourceZ;
    private final long worldTick;
    private final FoodInventoryImage sourceBefore,sourceAfter;
    private final FoodEndpointReceipt sourceReceipt;
    private final List<Split> splits;
    private final byte[] encoded;

    private FoodScatterObservation(UUID observationId,String dimension,int x,int y,int z,long worldTick,
            FoodInventoryImage before,FoodInventoryImage after,FoodEndpointReceipt receipt,List<Split> input) {
        if(observationId==null||dimension==null||dimension.length()>193||!dimension.matches("[a-z0-9_.-]+:[a-z0-9/._-]+")
                ||worldTick<0||before==null||after==null||before.size()!=27||after.size()!=27||input==null||input.size()>MAX_SPLITS||input.stream().anyMatch(Objects::isNull))throw invalid();
        if(receipt!=null){var id=receipt.identity();if(id.kind()!=FoodEndpointReceipt.Kind.BARREL||!id.dimension().equals(dimension)||id.x()!=x||id.y()!=y||id.z()!=z)throw invalid();}
        var owned=List.copyOf(input);var remaining=new ArrayList<FoodInventoryImage>(27);
        for(int i=0;i<27;i++){remaining.add(slotImage(before,i));if(count(slotImage(after,i))!=0)throw invalid();}
        int lastSlot=-1;var children=new HashSet<UUID>();
        for(int i=0;i<owned.size();i++){
            var split=owned.get(i);
            if(split.ordinal()!=i+1||split.slot()<lastSlot||!dimension.equals(split.childRoute().dimension())
                    ||!children.add(split.childUuid())||!same(remaining.get(split.slot()),split.before()))throw invalid();
            if(split.slot()>lastSlot)for(int s=lastSlot+1;s<split.slot();s++)if(count(remaining.get(s))!=0)throw invalid();
            if(lastSlot>=0&&split.slot()>lastSlot&&count(remaining.get(lastSlot))!=0)throw invalid();
            remaining.set(split.slot(),split.after());lastSlot=split.slot();
        }
        for(var slot:remaining)if(count(slot)!=0)throw invalid();
        this.observationId=observationId;this.dimension=dimension;sourceX=x;sourceY=y;sourceZ=z;this.worldTick=worldTick;
        sourceBefore=before;sourceAfter=after;sourceReceipt=receipt;splits=owned;
        encoded=FoodInventoryImage.canonicalBytes(toNbt(),MAX_BYTES);
    }
    public static FoodScatterObservation create(UUID observationId,String dimension,int sourceX,int sourceY,int sourceZ,long worldTick,
            FoodInventoryImage sourceBefore,FoodInventoryImage sourceAfter,FoodEndpointReceipt sourceReceipt,List<Split> splits) {
        return new FoodScatterObservation(observationId,dimension,sourceX,sourceY,sourceZ,worldTick,sourceBefore,sourceAfter,sourceReceipt,splits);
    }
    public UUID observationId(){return observationId;}
    public String dimension(){return dimension;}
    public int sourceX(){return sourceX;} public int sourceY(){return sourceY;} public int sourceZ(){return sourceZ;}
    public long worldTick(){return worldTick;}
    public FoodInventoryImage sourceBefore(){return sourceBefore;} public FoodInventoryImage sourceAfter(){return sourceAfter;}
    public FoodEndpointReceipt sourceReceipt(){return sourceReceipt;} public List<Split> splits(){return splits;}
    public byte[] encode(){return encoded.clone();}
    /** Source image stores each original component once. Event counts reference
     * its slot; create checks actual before/after/child images before encoding. */
    public NbtCompound toNbt(){
        var n=new NbtCompound();n.putInt("schema",1);n.putUuid("observation",observationId);n.putString("dimension",dimension);
        n.putInt("sourceX",sourceX);n.putInt("sourceY",sourceY);n.putInt("sourceZ",sourceZ);n.putLong("worldTick",worldTick);
        n.putByteArray("before",sourceBefore.bytes());n.putByteArray("after",sourceAfter.bytes());if(sourceReceipt!=null)n.put("receipt",sourceReceipt.toNbt());
        var list=new NbtList();for(var split:splits){var s=new NbtCompound();s.putInt("ordinal",split.ordinal());s.putInt("slot",split.slot());
            s.putInt("before",count(split.before()));s.putInt("after",count(split.after()));s.putInt("quantity",count(split.stack()));
            s.putUuid("child",split.childUuid());s.putDouble("x",split.childX());s.putDouble("y",split.childY());s.putDouble("z",split.childZ());
            s.putInt("chunkX",split.childRoute().chunkX());s.putInt("chunkZ",split.childRoute().chunkZ());
            s.putBoolean("attempted",split.spawnAttempted());s.putBoolean("spawned",split.spawned());list.add(s);}
        n.put("splits",list);return n;
    }
    public static FoodScatterObservation fromNbt(NbtElement raw){
        if(!(raw instanceof NbtCompound n)||!FIELDS.containsAll(n.getKeys())||n.getKeys().size()!=(n.contains("receipt")?11:10)
                ||!n.contains("schema",3)||n.getInt("schema")!=1||!uuid(n,"observation")||!n.contains("dimension",8)
                ||!n.contains("sourceX",3)||!n.contains("sourceY",3)||!n.contains("sourceZ",3)||!n.contains("worldTick",4)
                ||!n.contains("before",7)||!n.contains("after",7)||!n.contains("splits",9)||n.contains("receipt")&&!n.contains("receipt",10))throw invalid();
        var before=FoodInventoryImage.fromBytes(n.getByteArray("before"));var after=FoodInventoryImage.fromBytes(n.getByteArray("after"));
        var list=(NbtList)n.get("splits");if(list.size()>MAX_SPLITS||!list.isEmpty()&&list.getHeldType()!=10)throw invalid();
        var splits=new ArrayList<Split>();String dimension=n.getString("dimension");
        for(int i=0;i<list.size();i++){
            var s=list.getCompound(i);if(!SPLIT_FIELDS.equals(s.getKeys())||!uuid(s,"child"))throw invalid();
            for(var name:List.of("ordinal","slot","before","after","quantity","chunkX","chunkZ"))if(!s.contains(name,3))throw invalid();
            for(var name:List.of("x","y","z"))if(!s.contains(name,6))throw invalid();
            if(!s.contains("attempted",1)||s.getByte("attempted")!=1||!s.contains("spawned",1)||(s.getByte("spawned")!=0&&s.getByte("spawned")!=1))throw invalid();
            int slot=s.getInt("slot");var origin=slotImage(before,slot);
            splits.add(new Split(s.getInt("ordinal"),slot,withCount(origin,s.getInt("before")),withCount(origin,s.getInt("after")),
                    withCount(origin,s.getInt("quantity")),s.getUuid("child"),s.getDouble("x"),s.getDouble("y"),s.getDouble("z"),
                    new FoodEndpointSaveWitness.Route(dimension,"entities",s.getInt("chunkX"),s.getInt("chunkZ")),true,s.getByte("spawned")==1));
        }
        return create(n.getUuid("observation"),dimension,n.getInt("sourceX"),n.getInt("sourceY"),n.getInt("sourceZ"),n.getLong("worldTick"),before,after,
                n.contains("receipt")?FoodEndpointReceipt.fromNbt(n.get("receipt")):null,splits);
    }
    public static FoodScatterObservation decode(byte[] bytes){
        if(bytes==null||bytes.length<4||bytes.length>MAX_BYTES)throw invalid();var own=bytes.clone();
        try(var in=new DataInputStream(new ByteArrayInputStream(own))){
            var root=NbtIo.readCompound(in,new NbtSizeTracker(MAX_DECODE_MEMORY_BYTES,64));
            // Retain the existing canonical writer's node/depth budget as well
            // as this codec's wire cap, exact fields and complete split checks.
            if(in.available()!=0||!Arrays.equals(own,FoodInventoryImage.canonicalBytes(root,MAX_BYTES)))throw invalid();
            var result=fromNbt(root);if(!Arrays.equals(own,result.encode()))throw invalid();return result;
        }catch(IOException|RuntimeException malformed){throw new IllegalArgumentException("food-scatter-observation-invalid",malformed);}
    }
    /** Detached immutable one-slot mirror; this never decodes/spawns ItemStacks. */
    public static FoodInventoryImage slotImage(FoodInventoryImage source,int slot){
        if(source==null||slot<0||slot>=source.size())throw invalid();
        var list=FoodInventoryImage.readCanonical(source.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10);
        return image(list.getCompound(slot).copy());
    }
    private static FoodInventoryImage withCount(FoodInventoryImage source,int count){
        if(source==null||source.size()!=1||count<0||count>99)throw invalid();var slot=FoodInventoryImage.readCanonical(source.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10).getCompound(0);
        if(count==0){var empty=new NbtCompound();empty.putBoolean("empty",true);return image(empty);}
        if(!slot.contains("stack",10))throw invalid();var copy=slot.copy();copy.getCompound("stack").putInt("count",count);return image(copy);
    }
    private static FoodInventoryImage image(NbtCompound slot){var root=new NbtCompound();root.putInt("schema",1);root.putInt("size",1);var slots=new NbtList();slots.add(slot);root.put("slots",slots);return FoodInventoryImage.fromBytes(FoodInventoryImage.canonicalBytes(root,FoodInventoryImage.MAX_BYTES));}
    private static int count(FoodInventoryImage image){var slot=FoodInventoryImage.readCanonical(image.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10).getCompound(0);return slot.contains("empty")?0:slot.getCompound("stack").getInt("count");}
    private static int chunk(double coordinate){double floor=Math.floor(coordinate);if(floor<Integer.MIN_VALUE||floor>Integer.MAX_VALUE)throw invalid();return ((int)floor)>>4;}
    private static boolean same(FoodInventoryImage a,FoodInventoryImage b){return Arrays.equals(a.bytes(),b.bytes());}
    private static boolean uuid(NbtCompound n,String key){return n.contains(key,11)&&n.containsUuid(key);}
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("food-scatter-observation-invalid");}
    @Override public boolean equals(Object other){return other instanceof FoodScatterObservation value&&Arrays.equals(encoded,value.encoded);}
    @Override public int hashCode(){return Arrays.hashCode(encoded);}
}
