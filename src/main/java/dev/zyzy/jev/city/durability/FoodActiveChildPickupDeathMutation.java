package dev.zyzy.jev.city.durability;

import java.util.*;
import java.util.function.Supplier;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.server.world.ServerWorld;

/** Only the fixed delivered-death plan's original source may be discarded.
 * There is no inventory mutation, actor resurrection or parent-wide scope. */
public final class FoodActiveChildPickupDeathMutation {
    private FoodActiveChildPickupDeathMutation() { }
    private record Capability(ItemEntity item,FoodActiveChildPickupDeathPlan plan,
            Supplier<FoodTransactionJournalIndex> index,String head,long thread) { }
    private static final ThreadLocal<Capability> ACTIVE=new ThreadLocal<>();
    public static void remove(ItemEntity item,FoodActiveChildPickupDeathPlan plan,
            Supplier<FoodTransactionJournalIndex> index,String expectedHead){
        var cap=new Capability(item,plan,index,expectedHead,Thread.currentThread().threadId());
        require(cap);if(ACTIVE.get()!=null)throw invalid();ACTIVE.set(cap);
        try{item.discard();if(!item.isRemoved()||item.getRemovalReason()!=Entity.RemovalReason.DISCARDED)throw invalid();}
        finally{ACTIVE.remove();}
    }
    public static boolean sourceRemovalAllowed(ItemEntity item,Entity.RemovalReason reason){
        var c=ACTIVE.get();if(c==null||c.item()!=item||reason!=Entity.RemovalReason.DISCARDED||c.thread()!=Thread.currentThread().threadId())return false;
        try{require(c);return true;}catch(RuntimeException stale){return false;}
    }
    private static void require(Capability c){
        if(c.item()==null||c.plan()==null||c.index()==null||c.plan().sourceRetained()||c.thread()!=Thread.currentThread().threadId()
                ||!(c.item().getWorld() instanceof ServerWorld world)||!world.getServer().isOnThread()
                ||world.getEntity(c.item().getUuid())!=c.item()||c.item().isRemoved()||!c.item().isAlive()
                ||c.item().hasVehicle()||c.item().hasPassengers())throw invalid();
        var index=c.index().get();var d=index==null?null:index.childPickupDeath(c.plan().transactionId());
        if(d==null||d.seal()!=null||!d.latestHash().equals(c.head())||!Arrays.equals(d.plan().encode(),c.plan().encode())
                ||!world.getRegistryKey().getValue().toString().equals(c.plan().sourceRoute().dimension()))throw invalid();
        var p=c.plan().context().plan();var s=((FoodScatterItemAccess)c.item()).jev$scatterItemState();
        if(!c.item().getUuid().equals(p.sourceUuid())||!s.held()||s.applicationActive()||!s.writable()
                ||!p.originalOrigin().equals(s.origin())||!p.sourceBefore().equals(s.endpoint().receipt())
                ||!s.matchesActual(c.item().getStack(),world.getRegistryManager())
                ||!FoodSourceScatterPlan.same(p.sourceBeforeImage(),FoodInventoryImage.fromStacks(List.of(c.item().getStack()),world.getRegistryManager()))
                ||Double.compare(c.item().getX(),p.sourceX())!=0||Double.compare(c.item().getY(),p.sourceY())!=0||Double.compare(c.item().getZ(),p.sourceZ())!=0)throw invalid();
    }
    private static IllegalStateException invalid(){return new IllegalStateException("food-child-death-original-source-mutation");}
}
