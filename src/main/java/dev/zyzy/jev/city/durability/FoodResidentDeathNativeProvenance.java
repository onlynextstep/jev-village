package dev.zyzy.jev.city.durability;

import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.nbt.*;

/** Bounded native persisted uniqueness, used only when the original baseline is unavailable.
 * No entity, inventory, world read or disk I/O runs on the server Tick. */
public final class FoodResidentDeathNativeProvenance {
    private FoodResidentDeathNativeProvenance(){}
    public static CompletionStage<FoodResidentDeathRouteProvenance> scan(Path directory,FoodLegacyNativeReadAccess reader,
            FoodEndpointBirth birth,FoodPickupRecord parent,FoodTransactionJournalIndex.Transition committed){
        if(reader==null||birth==null||!"entities".equals(reader.jev$legacyStorageType())||!birth.identity().dimension().equals(reader.jev$legacyDimension()))return CompletableFuture.failedFuture(invalid("scope"));
        return attempt(directory,reader,birth,parent,committed,0);
    }
    private static CompletionStage<FoodResidentDeathRouteProvenance> attempt(Path directory,FoodLegacyNativeReadAccess reader,FoodEndpointBirth birth,FoodPickupRecord parent,FoodTransactionJournalIndex.Transition committed,int retry){
        return scanOnce(directory,reader,birth,parent,committed).handle((value,error)->{
            if(error==null)return CompletableFuture.completedFuture(value);Throwable failure=error;while(failure instanceof CompletionException&&failure.getCause()!=null)failure=failure.getCause();
            String reason=failure.getMessage();if(retry<2&&reason!=null&&(reason.equals("legacy-native-pending-writes")||reason.equals("legacy-native-read-cut-changed")||reason.equals("death-native-provenance-cut-changed")))return CompletableFuture.runAsync(()->{},CompletableFuture.delayedExecutor(25L*(retry+1),TimeUnit.MILLISECONDS)).thenCompose(unused->attempt(directory,reader,birth,parent,committed,retry+1));return CompletableFuture.<FoodResidentDeathRouteProvenance>failedFuture(failure);
        }).thenCompose(stage->stage);
    }
    private static CompletionStage<FoodResidentDeathRouteProvenance> scanOnce(Path directory,FoodLegacyNativeReadAccess reader,FoodEndpointBirth birth,FoodPickupRecord parent,FoodTransactionJournalIndex.Transition committed){
        return CompletableFuture.supplyAsync(()->discover(directory)).thenCompose(manifest->reader.jev$legacyReadPersisted(manifest.chunks()).thenCompose(batch->CompletableFuture.supplyAsync(()->{
            if(!manifest.equals(discover(directory))||batch.chunks().size()!=manifest.chunks().size())throw invalid("cut-changed");
            UUID target=parent.targetBefore().identity().endpointId();var seen=new HashSet<UUID>();int matches=0;NbtCompound selected=null;byte[] raw=null;FoodEndpointSaveWitness.Route route=null;FoodEndpointReceipt receipt=null;FoodInventoryImage image=null;
            var text=new StringBuilder("death-native-route-v1\n").append(manifest.digest()).append('\n').append(batch.readSession()).append('\n').append(batch.writeGeneration()).append('\n');
            for(int i=0;i<batch.chunks().size();i++){
                var read=batch.chunks().get(i);var pos=manifest.chunks().get(i);if(read.chunkX()!=pos.x||read.chunkZ()!=pos.z||read.rawNbt().length==0)throw invalid("read");
                var bytes=read.rawNbt();text.append(pos.x).append(',').append(pos.z).append(':').append(FoodResidentMigrationPlan.digest(bytes)).append('\n');
                var chunk=FoodInventoryImage.readCanonical(bytes,FoodLegacyNativeReadAccess.MAX_CHUNK_BYTES);if(!chunk.contains("Position",11)||!Arrays.equals(chunk.getIntArray("Position"),new int[]{pos.x,pos.z})||!chunk.contains("Entities",9))throw invalid("chunk");
                var roots=chunk.getList("Entities",10);var queue=new ArrayDeque<NbtCompound>();for(var root:roots){if(!(root instanceof NbtCompound n))throw invalid("root");queue.add(n);}int visited=0;
                while(!queue.isEmpty()){
                    var n=queue.remove();if(++visited>4096||!n.containsUuid("UUID")||!seen.add(n.getUuid("UUID")))throw invalid("uuid-tree");
                    FoodEndpointReceipt r=null;FoodEndpointBirth b=null;if(n.contains(FoodEndpointReceipt.TAG))r=FoodEndpointReceipt.fromNbt(n.get(FoodEndpointReceipt.TAG));if(n.contains(FoodEndpointBirth.TAG))b=FoodEndpointBirth.fromNbt(n.get(FoodEndpointBirth.TAG));
                    boolean identity=(r!=null&&target.equals(r.identity().endpointId()))||(b!=null&&target.equals(b.identity().endpointId()));
                    if(identity&&!target.equals(n.getUuid("UUID")))throw invalid("forged-root");
                    if(target.equals(n.getUuid("UUID"))){
                        if(++matches!=1||!roots.contains(n)||pos.x!=(birth.identity().x()>>4)||pos.z!=(birth.identity().z()>>4))throw invalid("original-route");
                        FoodResidentRouteIdentity.requireNativeIdentity(birth,null,r,n);if(n.contains(FoodResidentMigrationMarker.TAG))throw invalid("marker");
                        var projection=FoodEndpointSnapshot.capture(birth.identity().dimension(),"entities",pos.x,pos.z,bytes,false);
                        var endpoint=projection.endpoints().stream().filter(e->e.receipt().identity().endpointId().equals(target)).toList();if(endpoint.size()!=1)throw invalid("endpoint");var img=endpoint.getFirst().image();
                        if(!FoodActiveResidentDeathContext.matches(r,img,parent.targetBefore(),parent.targetBeforeImage())&&!(committed!=null&&FoodActiveResidentDeathContext.matches(r,img,committed.target(),parent.targetAfterImage())))throw invalid("financial-image");
                        selected=n;raw=bytes;receipt=r;image=img;route=new FoodEndpointSaveWitness.Route(birth.identity().dimension(),"entities",pos.x,pos.z);
                    }
                    if(n.contains("Passengers")){if(!(n.get("Passengers") instanceof NbtList children)||!children.isEmpty()&&children.getHeldType()!=10)throw invalid("passengers");for(var child:children)queue.add((NbtCompound)child);}
                }
            }
            if(matches!=1||selected==null)throw invalid("missing");
            var origin=new FoodResidentDeathRouteProvenance.NativeOrigin(batch.readSession(),batch.writeGeneration(),manifest.digest(),FoodResidentMigrationPlan.digest(text.toString().getBytes(StandardCharsets.UTF_8)),batch.chunks().size(),matches);
            return new FoodResidentDeathRouteProvenance(birth,null,receipt,image,route,null,raw,origin);
        }).thenCompose(provenance->reader.jev$legacyVerifyCut(batch.readSession(),batch.writeGeneration()).thenApply(unused->provenance))));
    }
    private static FoodLegacyResidentRouteManifest discover(Path p){try{return FoodLegacyResidentRouteManifest.discover(p);}catch(java.io.IOException e){throw new CompletionException(e);}}
    private static IllegalArgumentException invalid(String s){return new IllegalArgumentException("death-native-provenance-"+s);}
}
