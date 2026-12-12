package dev.zyzy.jev.city.durability;

import java.nio.ByteBuffer;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.zip.DeflaterOutputStream;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.*;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.storage.RegionFile;
import net.minecraft.world.storage.StorageKey;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodLegacyResidentRouteBootstrapTest {
    private void run(String name)throws Throwable{MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodLegacyResidentRouteBootstrapTestChecks",name);}
    @Test void uniqueOriginalKeepsCurrentFullImageAndExactSealedWatermark()throws Throwable{run("uniqueOriginalKeepsCurrentFullImageAndExactSealedWatermark");}
    @Test void noLegacyDoesNotTouchDirectoryOrNativeReader()throws Throwable{run("noLegacyDoesNotTouchDirectoryOrNativeReader");}
    @Test void duplicateUuidAndForgedRootReceiptAreBothRejected()throws Throwable{run("duplicateUuidAndForgedRootReceiptAreBothRejected");}
    @Test void missingWrongRouteBirthPassengerAndBadFoodLedgerReject()throws Throwable{run("missingWrongRouteBirthPassengerAndBadFoodLedgerReject");}
    @Test void damagedPartialOverlappingHeadersRejectBeforeNativeRead()throws Throwable{run("damagedPartialOverlappingHeadersRejectBeforeNativeRead");}
    @Test void failedCutRetriesEntireScanOnlyThreeTimes()throws Throwable{run("failedCutRetriesEntireScanOnlyThreeTimes");}
    @Test void asynchronousReadAndFinalCutBothGatePublication()throws Throwable{run("asynchronousReadAndFinalCutBothGatePublication");}
    @Test void manifestChangeAfterReadCannotPublishOrigin()throws Throwable{run("manifestChangeAfterReadCannotPublishOrigin");}
    @Test void nativeComplete13510BytePartialTailCanEstablishOriginalFact()throws Throwable{run("nativeComplete13510BytePartialTailCanEstablishOriginalFact");}
    @Test void partialTailNeverAdmitsMissingHeaderOversizedAllocationOrTruncatedNativeStream()throws Throwable{run("partialTailNeverAdmitsMissingHeaderOversizedAllocationOrTruncatedNativeStream");}
}

/** Real NBT/WAL codecs with a deliberately fake native reader: these are not actual game/disk proofs. */
class FoodLegacyResidentRouteBootstrapTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();}
    private final UUID journal=UUID.randomUUID(),city=UUID.randomUUID();
    private final FoodEndpointReceipt.Identity sourceId=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,city,"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),2,64,2);
    private final FoodEndpointReceipt.Identity residentId=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,city,"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),3,64,3);
    private FoodTransactionJournalIndex index=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal,List.of()),lookup);
    private FoodEndpointReceipt receipt;private FoodInventoryImage image;
    private void append(FoodTransactionWal.Kind kind,UUID operation,byte[] payload){var event=FoodTransactionWal.Event.capture(kind,operation,null,payload);long seq=index.sequence()+1;
        String body=seq+"|"+kind+"|"+operation+"|none|"+event.payload()+"|"+index.headHash();
        index=index.acceptForced(new FoodTransactionWal.Frame(seq,index.headHash(),FoodResidentMigrationPlan.digest(body.getBytes(StandardCharsets.US_ASCII)),event),lookup);}
    private void setup(){
        append(FoodTransactionWal.Kind.OWNER_OPEN,UUID.randomUUID(),new byte[0]);
        var source=new SimpleInventory(27);source.setStack(5,new ItemStack(Items.CARROT,5));var target=new SimpleInventory(8);
        var sourceImage=FoodInventoryImage.capture(source,lookup);var targetImage=FoodInventoryImage.capture(target,lookup);
        var a=FoodEndpointReceipt.create(journal,sourceId,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,sourceImage.digest(),2);
        append(FoodTransactionWal.Kind.ANCHOR,a.operationId(),new FoodEndpointAnchorRecord(a,sourceImage).encode());
        var b=FoodEndpointReceipt.create(journal,residentId,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,targetImage.digest(),3);
        append(FoodTransactionWal.Kind.ANCHOR,b.operationId(),new FoodEndpointAnchorRecord(b,targetImage).encode());
        var pickup=FoodPickupRecord.plan(journal,UUID.randomUUID(),UUID.randomUUID(),a,b,source,target,1,"jev-test",71,lookup).orElseThrow();
        append(FoodTransactionWal.Kind.PREPARE,pickup.transactionId(),pickup.encode());var transition=FoodTransactionJournalIndex.Transition.applied(pickup,5);
        append(FoodTransactionWal.Kind.COMMIT,pickup.transactionId(),transition.encode());append(FoodTransactionWal.Kind.APPLIED,pickup.transactionId(),transition.encode());append(FoodTransactionWal.Kind.SEALED,pickup.transactionId(),transition.encode());
        receipt=transition.target();image=pickup.targetAfterImage();append(FoodTransactionWal.Kind.OWNER_OPEN,UUID.randomUUID(),FoodTransactionJournalIndex.birthOwnerPayload());
    }
    private NbtCompound resident(){var n=new NbtCompound();n.putString("id","minecraft:villager");n.putUuid("UUID",residentId.endpointId());
        var pos=new NbtList();pos.add(NbtDouble.of(3));pos.add(NbtDouble.of(64));pos.add(NbtDouble.of(3));n.put("Pos",pos);
        n.put(FoodEndpointReceipt.TAG,receipt.toNbt());n.putByteArray(FoodEndpointState.INVENTORY_TAG,image.bytes());var items=new NbtList();
        for(var value:FoodInventoryImage.readCanonical(image.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10))if(((NbtCompound)value).contains("stack"))items.add(((NbtCompound)value).getCompound("stack").copy());
        n.put("Inventory",items);return n;}
    private NbtCompound chunk(int x,NbtCompound... nodes){var n=new NbtCompound();n.putIntArray("Position",new int[]{x,0});var list=new NbtList();for(var node:nodes)list.add(node);n.put("Entities",list);return n;}
    private Path directory(int count)throws Exception{var dir=Files.createTempDirectory("jev-legacy-bootstrap-unit-");var bytes=ByteBuffer.allocate((2+count)*4096);
        for(int i=0;i<count;i++)bytes.putInt(i*4,((2+i)<<8)|1);Files.write(dir.resolve("r.0.0.mca"),bytes.array());return dir;}
    private final class Reader implements FoodLegacyNativeReadAccess {
        final UUID session=UUID.randomUUID();List<byte[]> payloads=new ArrayList<>();int reads,verifies;boolean failCut;
        CompletableFuture<Batch> readGate;CompletableFuture<Void> cutGate;final CompletableFuture<Void> entered=new CompletableFuture<>(),cutEntered=new CompletableFuture<>();
        public String jev$legacyDimension(){return "minecraft:overworld";}public String jev$legacyStorageType(){return "entities";}
        public CompletableFuture<Batch> jev$legacyReadPersisted(List<ChunkPos> positions){reads++;entered.complete(null);return readGate!=null?readGate:CompletableFuture.completedFuture(batch(positions));}
        Batch batch(List<ChunkPos> positions){var list=new ArrayList<ChunkRead>();for(int i=0;i<positions.size();i++){var p=positions.get(i);list.add(new ChunkRead(p.x,p.z,payloads.get(i)));}return new Batch(session,0,list);}
        public CompletableFuture<Void> jev$legacyVerifyCut(UUID session,long generation){verifies++;cutEntered.complete(null);return failCut?CompletableFuture.failedFuture(new IllegalStateException("legacy-native-read-cut-changed")):cutGate!=null?cutGate:CompletableFuture.completedFuture(null);}
    }
    private Reader reader(NbtCompound... chunks){var r=new Reader();for(var chunk:chunks)r.payloads.add(FoodLegacyNativeReadAccess.encodePersisted(chunk));return r;}
    private List<FoodLegacyResidentRouteBootstrap.Fact> scan(Path dir,Reader reader)throws Exception{return FoodLegacyResidentRouteBootstrap.scan(dir,index,reader).toCompletableFuture().get(5,TimeUnit.SECONDS);}
    private void reject(Path dir,Reader reader){assertThrows(Exception.class,()->scan(dir,reader));assertEquals(8,index.sequence());assertNull(index.routeHead(residentId.endpointId()));}
    void uniqueOriginalKeepsCurrentFullImageAndExactSealedWatermark()throws Exception{setup();image=FoodInventoryImage.capture(new SimpleInventory(8),lookup);var original=resident();var untouched=original.copy();var r=reader(chunk(0,original));
        var directory=directory(1);var fact=scan(directory,r).getFirst();assertEquals(receipt,fact.receipt());assertEquals(7,fact.sealedWalSequence());assertArrayEquals(image.bytes(),fact.image().bytes());assertNotEquals(receipt.imageHash(),fact.image().digest());
        assertEquals(1,fact.scannedChunks());assertEquals(1,fact.matchingResidents());assertEquals(0,fact.route().chunkX());assertEquals(r.session,fact.readSession());assertEquals(untouched,original);assertEquals(1,r.verifies);assertEquals(8,index.sequence());
        var manifest=FoodLegacyResidentRouteManifest.discover(directory);assertEquals(manifest.digest(),fact.directoryManifestDigest());assertEquals(0,fact.readWriteGeneration());
        var independentlyFramed=new StringBuilder("legacy-native-scan-v1\n").append(fact.directoryManifestDigest()).append('\n').append(fact.readSession()).append('\n').append(fact.readWriteGeneration()).append('\n');
        for(int i=0;i<manifest.chunks().size();i++){var p=manifest.chunks().get(i);independentlyFramed.append(p.x).append(',').append(p.z).append(':').append(FoodEndpointSaveWitness.snapshotDigest(r.payloads.get(i))).append('\n');}
        assertEquals(FoodEndpointSaveWitness.snapshotDigest(independentlyFramed.toString().getBytes(StandardCharsets.UTF_8)),fact.scanManifestDigest());}
    void noLegacyDoesNotTouchDirectoryOrNativeReader()throws Exception{var r=new Reader();assertTrue(scan(Path.of("not-an-existing-legacy-directory"),r).isEmpty());assertEquals(0,r.reads);}
    void duplicateUuidAndForgedRootReceiptAreBothRejected()throws Exception{setup();var original=resident();reject(directory(2),reader(chunk(0,original),chunk(1,original.copy())));
        var wrong=original.copy();wrong.putUuid("UUID",UUID.randomUUID());reject(directory(2),reader(chunk(0,original),chunk(1,wrong)));}
    void missingWrongRouteBirthPassengerAndBadFoodLedgerReject()throws Exception{setup();reject(directory(1),reader(chunk(0)));var wrong=resident();var pos=wrong.getList("Pos",6);pos.set(0,NbtDouble.of(20));reject(directory(1),reader(chunk(0,wrong)));
        var born=resident();born.put(FoodEndpointBirth.TAG,FoodEndpointBirth.create(journal,residentId,UUID.randomUUID(),2).toNbt());reject(directory(1),reader(chunk(0,born)));
        var vehicle=new NbtCompound();vehicle.putString("id","minecraft:boat");vehicle.putUuid("UUID",UUID.randomUUID());var passengers=new NbtList();passengers.add(resident());vehicle.put("Passengers",passengers);reject(directory(1),reader(chunk(0,vehicle)));
        var food=resident();food.putString("jev_city_food_v1","bad-original-ledger");reject(directory(1),reader(chunk(0,food)));}
    void damagedPartialOverlappingHeadersRejectBeforeNativeRead()throws Exception{setup();var dir=directory(1);Files.write(dir.resolve("r.0.0.mca"),new byte[3]);var r=reader(chunk(0,resident()));reject(dir,r);assertEquals(0,r.reads);
        dir=directory(2);var bytes=Files.readAllBytes(dir.resolve("r.0.0.mca"));ByteBuffer.wrap(bytes).putInt(4,0x201);Files.write(dir.resolve("r.0.0.mca"),bytes);r=reader(chunk(0,resident()),chunk(1));reject(dir,r);assertEquals(0,r.reads);}
    void failedCutRetriesEntireScanOnlyThreeTimes()throws Exception{setup();var r=reader(chunk(0,resident()));r.failCut=true;reject(directory(1),r);assertEquals(3,r.reads);assertEquals(3,r.verifies);}
    void asynchronousReadAndFinalCutBothGatePublication()throws Exception{setup();var r=reader(chunk(0,resident()));r.readGate=new CompletableFuture<>();r.cutGate=new CompletableFuture<>();var result=FoodLegacyResidentRouteBootstrap.scan(directory(1),index,r).toCompletableFuture();
        r.entered.get(5,TimeUnit.SECONDS);assertFalse(result.isDone());r.readGate.complete(r.batch(List.of(new ChunkPos(0,0))));r.cutEntered.get(5,TimeUnit.SECONDS);assertFalse(result.isDone());r.cutGate.complete(null);assertEquals(1,result.get(5,TimeUnit.SECONDS).size());}
    void manifestChangeAfterReadCannotPublishOrigin()throws Exception{setup();var dir=directory(1);var r=reader(chunk(0,resident()));r.readGate=new CompletableFuture<>();var result=FoodLegacyResidentRouteBootstrap.scan(dir,index,r).toCompletableFuture();
        r.entered.get(5,TimeUnit.SECONDS);Files.write(dir.resolve("r.0.0.mca"),new byte[3]);r.readGate.complete(r.batch(List.of(new ChunkPos(0,0))));assertThrows(Exception.class,()->result.get(5,TimeUnit.SECONDS));assertEquals(0,r.verifies);}
    private Path nativePartialTail()throws Exception{
        var raw=FoodLegacyNativeReadAccess.encodePersisted(chunk(0,resident()));var compressed=new ByteArrayOutputStream();
        try(var stream=new DeflaterOutputStream(compressed)){stream.write(raw);}var packed=compressed.toByteArray();assertTrue(packed.length+5<=13510-12288);
        var dir=Files.createTempDirectory("jev-legacy-native-partial-unit-");var file=ByteBuffer.allocate(13510);
        file.putInt(0,0x301);file.position(12288);file.putInt(packed.length+1).put((byte)2).put(packed);
        Files.write(dir.resolve("r.0.0.mca"),file.array());return dir;
    }
    void nativeComplete13510BytePartialTailCanEstablishOriginalFact()throws Exception{
        setup();var dir=nativePartialTail();var file=dir.resolve("r.0.0.mca");var bytesBefore=Files.readAllBytes(file);
        assertEquals(13510,bytesBefore.length);assertEquals(List.of(new ChunkPos(0,0)),FoodLegacyResidentRouteManifest.discover(dir).chunks());
        try(var nativeRegion=new RegionFile(new StorageKey("unit",World.OVERWORLD,"entities"),file,dir,false)){
            final NbtCompound nativeChunk;try(var stream=nativeRegion.getChunkInputStream(new ChunkPos(0,0))){assertNotNull(stream);nativeChunk=NbtIo.readCompound(stream);}
            assertEquals(chunk(0,resident()),nativeChunk);var fact=scan(dir,reader(nativeChunk)).getFirst();
            assertEquals(receipt,fact.receipt());assertArrayEquals(image.bytes(),fact.image().bytes());assertEquals(7,fact.sealedWalSequence());
            assertArrayEquals(bytesBefore,Files.readAllBytes(file)); // Origin reading does not fill the last sector.
        }
        assertEquals(16384,Files.size(file)); // Vanilla close, rather than discovery, pads the temporary file.
    }
    void partialTailNeverAdmitsMissingHeaderOversizedAllocationOrTruncatedNativeStream()throws Exception{
        setup();var dir=nativePartialTail();var file=dir.resolve("r.0.0.mca");var original=Files.readAllBytes(file);
        var oversize=original.clone();ByteBuffer.wrap(oversize).putInt(0,0x302);Files.write(file,oversize);
        assertThrows(java.io.IOException.class,()->FoodLegacyResidentRouteManifest.discover(dir));
        Files.write(file,java.util.Arrays.copyOf(original,12292)); // Only four bytes remain at the allocated offset.
        assertThrows(java.io.IOException.class,()->FoodLegacyResidentRouteManifest.discover(dir));
        var truncated=original.clone();ByteBuffer.wrap(truncated).putInt(12288,4096);Files.write(file,truncated);
        assertEquals(1,FoodLegacyResidentRouteManifest.discover(dir).chunks().size());
        try(var nativeRegion=new RegionFile(new StorageKey("unit",World.OVERWORLD,"entities"),file,dir,false)){
            assertNull(nativeRegion.getChunkInputStream(new ChunkPos(0,0)));var reader=new Reader();reader.payloads.add(new byte[0]);
            reject(dir,reader);assertEquals(1,reader.reads);assertEquals(0,reader.verifies);
        }
    }
}
