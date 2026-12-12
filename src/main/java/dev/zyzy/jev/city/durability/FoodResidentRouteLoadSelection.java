package dev.zyzy.jev.city.durability;

import java.util.*;
import net.minecraft.nbt.*;

/** Pure raw-NBT selection before entity construction. Failure leaves caller-owned bytes untouched. */
public final class FoodResidentRouteLoadSelection {
    private FoodResidentRouteLoadSelection(){}
    private static final int MAX_NODES=4096,MAX_DEPTH=64;
    public static Set<FoodEndpointSaveWitness.Route> pairedRoutes(FoodEndpointSaveWitness.Route requested,FoodTransactionJournalIndex index){
        var result=new HashSet<FoodEndpointSaveWitness.Route>();
        if(index!=null)for(var m:index.migrations().values())if(m.stage()!=FoodTransactionJournalIndex.MigrationStage.SEALED
                &&(requested.equals(m.plan().from())||requested.equals(m.plan().to()))){result.add(m.plan().from());result.add(m.plan().to());}
        result.remove(requested);if(result.size()>1)throw invalid("paired-read-capacity");return Set.copyOf(result);
    }
    public static Optional<NbtCompound> select(FoodEndpointSaveWitness.Route requested,Optional<NbtCompound> raw,
            Map<FoodEndpointSaveWitness.Route,Optional<NbtCompound>> paired,FoodTransactionJournalIndex index){
        Objects.requireNonNull(requested);Objects.requireNonNull(raw);Objects.requireNonNull(paired);
        if(index==null)return raw.map(NbtCompound::copy);
        var routes=pairedRoutes(requested,index);if(!paired.keySet().containsAll(routes)||paired.size()>1)throw invalid("missing-paired-read");
        var documents=new HashMap<FoodEndpointSaveWitness.Route,Optional<NbtCompound>>(paired);documents.put(requested,raw);
        for(var entry:documents.entrySet()){
            validateChunk(entry.getKey(),entry.getValue());
            FoodScatterChildLoadGuard.validate(entry.getKey(),entry.getValue(),index);
            if(entry.getValue().isPresent())for(var root:roots(entry.getValue().get()))checkMarkers(root,index,0);
        }
        var output=raw.map(NbtCompound::copy).orElse(null);
        // A forced child-death takeover is a tombstone, including a still-saved
        // original live BEFORE. Validate that original actual copy, then remove
        // it before vanilla constructs a UUID; never synthesize the planned AFTER.
        for(var pickup:index.childPickups().values()){
            var death=pickup.death();if(death==null||output==null)continue;
            var plan=pickup.plan();if(!plan.targetRoute().dimension().equals(requested.dimension()))continue;
            var node=find(Optional.of(output),plan.targetUuid());if(node==null)continue;
            if(!requested.equals(plan.targetRoute())||!node.getString("id").equals("minecraft:villager")
                    ||node.contains("Passengers")&&!list(node,"Passengers").isEmpty())throw invalid("child-death-native-root");
            var receipt=FoodEndpointReceipt.fromNbt(node.get(FoodEndpointReceipt.TAG));
            var image=requireEndpoint(node,plan.targetBirth(),null,receipt,requested,null);
            if(!FoodActiveResidentDeathContext.matches(receipt,image,plan.targetBefore(),plan.targetBeforeImage())
                    &&!(pickup.committed()!=null&&FoodActiveResidentDeathContext.matches(receipt,image,pickup.committed().targetAfter(),plan.targetAfterImage())))
                throw invalid("child-death-native-ancestor-conflict");
            replace(output,plan.targetUuid(),null);
        }
        for(var death:index.deaths().values()){
            var plan=death.plan();if(!plan.route().dimension().equals(requested.dimension())||output==null)continue;
            var node=find(Optional.of(output),plan.rootUuid());if(node==null)continue;
            var receipt=FoodEndpointReceipt.fromNbt(node.get(FoodEndpointReceipt.TAG));
            if(receipt.phase()==FoodEndpointReceipt.Phase.DESTROYED||receipt.phase()==FoodEndpointReceipt.Phase.SCATTERED||node.contains(FoodResidentMigrationMarker.TAG))throw invalid("death-native-terminal-or-migration-tag");
            var image=requireEndpoint(node,plan.birth(),plan.legacyOrigin(),receipt,requested,null);
            if(plan.activeParent()!=null){var c=plan.activeParent();if(!FoodActiveResidentDeathContext.matches(receipt,image,c.parent().targetBefore(),c.parent().targetBeforeImage())&&!(c.committed()!=null&&FoodActiveResidentDeathContext.matches(receipt,image,c.committed().target(),c.parent().targetAfterImage())))throw invalid("death-active-native-ancestor-conflict");}
            else requireFinancialMatch(index.validateObsoleteRouteSnapshot(receipt,image));
            replace(output,plan.rootUuid(),null);
        }
        for(var bound:index.routeHeads().values()){
            if(!bound.route().dimension().equals(requested.dimension())||index.death(bound.rootUuid())!=null
                    ||index.childPickupDeathForTarget(bound.rootUuid())!=null)continue;
            var migration=index.migration(bound.rootUuid());
            if(migration!=null&&migration.stage()!=FoodTransactionJournalIndex.MigrationStage.SEALED
                    &&(requested.equals(migration.plan().from())||requested.equals(migration.plan().to()))){
                var plan=migration.plan();
                var source=find(documents.get(plan.from()),plan.rootUuid());
                var destination=find(documents.get(plan.to()),plan.rootUuid());
                if(source!=null)requireEndpoint(source,plan.birth(),plan.legacyOrigin(),plan.receipt(),plan.from(),null);
                NbtCompound selected=null;
                if(destination!=null&&matchesDestination(plan,destination))selected=destination;
                else if(migration.stage()==FoodTransactionJournalIndex.MigrationStage.PREPARED&&destination!=null
                        &&!destination.contains(FoodResidentMigrationMarker.TAG)&&source!=null){
                    // PREPARED force can precede marker installation. Both actual native
                    // copies must prove the same frozen physical image. This selection is
                    // not a positive-save witness: the owner must save the marker and prove it.
                    requireEndpoint(source,plan.birth(),plan.legacyOrigin(),plan.receipt(),plan.from(),plan.image());
                    requireEndpoint(destination,plan.birth(),plan.legacyOrigin(),plan.receipt(),plan.to(),plan.image());
                    selected=destination.copy();var latest=FoodInventoryImage.readCanonical(plan.residentNbt(),FoodTransactionWal.MAX_PAYLOAD_BYTES);
                    mergeFood(selected,latest);selected.put(FoodResidentMigrationMarker.TAG,plan.marker().toNbt());
                }
                else if(migration.stage()==FoodTransactionJournalIndex.MigrationStage.PREPARED&&destination==null&&source!=null){
                    // A real original copy is required. This is not an unconditional WAL spawn.
                    // A source still saved before legitimate native consumption can have a
                    // different full image. That case remains unknown: never overwrite its
                    // inventory with plan.image or revive a historical APPLIED balance.
                    requireEndpoint(source,plan.birth(),plan.legacyOrigin(),plan.receipt(),plan.from(),plan.image());
                    selected=source.copy();var latest=FoodInventoryImage.readCanonical(plan.residentNbt(),FoodTransactionWal.MAX_PAYLOAD_BYTES);
                    selected.put("Pos",latest.get("Pos").copy());
                    mergeFood(selected,latest);selected.put(FoodResidentMigrationMarker.TAG,plan.marker().toNbt());
                }else throw invalid("migration-destination-unknown");
                if(requested.equals(plan.to())){
                    if(output==null){
                        // Keep the native source chunk's DataVersion and header; do not feed a newly
                        // synthesized unversioned compound into vanilla's old-version data fixer.
                        output=documents.get(plan.from()).orElseThrow().copy();
                        output.putIntArray("Position",new int[]{requested.chunkX(),requested.chunkZ()});output.put("Entities",new NbtList());
                    }
                    replace(output,plan.rootUuid(),selected);
                }else if(output!=null)replace(output,plan.rootUuid(),null);
            }else if(output!=null){
                var node=find(Optional.of(output),bound.rootUuid());
                if(node!=null){
                    var current=index.endpoint(bound.rootUuid());
                    if(current==null)throw invalid("bound-financial-missing");
                    var receipt=FoodEndpointReceipt.fromNbt(node.get(FoodEndpointReceipt.TAG));
                    var image=requireEndpoint(node,bound.birth(),bound.legacyOrigin(),receipt,requested,null);
                    if(!requested.equals(bound.route())){
                        // Suppress a journal-known old copy before vanilla UUID deduplication.
                        // Its receipt need not be the current financial head. This grants no
                        // loading, save, recovery, inventory or unlock permission to that copy.
                        requireFinancialMatch(index.validateObsoleteRouteSnapshot(receipt,image));
                        replace(output,bound.rootUuid(),null);
                    }
                    else{
                        if(!FoodScatterChildLoadGuard.validateTargetLoad(index,requested,node))
                            requireFinancialMatch(index.validateLoadSnapshot(receipt,image));
                        var retirement=migration==null?null:index.markerRetirement(migration.plan().operationId());
                        if(migration!=null&&migration.stage()==FoodTransactionJournalIndex.MigrationStage.SEALED&&retirement==null
                                &&!node.contains(FoodResidentMigrationMarker.TAG))throw invalid("migration-marker-missing-before-retirement");
                        if(retirement!=null&&retirement.active()
                                &&(!FoodResidentRouteIdentity.same(retirement.plan().birth(),retirement.plan().legacyOrigin(),bound.birth(),bound.legacyOrigin())||!retirement.plan().receipt().equals(receipt)
                                ||!Arrays.equals(retirement.plan().currentImage().bytes(),image.bytes())))throw invalid("retirement-pending-current-image");
                        if(node.contains(FoodResidentMigrationMarker.TAG)){
                            var marker=FoodResidentMigrationMarker.fromNbt(node.get(FoodResidentMigrationMarker.TAG));
                            if(index.markerRetired(marker))throw invalid("retirement-marker-resurrected");
                            if(migration==null||migration.stage()!=FoodTransactionJournalIndex.MigrationStage.SEALED||!marker.equals(migration.plan().marker()))throw invalid("bound-marker-unknown");
                        }
                    }
                }
            }
        }
        // Unknown migration metadata must never silently reach vanilla UUID deduplication.
        if(output!=null)for(var node:roots(output))checkMarkers(node,index,0);
        return Optional.ofNullable(output);
    }
    private static boolean matchesDestination(FoodResidentMigrationPlan plan,NbtCompound node){
        if(!node.contains(FoodResidentMigrationMarker.TAG))return false;
        var marker=FoodResidentMigrationMarker.fromNbt(node.get(FoodResidentMigrationMarker.TAG));
        if(!marker.equals(plan.marker()))throw invalid("destination-marker-conflict");
        requireEndpoint(node,plan.birth(),plan.legacyOrigin(),plan.receipt(),plan.to(),plan.image());return true;
    }
    private static void requireFinancialMatch(FoodTransactionJournalIndex.SnapshotMatch match){
        if(match==FoodTransactionJournalIndex.SnapshotMatch.CONFLICT||match==FoodTransactionJournalIndex.SnapshotMatch.UNKNOWN)
            throw invalid("endpoint-financial-causality");
    }
    private static FoodInventoryImage requireEndpoint(NbtCompound node,FoodEndpointBirth birth,FoodLegacyResidentRouteOrigin legacyOrigin,FoodEndpointReceipt receipt,
            FoodEndpointSaveWitness.Route route,FoodInventoryImage expected){
        try{FoodResidentRouteIdentity.requireNativeIdentity(birth,legacyOrigin,receipt,node);}
        catch(RuntimeException rejected){throw invalid("endpoint-identity");}
        var chunk=new NbtCompound();chunk.putIntArray("Position",new int[]{route.chunkX(),route.chunkZ()});var list=new NbtList();list.add(node.copy());chunk.put("Entities",list);
        var projection=FoodEndpointSnapshot.capture(route.dimension(),"entities",route.chunkX(),route.chunkZ(),FoodInventoryImage.canonicalBytes(chunk,FoodTransactionWal.MAX_PAYLOAD_BYTES),false);
        if(projection.endpoints().size()!=1)throw invalid("endpoint-current-image");
        var actualImage=projection.endpoints().getFirst().image();
        try{FoodResidentRouteIdentity.requireProjection(birth,legacyOrigin,receipt,projection,expected==null?actualImage:expected);}
        catch(RuntimeException rejected){throw invalid("endpoint-current-image");}
        var pos=node.getList("Pos",6);if(pos.size()!=3||((int)Math.floor(pos.getDouble(0)/16))!=route.chunkX()
                ||((int)Math.floor(pos.getDouble(2)/16))!=route.chunkZ())throw invalid("endpoint-position");
        if(node.contains("jev_city_food_v1")){
            var food=food(node.get("jev_city_food_v1"));
            if(!receipt.identity().cityId().equals(food.city()))throw invalid("endpoint-food-city");
        }
        return projection.endpoints().getFirst().image();
    }
    private static void mergeFood(NbtCompound source,NbtCompound plan){
        String tag="jev_city_food_v1";if(!source.contains(tag)&&!plan.contains(tag))return;
        var actual=food(source.get(tag));var captured=food(plan.get(tag));
        if(!actual.city().equals(captured.city()))throw invalid("food-clock-invalid");
        long at=actual.due()*24000+actual.progress(),pt=captured.due()*24000+captured.progress();
        if(pt>=at&&captured.meals()>=actual.meals()&&captured.missed()>=actual.missed())source.put(tag,plan.get(tag).copy());
        else if(at>=pt&&actual.meals()>=captured.meals()&&actual.missed()>=captured.missed()){} // Keep the newer actual native ledger.
        else throw invalid("food-clock-conflict");
    }
    private record FoodClock(UUID city,long due,int progress,long meals,long missed){}
    private static FoodClock food(NbtElement value){
        if(!(value instanceof NbtCompound n)||!n.contains("schema",3)||n.getInt("schema")!=1
                ||!n.contains("city",8)||!n.contains("progress",3)||!n.contains("pending",1))throw invalid("food-format");
        for(var key:List.of("due","meals","missed"))if(!n.contains(key,4))throw invalid("food-format");
        var city=UUID.fromString(n.getString("city"));long due=n.getLong("due"),meals=n.getLong("meals"),missed=n.getLong("missed");int progress=n.getInt("progress"),pending=n.getByte("pending");
        if(due<0||due>1_000_000_000L||meals<0||meals>due||missed<0||missed>due||pending<0||pending>1
                ||due!=meals+missed+pending||progress<0||progress>=24000||progress%20!=0)throw invalid("food-ledger");
        return new FoodClock(city,due,progress,meals,missed);
    }
    private static void validateChunk(FoodEndpointSaveWitness.Route route,Optional<NbtCompound> raw){
        if(!"entities".equals(route.storageType()))throw invalid("storage-type");if(raw.isEmpty())return;
        var chunk=raw.get();if(!chunk.contains("Position",11)||!Arrays.equals(chunk.getIntArray("Position"),new int[]{route.chunkX(),route.chunkZ()}))throw invalid("chunk-position");
        var seen=new HashSet<UUID>();int[] count={0};for(var n:roots(chunk))validateNode(n,seen,count,0);
    }
    private static void validateNode(NbtCompound n,Set<UUID> seen,int[] count,int depth){
        if(depth>=MAX_DEPTH||++count[0]>MAX_NODES||!n.containsUuid("UUID")||!seen.add(n.getUuid("UUID")))throw invalid("entity-tree");
        if(n.contains("Passengers"))for(var child:list(n,"Passengers"))validateNode(child,seen,count,depth+1);
    }
    private static List<NbtCompound> roots(NbtCompound n){return list(n,"Entities");}
    private static List<NbtCompound> list(NbtCompound n,String key){
        if(!(n.get(key) instanceof NbtList list)||(!list.isEmpty()&&list.getHeldType()!=10)||list.size()>MAX_NODES)throw invalid("entity-list");
        var result=new ArrayList<NbtCompound>();for(int i=0;i<list.size();i++)result.add(list.getCompound(i));return result;
    }
    private static NbtCompound find(Optional<NbtCompound> chunk,UUID id){
        if(chunk==null)throw invalid("missing-route");if(chunk.isEmpty())return null;
        NbtCompound found=null;for(var root:roots(chunk.get())){
            if(root.getUuid("UUID").equals(id))found=root;
            else if(contains(root,id,0))throw invalid("managed-passenger-unsupported");
        }return found;
    }
    private static boolean contains(NbtCompound node,UUID id,int depth){
        if(depth>=MAX_DEPTH)throw invalid("depth");if(node.getUuid("UUID").equals(id))return true;
        if(node.contains("Passengers"))for(var child:list(node,"Passengers"))if(contains(child,id,depth+1))return true;return false;
    }
    private static void replace(NbtCompound chunk,UUID id,NbtCompound replacement){
        var list=new NbtList();for(var node:roots(chunk))if(!node.getUuid("UUID").equals(id))list.add(node.copy());
        if(replacement!=null)list.add(replacement.copy());chunk.put("Entities",list);
    }
    private static void checkMarkers(NbtCompound node,FoodTransactionJournalIndex index,int depth){
        if(depth>=MAX_DEPTH)throw invalid("depth");
        // A forged UUID must not turn a known route endpoint into an unrelated node and
        // coexist with a fallback copy of that endpoint.
        if(node.contains(FoodEndpointBirth.TAG)){
            var born=FoodEndpointBirth.fromNbt(node.get(FoodEndpointBirth.TAG));
            if((index.routeHead(born.identity().endpointId())!=null||index.death(born.identity().endpointId())!=null)&&!node.getUuid("UUID").equals(born.identity().endpointId()))throw invalid("bound-root-identity");
        }
        if(node.contains(FoodEndpointReceipt.TAG)){
            var receipt=FoodEndpointReceipt.fromNbt(node.get(FoodEndpointReceipt.TAG));
            if((index.routeHead(receipt.identity().endpointId())!=null||index.death(receipt.identity().endpointId())!=null)&&!node.getUuid("UUID").equals(receipt.identity().endpointId()))throw invalid("bound-root-identity");
        }
        if(node.contains(FoodResidentMigrationMarker.TAG)){
            var marker=FoodResidentMigrationMarker.fromNbt(node.get(FoodResidentMigrationMarker.TAG));var migration=index.migrationHistory().get(marker.operationId());
            if(migration==null||!marker.equals(migration.plan().marker())||!node.getUuid("UUID").equals(marker.rootUuid()))throw invalid("unknown-marker");
            if(marker.legacyOrigin()==null){
                if(!marker.birth().equals(FoodEndpointBirth.fromNbt(node.get(FoodEndpointBirth.TAG)))
                        ||!marker.receipt().equals(FoodEndpointReceipt.fromNbt(node.get(FoodEndpointReceipt.TAG))))throw invalid("marker-endpoint-identity");
            }else{
                try{FoodResidentRouteIdentity.requireNativeIdentity(null,marker.legacyOrigin(),marker.receipt(),node);}
                catch(RuntimeException rejected){throw invalid("marker-endpoint-identity");}
            }
        }
        if(node.contains("Passengers"))for(var child:list(node,"Passengers"))checkMarkers(child,index,depth+1);
    }
    private static IllegalArgumentException invalid(String reason){return new IllegalArgumentException("food-route-load-"+reason);}
}
