package dev.zyzy.jev.city.durability;

import java.util.Objects;
import java.util.function.BooleanSupplier;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.ChunkPos;

/** One synchronous native request; it does not grant admission or prove a save. */
public final class FoodSealedDeathEmptySave {
    private record Request(Object world,FoodEndpointSaveWitness.Route route) {}
    private static final ThreadLocal<Request> CURRENT=new ThreadLocal<>();
    private FoodSealedDeathEmptySave() {}
    public static boolean request(ServerWorld world,FoodTransactionJournalIndex index,
            FoodScatterChildReproofRecords.Context context,BooleanSupplier nativeRequest){
        if(!world.getServer().isOnThread()||world.getEntity(context.targetReceipt().identity().endpointId())!=null)
            throw new IllegalStateException("sealed-death-empty-save-live-or-thread");
        String dimension=world.getRegistryKey().getValue().toString();
        return withValidatedRequest(world,dimension,index,context,nativeRequest);
    }
    static boolean withValidatedRequest(Object world,String dimension,FoodTransactionJournalIndex index,
            FoodScatterChildReproofRecords.Context context,BooleanSupplier nativeRequest){
        Objects.requireNonNull(world);Objects.requireNonNull(nativeRequest);
        index.requireChildReproofContext(context);
        var death=index.death(context.targetReceipt().identity().endpointId());
        var childDeath=index.childPickupDeathForTarget(context.targetReceipt().identity().endpointId());
        boolean ordinary=death!=null&&death.seal()!=null&&death.plan().destroyed().equals(context.targetReceipt());
        boolean child=childDeath!=null&&childDeath.seal()!=null
                &&childDeath.plan().targetDestroyed().equals(context.targetReceipt())
                &&childDeath.seal().headHash().equals(context.deathSealHash())
                &&index.childDeathVerifiedCurrent(childDeath.plan().transactionId());
        if(context.targetMode()!=FoodScatterChildReproofRecords.TargetMode.SEALED_DEATH_NEGATIVE
                ||!ordinary&&!child
                ||!context.targetRoute().dimension().equals(dimension)||!context.targetRoute().storageType().equals("entities"))
            throw new IllegalArgumentException("sealed-death-empty-save-current-context");
        return within(world,context.targetRoute(),nativeRequest);
    }
    /** Recovered sealed death owns a separate fresh Negative; a child's proof is not its proof. */
    public static boolean request(ServerWorld world,FoodTransactionJournalIndex index,
            FoodResidentDeathPlan plan,BooleanSupplier nativeRequest){
        if(!world.getServer().isOnThread()||world.getEntity(plan.rootUuid())!=null)
            throw new IllegalStateException("sealed-death-empty-save-live-or-thread");
        return withValidatedRequest(world,world.getRegistryKey().getValue().toString(),index,plan,nativeRequest);
    }
    static boolean withValidatedRequest(Object world,String dimension,FoodTransactionJournalIndex index,
            FoodResidentDeathPlan plan,BooleanSupplier nativeRequest){
        Objects.requireNonNull(world);Objects.requireNonNull(nativeRequest);Objects.requireNonNull(plan);
        var death=index.death(plan.rootUuid());
        if(death==null||death.seal()==null||!death.plan().equals(plan)
                ||!death.seal().planHash().equals(plan.headHash())
                ||!plan.route().dimension().equals(dimension)||!plan.route().storageType().equals("entities"))
            throw new IllegalArgumentException("sealed-death-empty-save-current-plan");
        return within(world,plan.route(),nativeRequest);
    }
    private static boolean within(Object world,FoodEndpointSaveWitness.Route route,BooleanSupplier nativeRequest){
        if(CURRENT.get()!=null)throw new IllegalStateException("sealed-death-empty-save-nested");
        CURRENT.set(new Request(world,route));
        try{return nativeRequest.getAsBoolean();}finally{CURRENT.remove();}
    }
    /** Exact active/settled child-death request. This only makes vanilla emit its
     * real empty write; the death owner still forces capture and verifies IO. */
    public static boolean request(ServerWorld world,FoodTransactionJournalIndex index,
            FoodActiveChildPickupDeathPlan plan,FoodEndpointSaveWitness.Route route,BooleanSupplier nativeRequest){
        if(!world.getServer().isOnThread())throw new IllegalStateException("child-death-empty-save-thread");
        boolean target=route.equals(plan.targetRoute()),source=route.equals(plan.sourceRoute());
        var authority=source?index.childDeathSourceAuthority(plan.transactionId()):null;
        if(target&&world.getEntity(plan.targetUuid())!=null
                ||source&&authority!=null&&!authority.presenceRequired()&&world.getEntity(plan.sourceUuid())!=null)
            throw new IllegalStateException("child-death-empty-save-live");
        return withChildDeathRequest(world,world.getRegistryKey().getValue().toString(),index,plan,route,nativeRequest);
    }
    static boolean withChildDeathRequest(Object world,String dimension,FoodTransactionJournalIndex index,
            FoodActiveChildPickupDeathPlan plan,FoodEndpointSaveWitness.Route route,BooleanSupplier nativeRequest){
        Objects.requireNonNull(world);Objects.requireNonNull(nativeRequest);
        var source=requireChildDeathRequest(index,plan,route,dimension);
        // A retained positive source makes this route nonempty. Use vanilla's
        // actual request without setting the narrow empty-write capability.
        if(route.equals(plan.sourceRoute())&&source.presenceRequired())return nativeRequest.getAsBoolean();
        return within(world,route,nativeRequest);
    }
    static boolean withValidatedRequest(Object world,String dimension,FoodTransactionJournalIndex index,
            FoodActiveChildPickupDeathPlan plan,FoodEndpointSaveWitness.Route route,BooleanSupplier nativeRequest){
        Objects.requireNonNull(world);Objects.requireNonNull(nativeRequest);
        var source=requireChildDeathRequest(index,plan,route,dimension);
        if(route.equals(plan.sourceRoute())&&source.presenceRequired())
            throw new IllegalArgumentException("child-death-empty-save-current-plan");
        return within(world,route,nativeRequest);
    }
    private static FoodActiveChildPickupDeathRecords.SourceAuthority requireChildDeathRequest(
            FoodTransactionJournalIndex index,FoodActiveChildPickupDeathPlan plan,FoodEndpointSaveWitness.Route route,String dimension){
        var death=index.childPickupDeath(plan.transactionId());var source=index.childDeathSourceAuthority(plan.transactionId());
        if(death==null||!java.util.Arrays.equals(death.plan().encode(),plan.encode())
                ||plan.requiredWalSequence()>index.sequence()||source==null
                ||!route.dimension().equals(dimension)||!route.storageType().equals("entities")
                ||!route.equals(plan.targetRoute())&&!route.equals(plan.sourceRoute()))
            throw new IllegalArgumentException("child-death-empty-save-current-plan");
        return source;
    }
    public static boolean forcesOriginalEmptyWrite(Object world,String dimension,long packed){
        var current=CURRENT.get();
        return current!=null&&current.world()==world&&current.route().dimension().equals(dimension)
                &&new ChunkPos(current.route().chunkX(),current.route().chunkZ()).toLong()==packed;
    }
}
