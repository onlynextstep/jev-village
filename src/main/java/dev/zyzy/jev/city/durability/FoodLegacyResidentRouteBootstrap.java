package dev.zyzy.jev.city.durability;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import dev.zyzy.jev.city.ResidentFoodState;

/** Nonblocking, bounded original-native uniqueness scan before any entity deserialization.
 * No birth, WAL append, inventory restore, force claim or permission is manufactured here. */
public final class FoodLegacyResidentRouteBootstrap {
    private FoodLegacyResidentRouteBootstrap(){}
    public record Fact(FoodEndpointReceipt receipt,FoodEndpointSaveWitness.Route route,FoodInventoryImage image,
            long sealedWalSequence,String chunkReadDigest,String residentNbtDigest,String scanManifestDigest,
            int scannedChunks,int matchingResidents,UUID readSession,long readWriteGeneration,String directoryManifestDigest){}
    public static boolean candidate(FoodTransactionJournalIndex index,FoodTransactionJournalIndex.Endpoint endpoint){
        var receipt=endpoint.receipt();var id=receipt.identity().endpointId();
        if(receipt.identity().kind()!=FoodEndpointReceipt.Kind.RESIDENT||receipt.phase()!=FoodEndpointReceipt.Phase.APPLIED||receipt.transactionId()==null)return false;
        var transaction=index.transaction(receipt.transactionId());
        return endpoint.historical()&&endpoint.activeTransaction()==null&&index.birth(id)==null&&index.routeHead(id)==null
                &&index.migration(id)==null&&!index.markerRetirementActive(id)&&index.cleanupPlan(id)==null&&!index.birthAbandoned(id)
                &&transaction!=null&&transaction.stage()==FoodTransactionJournalIndex.Stage.SEALED
                &&transaction.sealedSequence()>receipt.requiredWalSequence();
    }
    public static CompletionStage<List<Fact>> scan(Path entitiesDir,FoodTransactionJournalIndex index,FoodLegacyNativeReadAccess reader){
        Objects.requireNonNull(index);Objects.requireNonNull(reader);Objects.requireNonNull(entitiesDir);
        if(!"entities".equals(reader.jev$legacyStorageType()))return CompletableFuture.failedFuture(invalid("storage-type"));
        var candidates=new HashMap<UUID,FoodTransactionJournalIndex.Endpoint>();
        for(var endpoint:index.endpoints().values())if(candidate(index,endpoint)&&endpoint.receipt().identity().dimension().equals(reader.jev$legacyDimension()))
            candidates.put(endpoint.receipt().identity().endpointId(),endpoint);
        if(candidates.isEmpty())return CompletableFuture.completedFuture(List.of());
        return attempt(entitiesDir,index,reader,Map.copyOf(candidates),0);
    }
    private static CompletionStage<List<Fact>> attempt(Path entitiesDir,FoodTransactionJournalIndex index,
            FoodLegacyNativeReadAccess reader,Map<UUID,FoodTransactionJournalIndex.Endpoint> candidates,int retry){
        return scanOnce(entitiesDir,index,reader,candidates).handle((facts,error)->{
            if(error==null)return CompletableFuture.completedFuture(facts);
            Throwable cause=error;while(cause instanceof CompletionException&&cause.getCause()!=null)cause=cause.getCause();
            String reason=cause.getMessage();
            if(retry<2&&reason!=null&&List.of("legacy-native-pending-writes","legacy-native-read-cut-changed","legacy-route-bootstrap-headers-changed").contains(reason))
                return CompletableFuture.runAsync(()->{},CompletableFuture.delayedExecutor(25L*(retry+1),TimeUnit.MILLISECONDS))
                        .thenCompose(ignored->attempt(entitiesDir,index,reader,candidates,retry+1));
            return CompletableFuture.<List<Fact>>failedFuture(cause);
        }).thenCompose(stage->stage);
    }
    private static CompletionStage<List<Fact>> scanOnce(Path entitiesDir,FoodTransactionJournalIndex index,
            FoodLegacyNativeReadAccess reader,Map<UUID,FoodTransactionJournalIndex.Endpoint> candidates){
        return CompletableFuture.supplyAsync(()->discover(entitiesDir)).thenCompose(before->
                reader.jev$legacyReadPersisted(before.chunks()).thenCompose(batch->
                    CompletableFuture.supplyAsync(()->{
                        var after=discover(entitiesDir);
                        if(!before.equals(after))throw invalid("headers-changed");
                        return project(index,candidates,before,batch);
                    }).thenCompose(facts->reader.jev$legacyVerifyCut(batch.readSession(),batch.writeGeneration()).thenApply(ignored->facts))));
    }
    private static FoodLegacyResidentRouteManifest discover(Path directory){
        try{return FoodLegacyResidentRouteManifest.discover(directory);}catch(IOException failure){throw new CompletionException(failure);}
    }
    private record Found(FoodEndpointReceipt receipt,FoodEndpointSaveWitness.Route route,FoodInventoryImage image,String chunkDigest,String nodeDigest){}
    private static List<Fact> project(FoodTransactionJournalIndex index,Map<UUID,FoodTransactionJournalIndex.Endpoint> candidates,
            FoodLegacyResidentRouteManifest manifest,FoodLegacyNativeReadAccess.Batch batch){
        if(batch.chunks().size()!=manifest.chunks().size())throw invalid("read-count");
        var found=new HashMap<UUID,Found>();var counts=new HashMap<UUID,Integer>();
        var allEntities=new HashSet<UUID>();
        var digest=new StringBuilder("legacy-native-scan-v1\n").append(manifest.digest()).append('\n').append(batch.readSession()).append('\n').append(batch.writeGeneration()).append('\n');
        for(int i=0;i<batch.chunks().size();i++){
            var read=batch.chunks().get(i);var pos=manifest.chunks().get(i);var raw=read.rawNbt();
            if(read.chunkX()!=pos.x||read.chunkZ()!=pos.z||raw.length==0)throw invalid("allocated-read-missing");
            String chunkDigest=FoodEndpointSaveWitness.snapshotDigest(raw);
            digest.append(pos.x).append(',').append(pos.z).append(':').append(chunkDigest).append('\n');
            final NbtCompound root;try{root=FoodSaveAdmissionBridge.decode(raw);}catch(IOException malformed){throw invalid("native-nbt");}
            if(!root.contains("Position",11))throw invalid("position");var position=root.getIntArray("Position");
            if(position.length!=2||position[0]!=pos.x||position[1]!=pos.z)throw invalid("position");
            walk(list(root,"Entities",true),0,true,index,candidates,counts,found,pos.x,pos.z,chunkDigest,raw,new int[]{0},allEntities);
        }
        if(found.size()!=candidates.size())throw invalid("original-resident-missing");
        String scanDigest=FoodEndpointSaveWitness.snapshotDigest(digest.toString().getBytes(StandardCharsets.UTF_8));
        var facts=new ArrayList<Fact>();
        for(var id:candidates.keySet().stream().sorted().toList()){
            if(counts.getOrDefault(id,0)!=1)throw invalid("duplicate-resident");var item=found.get(id);
            facts.add(new Fact(item.receipt,item.route,item.image,index.transaction(item.receipt.transactionId()).sealedSequence(),item.chunkDigest,
                    item.nodeDigest,scanDigest,manifest.chunks().size(),1,batch.readSession(),batch.writeGeneration(),manifest.digest()));
        }
        return List.copyOf(facts);
    }
    private static void walk(NbtList nodes,int depth,boolean standalone,FoodTransactionJournalIndex index,
            Map<UUID,FoodTransactionJournalIndex.Endpoint> candidates,Map<UUID,Integer> counts,Map<UUID,Found> found,
            int x,int z,String chunkDigest,byte[] chunkBytes,int[] visited,java.util.Set<UUID> allEntities){
        if(depth>=64||nodes.size()>4096)throw invalid("entity-capacity");
        for(var element:nodes){var node=(NbtCompound)element;
            if(++visited[0]>4096)throw invalid("entity-capacity");
            if(!node.contains("UUID",11)||!node.containsUuid("UUID"))throw invalid("entity-uuid");var id=node.getUuid("UUID");
            if(!allEntities.add(id))throw invalid("duplicate-entity-uuid");
            if(allEntities.size()>65536)throw invalid("scan-entity-capacity");
            if(node.contains(FoodEndpointReceipt.TAG)){
                var rawReceipt=FoodEndpointReceipt.fromNbt(node.get(FoodEndpointReceipt.TAG));
                var target=candidates.get(rawReceipt.identity().endpointId());
                if(target!=null&&(!rawReceipt.equals(target.receipt())||!id.equals(rawReceipt.identity().endpointId())))throw invalid("receipt-root-identity");
            }
            if(node.contains(FoodEndpointBirth.TAG)&&candidates.containsKey(FoodEndpointBirth.fromNbt(node.get(FoodEndpointBirth.TAG)).identity().endpointId()))throw invalid("legacy-target-birth");
            if(node.contains(FoodBirthCancellation.TAG)&&candidates.containsKey(FoodBirthCancellation.fromNbt(node.get(FoodBirthCancellation.TAG)).identity().endpointId()))throw invalid("legacy-target-cancellation");
            if(node.contains(FoodResidentMigrationMarker.TAG)&&candidates.containsKey(FoodResidentMigrationMarker.fromNbt(node.get(FoodResidentMigrationMarker.TAG)).receipt().identity().endpointId()))throw invalid("legacy-target-marker");
            if(candidates.containsKey(id)){
                if(counts.merge(id,1,Integer::sum)!=1)throw invalid("duplicate-resident");
                var expected=candidates.get(id).receipt();
                if(!standalone||node.contains("Passengers")||!"minecraft:villager".equals(node.getString("id"))
                        ||node.contains(FoodEndpointBirth.TAG)||node.contains(FoodBirthCancellation.TAG)||node.contains(FoodResidentMigrationMarker.TAG)
                        ||!expected.equals(FoodEndpointReceipt.fromNbt(node.get(FoodEndpointReceipt.TAG)))
                        ||x!=(expected.identity().x()>>4)||z!=(expected.identity().z()>>4))throw invalid("original-identity");
                if(node.contains("jev_city_food_v1")){
                    var food=ResidentFoodState.fromNbt(node.get("jev_city_food_v1"));
                    if(!food.writable()||!expected.identity().cityId().equals(food.city()))throw invalid("food-ledger");
                }
                var projection=FoodEndpointSnapshot.capture(expected.identity().dimension(),"entities",x,z,chunkBytes,false);
                var position=projection.positions().get(id);
                if(position==null||((int)Math.floor(position.x())>>4)!=x||((int)Math.floor(position.z())>>4)!=z)throw invalid("resident-position");
                var projected=projection.endpoints().stream().filter(e->e.receipt().equals(expected)).toList();
                if(projected.size()!=1||projected.getFirst().image().size()!=8
                        ||index.validateSnapshot(expected,projected.getFirst().image())!=FoodTransactionJournalIndex.SnapshotMatch.HISTORICAL_SEALED)throw invalid("current-image");
                var route=new FoodEndpointSaveWitness.Route(expected.identity().dimension(),"entities",x,z);
                found.put(id,new Found(expected,route,projected.getFirst().image(),chunkDigest,
                        FoodEndpointSaveWitness.snapshotDigest(FoodInventoryImage.canonicalBytes(node,FoodLegacyNativeReadAccess.MAX_CHUNK_BYTES))));
            }
            walk(list(node,"Passengers",false),depth+1,false,index,candidates,counts,found,x,z,chunkDigest,chunkBytes,visited,allEntities);
        }
    }
    private static NbtList list(NbtCompound node,String name,boolean required){
        if(!node.contains(name)){if(required)throw invalid("entity-list");return new NbtList();}
        if(!(node.get(name) instanceof NbtList list)||!list.isEmpty()&&list.getHeldType()!=10)throw invalid("entity-list");return list;
    }
    private static IllegalArgumentException invalid(String reason){return new IllegalArgumentException("legacy-route-bootstrap-"+reason);}
}
