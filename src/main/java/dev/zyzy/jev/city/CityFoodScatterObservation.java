package dev.zyzy.jev.city;

import dev.zyzy.jev.city.durability.*;
import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;

import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

/** Explicit development observation of vanilla execution. Never grants a receipt, permit or asset. */
public final class CityFoodScatterObservation {
    private CityFoodScatterObservation() { }
    private static final Map<MinecraftServer, Session> SESSIONS = new IdentityHashMap<>();
    private static final ThreadLocal<Frame> ACTIVE = new ThreadLocal<>();
    private static final int MAX_OBSERVATIONS = 8;
    private record Output(String phase, String path, String sha256, String failure) { }
    private static final class Entry {
        final UUID id = UUID.randomUUID();
        final AtomicReference<Output> output = new AtomicReference<>(new Output("ARMED", "", "", "none"));
        FoodScatterObservation observation;
    }
    private static final class Session {
        final ExecutorService writer = Executors.newSingleThreadExecutor(r -> {
            var thread = new Thread(r, "jev-scatter-observation-writer"); thread.setDaemon(true); return thread;
        });
        final ArrayList<Entry> entries = new ArrayList<>();
        ServerWorld world; BarrelBlockEntity barrel; BlockPos position; Entry armed;
        boolean stopping;
    }
    private static final class Frame {
        final Session session; final Entry entry; final ServerWorld world; final Inventory inventory;
        final FoodInventoryImage before;
        final ArrayList<FoodScatterObservation.Split> splits = new ArrayList<>();
        int nextSlot, slot = -1;
        FoodInventoryImage splitBefore, splitAfter, splitStack;
        String failure = "none";
        Frame(Session session, Entry entry, ServerWorld world, Inventory inventory) {
            this.session=session;this.entry=entry;this.world=world;this.inventory=inventory;
            before=FoodInventoryImage.capture(inventory,world.getRegistryManager());
        }
        void fail(RuntimeException error) { if(failure.equals("none"))failure=error.getClass().getSimpleName()+":"+error.getMessage(); }
    }

    public static Object arm(ServerWorld world, BlockPos position) {
        var server=world.getServer();requireThread(server);
        if(!Boolean.getBoolean("jev.dev.foodScatterObservation"))throw new IllegalStateException("scatter-observation-dev-disabled");
        if(!(world.getBlockEntity(position) instanceof BarrelBlockEntity barrel))throw new IllegalArgumentException("scatter-observation-requires-barrel");
        if(!ordinary(barrel))throw new IllegalStateException("scatter-observation-financial-endpoint-not-supported");
        var session=SESSIONS.computeIfAbsent(server,unused->new Session());
        if(session.stopping||session.armed!=null||session.entries.size()>=MAX_OBSERVATIONS)throw new IllegalStateException("scatter-observation-busy-or-capacity");
        session.world=world;session.barrel=barrel;session.position=position.toImmutable();session.armed=new Entry();session.entries.add(session.armed);
        return status(server);
    }

    /** The vanilla callback executes exactly once, with or without observation. No quarantine or repair. */
    public static void capture(World world, BlockPos position, Inventory inventory, Runnable vanilla) {
        if(!(world instanceof ServerWorld sw)){vanilla.run();return;}
        var session=SESSIONS.get(sw.getServer());
        if(session==null||session.armed==null||session.world!=sw||session.barrel!=inventory||!session.position.equals(position)){vanilla.run();return;}
        requireThread(sw.getServer());var entry=session.armed;session.armed=null;
        // An arm is an observation request, never a lease or authorization. Recheck at the actual event.
        session.barrel=null;session.world=null;session.position=null;
        if(!(inventory instanceof BarrelBlockEntity barrel)||!ordinary(barrel)||sw.getBlockEntity(position)!=barrel){
            entry.output.set(new Output("FAILED","","","scatter-observation-source-changed-after-arm"));vanilla.run();return;
        }
        if(ACTIVE.get()!=null){entry.output.set(new Output("FAILED","","","scatter-observation-nested"));vanilla.run();return;}
        Frame frame;
        try{frame=new Frame(session,entry,sw,inventory);}catch(RuntimeException bad){entry.output.set(new Output("FAILED","","",bad.getMessage()));vanilla.run();return;}
        ACTIVE.set(frame);
        boolean completed=false;
        try{vanilla.run();completed=true;}
        finally{
            ACTIVE.remove();
            if(!completed){entry.output.set(new Output("FAILED","","","vanilla-scatter-threw"));}
            else finish(frame,position);
            session.barrel=null;session.world=null;session.position=null;
        }
    }

