package dev.zyzy.jev.city.durability;

import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;

/** Provenance of an actual ItemEntity. Provisional metadata is never save authority. */
public record FoodScatterItemOrigin(UUID journalId, UUID scatterOperation,
        FoodEndpointReceipt.Identity sourceIdentity, String sourceHeadHash, Role role, int ordinal,
        UUID childUuid, UUID incarnation, FoodEndpointSaveWitness.Route originalRoute,
        String imageHash, String planHash, long requiredWalSequence) {
    public static final String TAG="jev_food_item_origin_v1";
    public static final int MAX_BYTES=4096,MAX_ITEMS_PER_OPERATION=302,MAX_HELD_ITEMS=19328;
    public enum Role { INVENTORY_SPLIT, BLOCK_LOOT }
    private static final Set<String> BASE=Set.of("schema","journal","operation","sourceIdentity","sourceHeadHash","role","ordinal","child","incarnation","route","imageHash");
    public FoodScatterItemOrigin {
        if(journalId==null||scatterOperation==null||sourceIdentity==null||sourceIdentity.kind()!=FoodEndpointReceipt.Kind.BARREL
                ||!hash(sourceHeadHash)||role==null||ordinal<1||ordinal>MAX_ITEMS_PER_OPERATION
                ||role==Role.INVENTORY_SPLIT&&ordinal>270||role==Role.BLOCK_LOOT&&ordinal<271||childUuid==null||incarnation==null
                ||childUuid.equals(sourceIdentity.endpointId())||incarnation.equals(sourceIdentity.incarnation())||originalRoute==null
                ||!"entities".equals(originalRoute.storageType())||!sourceIdentity.dimension().equals(originalRoute.dimension())||!hash(imageHash)
                ||(planHash==null?requiredWalSequence!=0:!hash(planHash)||requiredWalSequence<1))throw invalid();
    }
    public static FoodScatterItemOrigin provisional(UUID journalId,UUID operation,FoodEndpointReceipt.Identity source,
            String sourceHeadHash,Role role,int ordinal,UUID child,UUID incarnation,FoodEndpointSaveWitness.Route route,String imageHash){
        return new FoodScatterItemOrigin(journalId,operation,source,sourceHeadHash,role,ordinal,child,incarnation,route,imageHash,null,0);
    }
    public boolean provisional(){return planHash==null;}
    public boolean isFinal(){return !provisional();}
    public UUID operationId(){return scatterOperation;}
    public FoodScatterItemOrigin finalized(String hash,long preparedSequence){
        if(!provisional())throw invalid();return new FoodScatterItemOrigin(journalId,scatterOperation,sourceIdentity,sourceHeadHash,role,ordinal,childUuid,incarnation,originalRoute,imageHash,hash,preparedSequence);
    }
    public FoodScatterItemOrigin provisionalOrigin(){return new FoodScatterItemOrigin(journalId,scatterOperation,sourceIdentity,sourceHeadHash,role,ordinal,childUuid,incarnation,originalRoute,imageHash,null,0);}
    public FoodEndpointReceipt.Identity itemIdentity(int x,int y,int z){
        if((x>>4)!=originalRoute.chunkX()||(z>>4)!=originalRoute.chunkZ())throw invalid();
        return new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.ITEM,sourceIdentity.cityId(),originalRoute.dimension(),childUuid,incarnation,x,y,z);
    }
    public void requireReceipt(FoodEndpointReceipt receipt){
        if(provisional()||receipt==null||!receipt.journalId().equals(journalId)||receipt.identity().kind()!=FoodEndpointReceipt.Kind.ITEM
                ||!receipt.identity().cityId().equals(sourceIdentity.cityId())||!receipt.identity().dimension().equals(originalRoute.dimension())
                ||!receipt.identity().endpointId().equals(childUuid)||!receipt.identity().incarnation().equals(incarnation)
                ||(receipt.identity().x()>>4)!=originalRoute.chunkX()||(receipt.identity().z()>>4)!=originalRoute.chunkZ()
                ||!receipt.imageHash().equals(imageHash)||receipt.requiredWalSequence()<requiredWalSequence
                ||receipt.phase()==FoodEndpointReceipt.Phase.ANCHOR&&(!receipt.operationId().equals(scatterOperation)||receipt.requiredWalSequence()!=requiredWalSequence))throw invalid();
    }
    public NbtCompound toNbt(){
        var n=new NbtCompound();n.putInt("schema",1);n.putUuid("journal",journalId);n.putUuid("operation",scatterOperation);
        var i=new NbtCompound();i.putString("kind",sourceIdentity.kind().name());i.putUuid("city",sourceIdentity.cityId());i.putString("dimension",sourceIdentity.dimension());i.putUuid("endpoint",sourceIdentity.endpointId());i.putUuid("incarnation",sourceIdentity.incarnation());i.putInt("x",sourceIdentity.x());i.putInt("y",sourceIdentity.y());i.putInt("z",sourceIdentity.z());n.put("sourceIdentity",i);
        n.putString("sourceHeadHash",sourceHeadHash);n.putString("role",role.name());n.putInt("ordinal",ordinal);n.putUuid("child",childUuid);n.putUuid("incarnation",incarnation);n.put("route",FoodResidentMigrationMarker.routeNbt(originalRoute));n.putString("imageHash",imageHash);
        if(!provisional()){n.putString("planHash",planHash);n.putLong("requiredWalSequence",requiredWalSequence);}return n;
    }
    public byte[] encode(){return FoodInventoryImage.canonicalBytes(toNbt(),MAX_BYTES);}
    public static FoodScatterItemOrigin decode(byte[] raw){if(raw==null)throw invalid();var own=raw.clone();var v=fromNbt(FoodInventoryImage.readCanonical(own,MAX_BYTES));if(!Arrays.equals(own,v.encode()))throw invalid();return v;}
    public static FoodScatterItemOrigin fromNbt(NbtElement raw){
        if(!(raw instanceof NbtCompound n))throw invalid();var fields=new java.util.HashSet<>(BASE);boolean fin=n.contains("planHash")||n.contains("requiredWalSequence");if(fin){fields.add("planHash");fields.add("requiredWalSequence");}if(!fields.equals(n.getKeys())||!n.contains("schema",3)||n.getInt("schema")!=1||!n.contains("sourceIdentity",10)||!n.contains("ordinal",3)||!n.contains("route",10))throw invalid();
        for(var k:new String[]{"journal","operation","child","incarnation"})if(!n.contains(k,11)||!n.containsUuid(k))throw invalid();for(var k:new String[]{"sourceHeadHash","role","imageHash"})if(!n.contains(k,8))throw invalid();if(fin&&(!n.contains("planHash",8)||!n.contains("requiredWalSequence",4)))throw invalid();
        var i=n.getCompound("sourceIdentity");if(!i.getKeys().equals(Set.of("kind","city","dimension","endpoint","incarnation","x","y","z")))throw invalid();for(var k:new String[]{"kind","dimension"})if(!i.contains(k,8))throw invalid();for(var k:new String[]{"city","endpoint","incarnation"})if(!i.contains(k,11)||!i.containsUuid(k))throw invalid();for(var k:new String[]{"x","y","z"})if(!i.contains(k,3))throw invalid();
        try{return new FoodScatterItemOrigin(n.getUuid("journal"),n.getUuid("operation"),new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.valueOf(i.getString("kind")),i.getUuid("city"),i.getString("dimension"),i.getUuid("endpoint"),i.getUuid("incarnation"),i.getInt("x"),i.getInt("y"),i.getInt("z")),n.getString("sourceHeadHash"),Role.valueOf(n.getString("role")),n.getInt("ordinal"),n.getUuid("child"),n.getUuid("incarnation"),FoodResidentMigrationMarker.route(n.getCompound("route")),n.getString("imageHash"),fin?n.getString("planHash"):null,fin?n.getLong("requiredWalSequence"):0);}catch(IllegalArgumentException bad){throw invalid();}
    }
    private static boolean hash(String h){return h!=null&&h.matches("[0-9a-f]{64}");}
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("food-scatter-item-origin-invalid");}
}
