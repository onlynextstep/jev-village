package dev.zyzy.jev.city.durability;

import java.util.HashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;

/** Read-only terminal-child rejection before vanilla constructs or tracks entities.
 * This is neither recovery material nor a save witness. Active cancellation still
 * needs its original native object, so cancellation alone does not deny loading. */
public final class FoodScatterChildLoadGuard {
    private static final int MAX_NODES=4096, MAX_DEPTH=64;
    private FoodScatterChildLoadGuard() { }

    /** Shared raw-load and pre-UUID-exposure tombstone check; no IO or mutation. */
    public static boolean isTerminalChild(FoodTransactionJournalIndex index,UUID uuid) {
        Objects.requireNonNull(index);Objects.requireNonNull(uuid);
        var head=index.effectiveChildHead(uuid);if(head==null)return false;
        if(head.state()==FoodTransactionJournalIndex.ChildAuthorityState.TRANSFERRED
                ||head.state()==FoodTransactionJournalIndex.ChildAuthorityState.DESTROYED)return true;
        if(head.state()!=FoodTransactionJournalIndex.ChildAuthorityState.CANCELLED)return false;
        var scatter=index.scatter(head.original().finalOrigin().scatterOperation());
        return scatter!=null&&scatter.seal()!=null;
    }

    public static void validate(FoodEndpointSaveWitness.Route route, Optional<NbtCompound> raw,
                                FoodTransactionJournalIndex index) {
        Objects.requireNonNull(route);Objects.requireNonNull(raw);Objects.requireNonNull(index);
        if(!route.storageType().equals("entities"))throw invalid("route");
        var absent=new HashSet<UUID>();
        for(var scatter:index.scatters().values()) {
            if(scatter.seal()==null)continue;
            for(var child:scatter.plan().children()) {
                if(isTerminalChild(index,child.childUuid()))absent.add(child.childUuid());
            }
        }
        if(raw.isEmpty()||absent.isEmpty())return;
        var chunk=raw.get();
        if(!chunk.contains("Position",NbtElement.INT_ARRAY_TYPE)
                ||!java.util.Arrays.equals(chunk.getIntArray("Position"),new int[]{route.chunkX(),route.chunkZ()})
                ||!chunk.contains("Entities",NbtElement.LIST_TYPE))throw invalid("chunk");
        var roots=chunk.getList("Entities",NbtElement.COMPOUND_TYPE);
        if(roots.size()!=((net.minecraft.nbt.NbtList)chunk.get("Entities")).size())throw invalid("entities");
        int[] count={0};
        for(var value:roots)inspect((NbtCompound)value,absent,0,count);
    }

    /** Only exposes the actual fixed target image to the recovery owner. Even a
     * before image after SOURCE_INTENT remains conflicting recovery evidence;
     * loading it does not authorize saving, consumption, payment or unlocking. */
    public static boolean validateTargetLoad(FoodTransactionJournalIndex index,
            FoodEndpointSaveWitness.Route route,NbtCompound node) {
        Objects.requireNonNull(index);Objects.requireNonNull(route);Objects.requireNonNull(node);
        if(!node.containsUuid("UUID"))throw invalid("uuid");
        var matches=index.childPickups().values().stream().filter(p->p.active()
                &&p.plan().targetUuid().equals(node.getUuid("UUID"))).toList();
        if(matches.isEmpty())return false;
        if(matches.size()!=1)throw invalid("target-owner");
        var current=matches.getFirst();var plan=current.plan();
        if(!route.equals(plan.targetRoute())||!node.getString("id").equals("minecraft:villager")
                ||node.contains("Passengers")&&(!(node.get("Passengers") instanceof net.minecraft.nbt.NbtList p)||!p.isEmpty()))throw invalid("target-native-root");
        var chunk=new NbtCompound();chunk.putIntArray("Position",new int[]{route.chunkX(),route.chunkZ()});
        var roots=new net.minecraft.nbt.NbtList();roots.add(node.copy());chunk.put("Entities",roots);
        var projection=FoodEndpointSnapshot.capture(route.dimension(),route.storageType(),route.chunkX(),route.chunkZ(),
                FoodInventoryImage.canonicalBytes(chunk,FoodSaveAdmissionBridge.MAX_SNAPSHOT_BYTES),false);
        var receipt=FoodEndpointReceipt.fromNbt(node.get(FoodEndpointReceipt.TAG));
        if(receipt.equals(plan.targetBefore()))plan.requireTarget(projection,plan.targetBefore(),plan.targetBeforeImage());
        else if(current.committed()!=null&&receipt.equals(current.committed().targetAfter()))
            plan.requireTarget(projection,current.committed().targetAfter(),plan.targetAfterImage());
        else throw invalid("target-stage-or-head");
        return true;
    }

    private static void inspect(NbtCompound node,Set<UUID> absent,int depth,int[] count) {
        if(depth>MAX_DEPTH||++count[0]>MAX_NODES)throw invalid("capacity");
        if(!node.containsUuid("UUID"))throw invalid("uuid");
        reject(absent,node.getUuid("UUID"));
        if(node.contains(FoodScatterItemOrigin.TAG))reject(absent,FoodScatterItemOrigin.fromNbt(node.get(FoodScatterItemOrigin.TAG)).childUuid());
        if(node.contains(FoodEndpointReceipt.TAG))reject(absent,FoodEndpointReceipt.fromNbt(node.get(FoodEndpointReceipt.TAG)).identity().endpointId());
        if(node.contains(FoodEndpointBirth.TAG))reject(absent,FoodEndpointBirth.fromNbt(node.get(FoodEndpointBirth.TAG)).identity().endpointId());
        if(node.contains(FoodBirthCancellation.TAG))reject(absent,FoodBirthCancellation.fromNbt(node.get(FoodBirthCancellation.TAG)).identity().endpointId());
        if(node.contains("Passengers")) {
            if(!node.contains("Passengers",NbtElement.LIST_TYPE))throw invalid("passengers");
            var passengers=node.getList("Passengers",NbtElement.COMPOUND_TYPE);
            if(passengers.size()!=((net.minecraft.nbt.NbtList)node.get("Passengers")).size())throw invalid("passengers");
            for(var value:passengers)inspect((NbtCompound)value,absent,depth+1,count);
        }
    }
    private static void reject(Set<UUID> absent,UUID uuid) { if(absent.contains(uuid))throw invalid("terminal-child-revival"); }
    private static IllegalArgumentException invalid(String reason) {return new IllegalArgumentException("food-scatter-load-"+reason);}
}
