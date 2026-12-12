package dev.zyzy.jev.city.durability;

import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.*;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.util.math.ChunkPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodActiveResidentDeathNativeProvenanceTest {
    private void run(String method) throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodActiveResidentDeathNativeProvenanceTestChecks", method); }
    @Test void actualPersistedReadAndUnchangedNativeCutBothGateOriginPublication() throws Throwable { run("actualPersistedReadAndUnchangedNativeCutBothGateOriginPublication"); }
    @Test void missingDuplicatePassengerAndWrongOriginalRouteNeverCreateOrigin() throws Throwable { run("missingDuplicatePassengerAndWrongOriginalRouteNeverCreateOrigin"); }
    @Test void actualPersistedCommittedAfterCanEstablishUnboundDeathWithoutPretendingPositiveSave() throws Throwable { run("actualPersistedCommittedAfterCanEstablishUnboundDeathWithoutPretendingPositiveSave"); }
    @Test void manifestChangedDuringReadOrFailedNativeCutCannotPublishAnyAuthority() throws Throwable { run("manifestChangedDuringReadOrFailedNativeCutCannotPublishAnyAuthority"); }
}

/** Real canonical NBT and directory headers, fake persisted reader; not game save proof. */
class FoodActiveResidentDeathNativeProvenanceTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();}
    private Path directory(int count)throws Exception{
        var dir=Files.createTempDirectory("jev-active-death-native-unit-");var header=ByteBuffer.allocate((2+count)*4096);
        for(int i=0;i<count;i++)header.putInt(i*4,((2+i)<<8)|1);Files.write(dir.resolve("r.0.0.mca"),header.array());return dir;
    }
    private NbtCompound chunk(int x,NbtCompound... nodes){var n=new NbtCompound();n.putIntArray("Position",new int[]{x,0});var list=new NbtList();for(var node:nodes)list.add(node.copy());n.put("Entities",list);return n;}
    private final class Reader implements FoodLegacyNativeReadAccess {
        final UUID session=UUID.randomUUID();final List<byte[]> raw=new ArrayList<>();int reads,verifies;
        final CompletableFuture<Void> entered=new CompletableFuture<>(),cutEntered=new CompletableFuture<>();
        CompletableFuture<Batch> readGate;CompletableFuture<Void> cutGate;
        public String jev$legacyDimension(){return "minecraft:overworld";}public String jev$legacyStorageType(){return "entities";}
        public CompletableFuture<Batch> jev$legacyReadPersisted(List<ChunkPos> positions){reads++;var result=readGate==null?CompletableFuture.completedFuture(batch(positions)):readGate;entered.complete(null);return result;}
        Batch batch(List<ChunkPos> positions){var chunks=new ArrayList<ChunkRead>();for(int i=0;i<positions.size();i++){var p=positions.get(i);chunks.add(new ChunkRead(p.x,p.z,raw.get(i)));}return new Batch(session,4,chunks);}
        public CompletableFuture<Void> jev$legacyVerifyCut(UUID readSession,long generation){assertEquals(session,readSession);assertEquals(4,generation);verifies++;cutEntered.complete(null);return cutGate==null?CompletableFuture.completedFuture(null):cutGate;}
    }
    private Reader reader(NbtCompound... chunks){var r=new Reader();for(var n:chunks)r.raw.add(FoodLegacyNativeReadAccess.encodePersisted(n));return r;}
    private CompletableFuture<FoodResidentDeathRouteProvenance> scan(Path directory,Reader reader,FoodActiveResidentDeathTestFixture f){return FoodResidentDeathNativeProvenance.scan(directory,reader,f.targetBirth,f.parent,f.committed).toCompletableFuture();}
    void actualPersistedReadAndUnchangedNativeCutBothGateOriginPublication()throws Exception{
        var f=new FoodActiveResidentDeathTestFixture(lookup,1);var r=reader(chunk(0,f.resident(f.targetBefore,f.targetBeforeImage,20)));r.readGate=new CompletableFuture<>();r.cutGate=new CompletableFuture<>();var dir=directory(1);var result=scan(dir,r,f);
        r.entered.get(3,TimeUnit.SECONDS);assertFalse(result.isDone());r.readGate.complete(r.batch(List.of(new ChunkPos(0,0))));r.cutEntered.get(3,TimeUnit.SECONDS);assertFalse(result.isDone());r.cutGate.complete(null);
        var origin=result.get(3,TimeUnit.SECONDS);assertNull(origin.baseline());assertNotNull(origin.nativeOrigin());assertEquals(r.session,origin.nativeOrigin().readSession());assertEquals(4,origin.nativeOrigin().writeGeneration());
        assertArrayEquals(r.raw.getFirst(),origin.nativeChunk());assertEquals(1,origin.nativeOrigin().scannedChunks());assertEquals(1,origin.nativeOrigin().matchingResidents());assertEquals(1,r.reads);assertEquals(1,r.verifies);assertEquals(6,f.index.sequence());assertNull(f.index.routeHead(f.targetId.endpointId()));
        var manifest=FoodLegacyResidentRouteManifest.discover(dir);assertEquals(manifest.digest(),origin.nativeOrigin().directoryManifestDigest());
        String expected="death-native-route-v1\n"+manifest.digest()+"\n"+r.session+"\n4\n0,0:"+FoodResidentMigrationPlan.digest(r.raw.getFirst())+"\n";
        assertEquals(FoodResidentMigrationPlan.digest(expected.getBytes(java.nio.charset.StandardCharsets.UTF_8)),origin.nativeOrigin().scanDigest());
    }
    void missingDuplicatePassengerAndWrongOriginalRouteNeverCreateOrigin()throws Exception{
        var f=new FoodActiveResidentDeathTestFixture(lookup,1);var root=f.resident(f.targetBefore,f.targetBeforeImage,20);
        assertThrows(ExecutionException.class,()->scan(directory(1),reader(chunk(0)),f).get(3,TimeUnit.SECONDS));
        assertThrows(ExecutionException.class,()->scan(directory(2),reader(chunk(0,root),chunk(1,root)),f).get(3,TimeUnit.SECONDS));
        var foreignRoute=root.copy();foreignRoute.getList("Pos",6).set(0,NbtDouble.of(16.5));assertThrows(ExecutionException.class,()->scan(directory(2),reader(chunk(0),chunk(1,foreignRoute)),f).get(3,TimeUnit.SECONDS));
        var boat=new NbtCompound();boat.putString("id","minecraft:boat");boat.putUuid("UUID",UUID.randomUUID());var passengers=new NbtList();passengers.add(root.copy());boat.put("Passengers",passengers);assertThrows(ExecutionException.class,()->scan(directory(1),reader(chunk(0,boat)),f).get(3,TimeUnit.SECONDS));
        assertNull(f.index.routeHead(f.targetId.endpointId()));assertNull(f.index.death(f.targetId.endpointId()));assertEquals(6,f.index.sequence());
    }
    void actualPersistedCommittedAfterCanEstablishUnboundDeathWithoutPretendingPositiveSave()throws Exception{
        var f=new FoodActiveResidentDeathTestFixture(lookup,1);f.commit();var r=reader(chunk(0,f.resident(f.committed.target(),f.parent.targetAfterImage(),0)));var origin=scan(directory(1),r,f).get(3,TimeUnit.SECONDS);
        assertNull(origin.baseline());assertEquals(f.committed.target(),origin.receipt());assertEquals(2,origin.toNbt().getInt("schema"));
        var decoded=FoodResidentDeathRouteProvenance.fromNbt(origin.toNbt(),lookup);assertArrayEquals(origin.nativeChunk(),decoded.nativeChunk());assertEquals(origin.nativeOrigin(),decoded.nativeOrigin());
        var mixed=origin.toNbt();mixed.put("baseline",f.provenance().baseline().toNbt());assertThrows(IllegalArgumentException.class,()->FoodResidentDeathRouteProvenance.fromNbt(mixed,lookup));
        UUID op=UUID.randomUUID();var context=FoodActiveResidentDeathContext.create(f.parent,FoodTransactionJournalIndex.Stage.COMMITTED,f.committed,f.sourceBirth,f.sourceRoute,f.committed.source(),f.parent.sourceAfterImage(),f.committed.target(),f.parent.targetAfterImage(),op,f.nextSequence(),origin);
        var destroyed=FoodEndpointReceipt.create(f.journal,f.targetId,f.committed.target().revision()+1,op,f.parent.transactionId(),FoodEndpointReceipt.Phase.DESTROYED,f.committed.target().headHash(),f.parent.targetAfterImage().digest(),f.nextSequence());
        var plan=new FoodResidentDeathPlan(null,f.committed.target(),destroyed,f.parent.targetAfterImage(),op,80,f.nextSequence(),FoodResidentDeathPlan.canonicalResidentNbt(f.resident(f.committed.target(),f.parent.targetAfterImage(),0)),context);
        f.append(FoodTransactionWal.Kind.RESIDENT_DEATH_PREPARED,op,f.parent.transactionId(),plan.encode());
        assertEquals(FoodActiveResidentDeathContext.Outcome.DESTROY_DELIVERED,f.index.death(f.targetId.endpointId()).plan().activeParent().outcome());assertNull(f.index.routeHead(f.targetId.endpointId()));
    }
    void manifestChangedDuringReadOrFailedNativeCutCannotPublishAnyAuthority()throws Exception{
        var f=new FoodActiveResidentDeathTestFixture(lookup,1);var r=reader(chunk(0,f.resident(f.targetBefore,f.targetBeforeImage,20)));r.readGate=new CompletableFuture<>();var dir=directory(1);var result=scan(dir,r,f);
        r.entered.get(3,TimeUnit.SECONDS);Files.write(dir.resolve("r.0.0.mca"),new byte[3]);r.readGate.complete(r.batch(List.of(new ChunkPos(0,0))));assertThrows(ExecutionException.class,()->result.get(3,TimeUnit.SECONDS));assertEquals(0,r.verifies);
        var failed=reader(chunk(0,f.resident(f.targetBefore,f.targetBeforeImage,20)));failed.cutGate=CompletableFuture.failedFuture(new IllegalStateException("actual-native-generation-changed"));assertThrows(ExecutionException.class,()->scan(directory(1),failed,f).get(3,TimeUnit.SECONDS));assertEquals(1,failed.verifies);assertEquals(6,f.index.sequence());
    }
}
