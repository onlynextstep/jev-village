package dev.zyzy.jev.city.durability;

import java.util.Arrays;
import java.util.Set;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;

/** Original pre-PREPARE baseline, independent of BOUND. It never manufactures a route head. */
public record FoodResidentDeathRouteProvenance(FoodEndpointBirth birth,FoodLegacyResidentRouteOrigin legacyOrigin,
        FoodEndpointReceipt receipt,FoodInventoryImage image,FoodEndpointSaveWitness.Route route,
        FoodDeathSaveEvidence.PositiveProof baseline,byte[] nativeChunk,NativeOrigin nativeOrigin){
    public FoodResidentDeathRouteProvenance(FoodEndpointBirth b,FoodLegacyResidentRouteOrigin l,FoodEndpointReceipt r,FoodInventoryImage i,FoodEndpointSaveWitness.Route t,FoodDeathSaveEvidence.PositiveProof p,byte[] n){this(b,l,r,i,t,p,n,null);}
    public record NativeOrigin(java.util.UUID readSession,long writeGeneration,String directoryManifestDigest,String scanDigest,int scannedChunks,int matchingResidents){public NativeOrigin{if(readSession==null||writeGeneration<0||!FoodResidentMigrationMarker.hash(directoryManifestDigest)||!FoodResidentMigrationMarker.hash(scanDigest)||scannedChunks<1||scannedChunks>4096||matchingResidents!=1)throw invalid();}}
    public FoodResidentDeathRouteProvenance {
        FoodResidentRouteIdentity.requireScope(birth,legacyOrigin,receipt);
        if(image==null||image.size()!=8||route==null||!"entities".equals(route.storageType())||(baseline==null)==(nativeOrigin==null)||baseline!=null&&!route.equals(baseline.route())||nativeChunk==null)throw invalid();
        nativeChunk=nativeChunk.clone();if(baseline!=null&&!FoodResidentMigrationPlan.digest(nativeChunk).equals(baseline.snapshotDigest()))throw invalid();
        if(nativeChunk.length>FoodResidentDeathPlan.MAX_BYTES)throw invalid();var root=decodeNative(nativeChunk);
        if(!root.contains("Position",11)||!Arrays.equals(root.getIntArray("Position"),new int[]{route.chunkX(),route.chunkZ()})||!root.contains("Entities",9))throw invalid();
        var nodes=root.getList("Entities",10);net.minecraft.nbt.NbtCompound node=null;
        for(int i=0;i<nodes.size();i++){var n=nodes.getCompound(i);if(n.containsUuid("UUID")&&receipt.identity().endpointId().equals(n.getUuid("UUID"))){if(node!=null)throw invalid();node=n;}}
        FoodResidentRouteIdentity.requireNativeIdentity(birth,legacyOrigin,receipt,node);
        if(node.contains(FoodResidentMigrationMarker.TAG)||!node.contains("Health",5)||!Float.isFinite(node.getFloat("Health"))||baseline!=null&&node.getFloat("Health")<=0)throw invalid();
        if(!node.contains("Pos",9)||!(node.get("Pos") instanceof net.minecraft.nbt.NbtList positions)||positions.size()!=3||positions.getHeldType()!=6)throw invalid();
        for(int i=0;i<3;i++)if(!Double.isFinite(positions.getDouble(i)))throw invalid();
        double x=Math.floor(positions.getDouble(0)),z=Math.floor(positions.getDouble(2));if(x<Integer.MIN_VALUE||x>Integer.MAX_VALUE||z<Integer.MIN_VALUE||z>Integer.MAX_VALUE||((int)x>>4)!=route.chunkX()||((int)z>>4)!=route.chunkZ())throw invalid();
        var projection=FoodEndpointSnapshot.capture(route.dimension(),route.storageType(),route.chunkX(),route.chunkZ(),nativeChunk,false);
        FoodResidentRouteIdentity.requireProjection(birth,legacyOrigin,receipt,projection,image);
    }
    @Override public byte[] nativeChunk(){return nativeChunk.clone();}
    public NbtCompound toNbt(){var n=new NbtCompound();n.putInt("schema",nativeOrigin==null?1:2);if(nativeOrigin!=null){var o=new NbtCompound();o.putUuid("readSession",nativeOrigin.readSession());o.putLong("writeGeneration",nativeOrigin.writeGeneration());o.putString("directoryManifestDigest",nativeOrigin.directoryManifestDigest());o.putString("scanDigest",nativeOrigin.scanDigest());o.putInt("scannedChunks",nativeOrigin.scannedChunks());o.putInt("matchingResidents",nativeOrigin.matchingResidents());n.put("nativeOrigin",o);}if(birth!=null)n.put("birth",birth.toNbt());else n.putByteArray("legacyOrigin",legacyOrigin.encode());n.put("receipt",receipt.toNbt());n.putByteArray("image",image.bytes());n.put("route",FoodResidentMigrationMarker.routeNbt(route));if(baseline!=null)n.put("baseline",baseline.toNbt());n.putByteArray("nativeChunk",nativeChunk);return n;}
    public static FoodResidentDeathRouteProvenance fromNbt(NbtCompound n,RegistryWrapper.WrapperLookup lookup){
        var fields=new java.util.HashSet<>(Set.of("schema","receipt","image","route","nativeChunk"));if(n.contains("birth"))fields.add("birth");else fields.add("legacyOrigin");if(n.contains("nativeOrigin"))fields.add("nativeOrigin");else fields.add("baseline");if(!n.getKeys().equals(fields)||!n.contains("schema",3)||n.getInt("schema")!=(n.contains("nativeOrigin")?2:1))throw invalid();
        if(n.contains("birth")&&!n.contains("birth",10)||!n.contains("birth")&&!n.contains("legacyOrigin",7)||!n.contains("receipt",10)||!n.contains("image",7)||!n.contains("route",10)||!n.contains("nativeOrigin")&&!n.contains("baseline",10)||n.contains("nativeOrigin")&&!n.contains("nativeOrigin",10)||!n.contains("nativeChunk",7))throw invalid();
        var image=FoodInventoryImage.fromBytes(n.getByteArray("image"));image.decodeStacks(lookup);
        NativeOrigin origin=null;if(n.contains("nativeOrigin")){var o=n.getCompound("nativeOrigin");if(!o.getKeys().equals(Set.of("readSession","writeGeneration","directoryManifestDigest","scanDigest","scannedChunks","matchingResidents"))||!FoodResidentMigrationPlan.uuid(o,"readSession")||!o.contains("writeGeneration",4)||!o.contains("directoryManifestDigest",8)||!o.contains("scanDigest",8)||!o.contains("scannedChunks",3)||!o.contains("matchingResidents",3))throw invalid();origin=new NativeOrigin(o.getUuid("readSession"),o.getLong("writeGeneration"),o.getString("directoryManifestDigest"),o.getString("scanDigest"),o.getInt("scannedChunks"),o.getInt("matchingResidents"));}
        return new FoodResidentDeathRouteProvenance(n.contains("birth")?FoodEndpointBirth.fromNbt(n.get("birth")):null,n.contains("birth")?null:FoodLegacyResidentRouteOrigin.decode(n.getByteArray("legacyOrigin")),FoodEndpointReceipt.fromNbt(n.get("receipt")),image,FoodResidentMigrationMarker.route(n.getCompound("route")),n.contains("baseline")?FoodDeathSaveEvidence.PositiveProof.fromNbt(n.getCompound("baseline")):null,n.getByteArray("nativeChunk"),origin);
    }
    private static NbtCompound decodeNative(byte[] raw){try{return FoodSaveAdmissionBridge.decode(raw);}catch(java.io.IOException e){throw invalid();}}
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("food-death-route-provenance-invalid");}
}