    public static void slot(Runnable vanilla) {
        var frame=ACTIVE.get();
        if(frame==null){vanilla.run();return;}
        frame.slot=frame.nextSlot++;
        try{vanilla.run();}finally{frame.slot=-1;}
    }
    public static ItemStack split(ItemStack source,int requested) {
        var frame=ACTIVE.get();FoodInventoryImage before=null;
        if(frame!=null&&frame.failure.equals("none"))try{
            if(frame.slot<0||frame.splitStack!=null)throw new IllegalStateException("scatter-observation-split-order");
            before=single(source,frame.world);
        }catch(RuntimeException bad){frame.fail(bad);}
        var result=source.split(requested);
        if(frame!=null&&frame.failure.equals("none"))try{
            frame.splitBefore=before;frame.splitAfter=single(source,frame.world);frame.splitStack=single(result,frame.world);
        }catch(RuntimeException bad){frame.fail(bad);}
        return result;
    }
    public static boolean spawn(World world,Entity entity) {
        // Keep the original boolean and exception semantics. The event records only an attempted spawn.
        boolean spawned=world.spawnEntity(entity);
        var frame=ACTIVE.get();
        if(frame!=null&&frame.failure.equals("none"))try{
            if(world!=frame.world||!(entity instanceof ItemEntity item)||frame.splitStack==null
                    ||!Arrays.equals(frame.splitStack.bytes(),single(item.getStack(),frame.world).bytes()))throw new IllegalStateException("scatter-observation-child-mismatch");
            var chunk=new ChunkPos(item.getBlockPos());
            frame.splits.add(new FoodScatterObservation.Split(frame.splits.size()+1,frame.slot,frame.splitBefore,frame.splitAfter,
                    frame.splitStack,item.getUuid(),item.getX(),item.getY(),item.getZ(),
                    new FoodEndpointSaveWitness.Route(frame.world.getRegistryKey().getValue().toString(),"entities",chunk.x,chunk.z),true,spawned));
            frame.splitBefore=null;frame.splitAfter=null;frame.splitStack=null;
        }catch(RuntimeException bad){frame.fail(bad);}
        return spawned;
    }
    private static FoodInventoryImage single(ItemStack stack,ServerWorld world){return FoodInventoryImage.fromStacks(List.of(stack),world.getRegistryManager());}
    private static boolean ordinary(BarrelBlockEntity barrel){
        var state=((FoodEndpointAccess)barrel).jev$foodEndpointState();
        return !state.present()&&!state.hasBirthEvidence()&&!state.hasCancellationEvidence()&&!state.hasInventoryEvidence()
                &&((dev.zyzy.jev.city.economy.EmeraldCustodyAccess)barrel).jev$emeraldCustodyTag()==null
                &&FoodInventoryGuard.operationAllowed(barrel);
    }
    private static void finish(Frame frame,BlockPos position) {
        try{
            if(!frame.failure.equals("none")||frame.nextSlot!=27||frame.splitStack!=null)throw new IllegalStateException("scatter-observation-incomplete:"+frame.failure);
            var observation=FoodScatterObservation.create(frame.entry.id,frame.world.getRegistryKey().getValue().toString(),
                    position.getX(),position.getY(),position.getZ(),frame.world.getTime(),frame.before,
                    FoodInventoryImage.capture(frame.inventory,frame.world.getRegistryManager()),null,frame.splits);
            frame.entry.observation=observation;
            byte[] bytes=observation.encode();
            // Capture only immutable bytes/path before crossing threads. Directory/file IO stays off Tick.
            Path path=frame.world.getServer().getSavePath(WorldSavePath.ROOT).resolve("data/jev_scatter_observations").resolve(frame.entry.id+".nbt");
            frame.entry.output.set(new Output("WRITE_PENDING",path.toString(),"","none"));
            var completion=frame.entry.output;
            frame.session.writer.execute(()->{
                try{
                    Files.createDirectories(path.getParent());
                    try(var file=FileChannel.open(path,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE)){
                        var buffer=ByteBuffer.wrap(bytes);while(buffer.hasRemaining())file.write(buffer);file.force(true);
                    }
                    String sha=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
                    completion.set(new Output("FORCED_OBSERVATION",path.toString(),sha,"none"));
                }catch(Exception bad){completion.set(new Output("FAILED",path.toString(),"",bad.getClass().getSimpleName()+":"+bad.getMessage()));}
            });
        }catch(RuntimeException bad){frame.entry.output.set(new Output("FAILED","","",bad.getMessage()));}
    }
    public static Object status(MinecraftServer server) {
        requireThread(server);var session=SESSIONS.get(server);var rows=new ArrayList<Object>();
        if(session!=null)for(var entry:session.entries){var output=entry.output.get();var row=new LinkedHashMap<String,Object>();
            row.put("id",entry.id);row.put("phase",output.phase());row.put("path",output.path());row.put("sha256",output.sha256());row.put("failure",output.failure());
            row.put("manifestBase64",entry.observation==null?null:Base64.getEncoder().encodeToString(entry.observation.encode()));rows.add(row);}
        return Map.of("enabled",Boolean.getBoolean("jev.dev.foodScatterObservation"),"observations",rows,"financialAuthority",false,
                "maxObservations",MAX_OBSERVATIONS,"worldFrozen",server.getTickManager().isFrozen());
    }
    /** Explicit fixture clock control before normal world Tick; never enabled by the observation flag alone. */
    public static void started(MinecraftServer server){
        requireThread(server);
        if(Boolean.getBoolean("jev.dev.foodScatterObservation")&&Boolean.getBoolean("jev.dev.foodScatterObservation.freezeOnStart")){
            server.getTickManager().setFrozen(true);
            dev.zyzy.jev.JevMinecraft.LOGGER.info("SCATTER_OBSERVATION_FIXTURE_START_FROZEN");
        }
    }
    public static void stopping(MinecraftServer server) {
        requireThread(server);var session=SESSIONS.get(server);if(session==null)return;
        session.stopping=true;session.armed=null;session.barrel=null;session.world=null;session.position=null;session.writer.shutdown();
        try{if(!session.writer.awaitTermination(10,TimeUnit.SECONDS))throw new IllegalStateException("scatter-observation-stop-timeout");}
        catch(InterruptedException interrupted){Thread.currentThread().interrupt();throw new IllegalStateException("scatter-observation-stop-interrupted",interrupted);}
    }
    public static void release(MinecraftServer server){requireThread(server);var session=SESSIONS.remove(server);if(session!=null)session.writer.shutdownNow();ACTIVE.remove();}
    private static void requireThread(MinecraftServer server){if(!server.isOnThread())throw new IllegalStateException("scatter-observation-server-thread-required");}
}
