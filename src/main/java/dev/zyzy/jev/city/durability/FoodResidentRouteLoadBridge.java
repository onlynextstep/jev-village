package dev.zyzy.jev.city.durability;

import dev.zyzy.jev.city.CityFoodTransactionService;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.storage.ChunkPosKeyedStorage;

/** Nonblocking pre-deserialization route selection. Direct paired reads bypass this bridge. */
public final class FoodResidentRouteLoadBridge {
    private FoodResidentRouteLoadBridge(){}
    /** A cached empty route is not authority while journal loading is unresolved, or for a
     * managed route. Bypassing the cache performs the original asynchronous native read. */
    public static boolean mayUseEmptyCache(CompletionStage<FoodTransactionJournalIndex> authority,
            FoodEndpointSaveWitness.Route route){
        Objects.requireNonNull(authority);Objects.requireNonNull(route);
        try{
            var future=authority.toCompletableFuture();if(!future.isDone())return false;
            var index=future.getNow(null);if(index==null)return true;
            for(var death:index.deaths().values())if(death.plan().route().equals(route))return false;
            for(var bound:index.routeHeads().values())if(bound.route().equals(route))return false;
            for(var migration:index.migrations().values())if(migration.plan().from().equals(route)||migration.plan().to().equals(route))return false;
            for(var scatter:index.scatters().values())for(var child:scatter.plan().children())
                if(child.route().equals(route))return false;
            return true;
        }catch(RuntimeException unavailable){return false;}
    }
    public static boolean mayUseEmptyCache(MinecraftServer server,String dimension,ChunkPos pos){
        return mayUseEmptyCache(CityFoodTransactionService.routeLoadIndex(server),new FoodEndpointSaveWitness.Route(dimension,"entities",pos.x,pos.z));
    }
    public static CompletionStage<FoodTransactionJournalIndex> authority(MinecraftServer server,String dimension,ChunkPosKeyedStorage storage){
        return CityFoodTransactionService.legacyStartup(server,dimension,storage);
    }
    public static boolean mayUseEmptyCache(MinecraftServer server,String dimension,ChunkPosKeyedStorage storage,ChunkPos pos){
        return mayUseEmptyCache(authority(server,dimension,storage),new FoodEndpointSaveWitness.Route(dimension,"entities",pos.x,pos.z));
    }
    public static CompletableFuture<Optional<NbtCompound>> select(MinecraftServer server,String dimension,ChunkPosKeyedStorage storage,ChunkPos pos,
            CompletableFuture<Optional<NbtCompound>> raw,
            Function<ChunkPos,CompletableFuture<Optional<NbtCompound>>> directRead){
        return select(authority(server,dimension,storage),new FoodEndpointSaveWitness.Route(dimension,"entities",pos.x,pos.z),raw,
                paired->directRead.apply(new ChunkPos(paired.chunkX(),paired.chunkZ())),
                ()->CityFoodTransactionService.routeLoadIndex(server).toCompletableFuture().getNow(null));
    }
    /** Pure asynchronous bridge seam used by real-codec tests; never waits on the caller thread. */
    public static CompletableFuture<Optional<NbtCompound>> select(CompletionStage<FoodTransactionJournalIndex> authority,
            FoodEndpointSaveWitness.Route route,CompletableFuture<Optional<NbtCompound>> raw,
            Function<FoodEndpointSaveWitness.Route,CompletableFuture<Optional<NbtCompound>>> directRead){
        return select(authority,route,raw,directRead,()->null);
    }
    /** Refresh only immutable authority after all original native reads complete.
     * A new migration requiring an unread pair is rejected, never guessed or retried. */
    public static CompletableFuture<Optional<NbtCompound>> select(CompletionStage<FoodTransactionJournalIndex> authority,
            FoodEndpointSaveWitness.Route route,CompletableFuture<Optional<NbtCompound>> raw,
            Function<FoodEndpointSaveWitness.Route,CompletableFuture<Optional<NbtCompound>>> directRead,
            Supplier<FoodTransactionJournalIndex> latest){
        Objects.requireNonNull(authority);Objects.requireNonNull(route);Objects.requireNonNull(raw);Objects.requireNonNull(directRead);
        Objects.requireNonNull(latest);
        // Capture a private copy immediately when native read completes, before another callback can mutate it.
        var owned=raw.thenApply(value->value.map(NbtCompound::copy));
        return authority.thenCombine(owned,(index,value)->new Read(index,value))
                .thenCompose(read->{
                    var pairs=FoodResidentRouteLoadSelection.pairedRoutes(route,read.index);
                    if(pairs.isEmpty())return CompletableFuture.completedFuture(selectLatest(route,read,Map.of(),latest));
                    var paired=pairs.iterator().next();
                    return directRead.apply(paired).thenApply(value->
                            selectLatest(route,read,Map.of(paired,value.map(NbtCompound::copy)),latest));
                }).toCompletableFuture();
    }
    private static Optional<NbtCompound> selectLatest(FoodEndpointSaveWitness.Route route,Read read,
            Map<FoodEndpointSaveWitness.Route,Optional<NbtCompound>> paired,Supplier<FoodTransactionJournalIndex> latest){
        var current=latest.get();if(current==null)current=read.index;
        if(current!=null&&read.index!=null&&(!current.journalId().equals(read.index.journalId())
                ||current.sequence()<read.index.sequence()||current.sequence()==read.index.sequence()&&!current.headHash().equals(read.index.headHash())))
            throw new IllegalArgumentException("food-route-load-authority-regressed-or-foreign");
        if(!paired.keySet().containsAll(FoodResidentRouteLoadSelection.pairedRoutes(route,current)))
            throw new IllegalArgumentException("food-route-load-latest-pair-not-read");
        return FoodResidentRouteLoadSelection.select(route,read.raw,paired,current);
    }
    private record Read(FoodTransactionJournalIndex index,Optional<NbtCompound> raw){}
}
