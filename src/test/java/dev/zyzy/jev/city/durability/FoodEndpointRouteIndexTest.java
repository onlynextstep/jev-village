package dev.zyzy.jev.city.durability;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodEndpointRouteIndexTest {
    private void run(String name) throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodEndpointRouteIndexTestChecks", name); }
    @Test void sealedFreshResidentBindsCurrentConsumedImageWithoutCreatingAnotherTransfer() throws Throwable { run("sealedFreshResidentBindsCurrentConsumedImageWithoutCreatingAnotherTransfer"); }
    @Test void previouslyBornResidentCannotFirstBindAfterAnotherOwnerOpen() throws Throwable { run("previouslyBornResidentCannotFirstBindAfterAnotherOwnerOpen"); }
    @Test void duplicateBindingAndGloballyReusedOperationAreRejected() throws Throwable { run("duplicateBindingAndGloballyReusedOperationAreRejected"); }
    @Test void wrongInitialRouteRootBirthIdentityAndReceiptCannotBind() throws Throwable { run("wrongInitialRouteRootBirthIdentityAndReceiptCannotBind"); }
    @Test void knownAppliedHeadCannotBindWhileParentTransactionRemainsActive() throws Throwable { run("knownAppliedHeadCannotBindWhileParentTransactionRemainsActive"); }
    @Test void legacyFinancialEndpointCannotAcquireInventedBirthThroughRouteBinding() throws Throwable { run("legacyFinancialEndpointCannotAcquireInventedBirthThroughRouteBinding"); }
    @Test void routeFrameMustBindExactEnvelopeAndForcedWatermark() throws Throwable { run("routeFrameMustBindExactEnvelopeAndForcedWatermark"); }
    @Test void immutableRouteHeadReplaysAcrossOwnerOpenWithoutRebindingOrChangingFinancialHead() throws Throwable { run("immutableRouteHeadReplaysAcrossOwnerOpenWithoutRebindingOrChangingFinancialHead"); }
    @Test void legacyRouteUsesDistinctProvenanceAndPreservesFinancialHistory() throws Throwable { run("legacyRouteUsesDistinctProvenanceAndPreservesFinancialHistory"); }
    @Test void legacyRouteRejectsWrongSealedSequenceAndStaleForce() throws Throwable { run("legacyRouteRejectsWrongSealedSequenceAndStaleForce"); }
    @Test void legacyRouteCannotUseFreshKindOrReuseOperation() throws Throwable { run("legacyRouteCannotUseFreshKindOrReuseOperation"); }
    @Test void legacyProvenanceCannotReplaceAnExistingBirth() throws Throwable { run("legacyProvenanceCannotReplaceAnExistingBirth"); }
    @Test void freshRouteCannotUseLegacyKind() throws Throwable { run("freshRouteCannotUseLegacyKind"); }
    @Test void legacyPreflightRejectsBadRegistryDataWithoutPublishingAuthority() throws Throwable { run("legacyPreflightRejectsBadRegistryDataWithoutPublishingAuthority"); }
}

class FoodEndpointRouteIndexTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries() { SharedConstants.createGameVersion(); Bootstrap.initialize(); lookup = BuiltinRegistries.createWrapperLookup(); }
    private final UUID journal = UUID.randomUUID(), city = UUID.randomUUID();
    private final FoodEndpointReceipt.Identity sourceId = new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL, city,
            "minecraft:overworld", UUID.randomUUID(), UUID.randomUUID(), 2, -60, 0);
    private final FoodEndpointReceipt.Identity targetId = new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT, city,
            "minecraft:overworld", UUID.randomUUID(), UUID.randomUUID(), -1, -60, 18);
    private final FoodEndpointSaveWitness.Route route = new FoodEndpointSaveWitness.Route("minecraft:overworld", "entities", -1, 1);
    private FoodTransactionJournalIndex index = FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal, List.of()), lookup);
    private final List<FoodTransactionWal.Frame> frames = new ArrayList<>();
    private FoodEndpointBirth sourceBirth, targetBirth;
    private FoodPickupRecord pickup;
    private FoodTransactionJournalIndex.Transition transition;

    private void open(boolean marked) throws Exception { append(FoodTransactionWal.Kind.OWNER_OPEN, UUID.randomUUID(), marked ? FoodTransactionJournalIndex.birthOwnerPayload() : new byte[0]); }
    private FoodTransactionWal.Frame frame(FoodTransactionWal.Kind kind, UUID operation, byte[] payload) throws Exception {
        var event = FoodTransactionWal.Event.capture(kind, operation, null, payload); long sequence = index.sequence() + 1;
        String body = sequence + "|" + kind + "|" + operation + "|none|" + event.payload() + "|" + index.headHash();
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body.getBytes(StandardCharsets.US_ASCII)));
        return new FoodTransactionWal.Frame(sequence, index.headHash(), hash, event);
    }
    private void append(FoodTransactionWal.Kind kind, UUID operation, byte[] payload) throws Exception {
        var f = frame(kind, operation, payload); index = index.acceptForced(f, lookup); frames.add(f);
    }
    private void reject(UUID operation, byte[] payload) throws Exception {
        var before = index; long sequence = before.sequence(); String hash = before.headHash();
        var f = frame(FoodTransactionWal.Kind.ROUTE_BOUND, operation, payload);
        assertThrows(IllegalArgumentException.class, () -> index.acceptForced(f, lookup));
        assertSame(before, index); assertEquals(sequence, index.sequence()); assertEquals(hash, index.headHash());
    }
    private FoodEndpointReceipt anchor(FoodEndpointReceipt.Identity id, FoodInventoryImage image) {
        return FoodEndpointReceipt.create(journal, id, 0, UUID.randomUUID(), null, FoodEndpointReceipt.Phase.ANCHOR,
                FoodEndpointReceipt.ZERO_HASH, image.digest(), index.sequence() + 1);
    }
    private void setup(boolean born, boolean seal) throws Exception {
        open(born); var source = new SimpleInventory(27); var cargo = new ItemStack(Items.CARROT, 7);
        var custom = new NbtCompound(); custom.putString("origin", "route-test"); cargo.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(custom)); source.setStack(3, cargo);
        var target = new SimpleInventory(8); target.setStack(7, new ItemStack(Items.WHEAT_SEEDS, 4));
        var sourceImage = FoodInventoryImage.capture(source, lookup); var targetImage = FoodInventoryImage.capture(target, lookup);
        if (born) {
            sourceBirth = FoodEndpointBirth.create(journal, sourceId, UUID.randomUUID(), index.sequence() + 1);
            append(FoodTransactionWal.Kind.BIRTH, sourceBirth.operationId(), new FoodEndpointBirthRecord(sourceBirth, sourceImage).encode());
        }
        var src = anchor(sourceId, sourceImage);
        append(FoodTransactionWal.Kind.ANCHOR, src.operationId(), new FoodEndpointAnchorRecord(src, sourceImage, sourceBirth).encode());
        targetBirth = FoodEndpointBirth.create(journal, targetId, UUID.randomUUID(), index.sequence() + 1);
        if (born) append(FoodTransactionWal.Kind.BIRTH, targetBirth.operationId(), new FoodEndpointBirthRecord(targetBirth, targetImage).encode());
        var dst = anchor(targetId, targetImage);
        append(FoodTransactionWal.Kind.ANCHOR, dst.operationId(), new FoodEndpointAnchorRecord(dst, targetImage, born ? targetBirth : null).encode());
        pickup = FoodPickupRecord.plan(journal, UUID.randomUUID(), UUID.randomUUID(), src, dst, source, target, 2, "jev-test", 31, lookup).orElseThrow();
        append(FoodTransactionWal.Kind.PREPARE, pickup.transactionId(), pickup.encode());
        transition = FoodTransactionJournalIndex.Transition.applied(pickup, index.sequence() + 1);
        append(FoodTransactionWal.Kind.COMMIT, pickup.transactionId(), transition.encode());
        if (seal) { append(FoodTransactionWal.Kind.APPLIED, pickup.transactionId(), transition.encode()); append(FoodTransactionWal.Kind.SEALED, pickup.transactionId(), transition.encode()); }
    }
    private FoodInventoryImage consumedImage() {
        var stacks = pickup.targetAfterImage().decodeStacks(lookup); var cargo = stacks.get(pickup.targetSlot());
        stacks.set(pickup.targetSlot(), cargo.copyWithCount(cargo.getCount() - 1)); return FoodInventoryImage.fromStacks(stacks, lookup);
    }
    private FoodEndpointRouteHead bound(UUID operation) {
        return new FoodEndpointRouteHead(targetBirth, transition.target(), consumedImage(), targetId.endpointId(), route, 1, operation, index.sequence() + 1);
    }
    void sealedFreshResidentBindsCurrentConsumedImageWithoutCreatingAnotherTransfer() throws Exception {
        setup(true, true); assertEquals(9, index.sequence()); assertEquals(0, index.activeCount());
        var originalFinancialHead = index.endpoint(targetId.endpointId()).receipt(); var before = index; var h = bound(UUID.randomUUID());
        assertNotEquals(h.image().digest(), h.receipt().imageHash());
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.HISTORICAL_SEALED, index.validateHistoricalSnapshot(h.receipt(), h.image()));
        append(FoodTransactionWal.Kind.ROUTE_BOUND, h.operationId(), h.encode());
        assertEquals(10, index.sequence()); assertNull(before.routeHead(targetId.endpointId()));
        assertEquals(h.headHash(), index.routeHead(targetId.endpointId()).headHash()); assertArrayEquals(h.image().bytes(), index.routeHead(targetId.endpointId()).image().bytes());
        assertEquals(originalFinancialHead, index.endpoint(targetId.endpointId()).receipt()); assertEquals(1, index.transactions().size()); assertEquals(0, index.activeCount());
        assertEquals(FoodTransactionJournalIndex.Stage.SEALED, index.transaction(pickup.transactionId()).stage()); assertNull(index.routeHead(sourceId.endpointId()));
    }
    void previouslyBornResidentCannotFirstBindAfterAnotherOwnerOpen() throws Exception {
        setup(true, true); open(true); assertEquals(10, index.sequence());
        var h = bound(UUID.randomUUID()); reject(h.operationId(), h.encode()); assertTrue(index.routeHeads().isEmpty());
    }
    void duplicateBindingAndGloballyReusedOperationAreRejected() throws Exception {
        setup(true, true); var reusedOwnerOperation = frames.getFirst().event().transactionId(); var reused = bound(reusedOwnerOperation);
        reject(reused.operationId(), reused.encode()); assertTrue(index.routeHeads().isEmpty());
        var h = bound(UUID.randomUUID()); append(FoodTransactionWal.Kind.ROUTE_BOUND, h.operationId(), h.encode());
        reject(h.operationId(), h.encode()); var another = bound(UUID.randomUUID()); reject(another.operationId(), another.encode());
        assertEquals(1, index.routeHeads().size()); assertEquals(h.headHash(), index.routeHead(targetId.endpointId()).headHash());
    }
    void wrongInitialRouteRootBirthIdentityAndReceiptCannotBind() throws Exception {
        setup(true, true); var h = bound(UUID.randomUUID());
        var moved = new FoodEndpointRouteHead(targetBirth, transition.target(), consumedImage(), targetId.endpointId(),
                new FoodEndpointSaveWitness.Route("minecraft:overworld", "entities", 0, 1), 1, h.operationId(), index.sequence() + 1);
        reject(moved.operationId(), moved.encode());
        var laterEpoch = new FoodEndpointRouteHead(targetBirth, transition.target(), consumedImage(), targetId.endpointId(), route, 2, h.operationId(), index.sequence() + 1);
        reject(laterEpoch.operationId(), laterEpoch.encode());
        var foreignId = new FoodEndpointReceipt.Identity(targetId.kind(), targetId.cityId(), targetId.dimension(), targetId.endpointId(), UUID.randomUUID(), targetId.x(), targetId.y(), targetId.z());
        var foreignBirth = FoodEndpointBirth.create(journal, foreignId, targetBirth.operationId(), targetBirth.requiredWalSequence());
        var foreignReceipt = FoodEndpointReceipt.create(journal, foreignId, transition.target().revision(), transition.target().operationId(), pickup.transactionId(),
                FoodEndpointReceipt.Phase.APPLIED, transition.target().parentHash(), transition.target().imageHash(), transition.target().requiredWalSequence());
        var foreign = new FoodEndpointRouteHead(foreignBirth, foreignReceipt, consumedImage(), targetId.endpointId(), route, 1, h.operationId(), index.sequence() + 1);
        reject(foreign.operationId(), foreign.encode());
        var fakeReceipt = FoodEndpointReceipt.create(journal, targetId, transition.target().revision(), transition.target().operationId(), pickup.transactionId(),
                FoodEndpointReceipt.Phase.APPLIED, FoodEndpointReceipt.ZERO_HASH, transition.target().imageHash(), transition.target().requiredWalSequence());
        var fake = new FoodEndpointRouteHead(targetBirth, fakeReceipt, consumedImage(), targetId.endpointId(), route, 1, h.operationId(), index.sequence() + 1);
        reject(fake.operationId(), fake.encode());
        var raw = h.toNbt(); raw.putUuid("root", UUID.randomUUID()); var unsigned = raw.copy(); unsigned.remove("headHash");
        raw.putString("headHash", HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(FoodInventoryImage.canonicalBytes(unsigned, FoodTransactionWal.MAX_PAYLOAD_BYTES))));
        reject(h.operationId(), FoodInventoryImage.canonicalBytes(raw, FoodTransactionWal.MAX_PAYLOAD_BYTES));
        assertTrue(index.routeHeads().isEmpty());
    }
    void knownAppliedHeadCannotBindWhileParentTransactionRemainsActive() throws Exception {
        setup(true, false); assertEquals(FoodTransactionJournalIndex.Stage.COMMITTED, index.transaction(pickup.transactionId()).stage());
        // Historical admission uses EXACT_BEFORE for any immutable known, not-yet-sealed head.
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.EXACT_BEFORE, index.validateHistoricalSnapshot(transition.target(), pickup.targetAfterImage()));
        var commitOnly = new FoodEndpointRouteHead(targetBirth, transition.target(), pickup.targetAfterImage(), targetId.endpointId(), route, 1, UUID.randomUUID(), index.sequence() + 1);
        reject(commitOnly.operationId(), commitOnly.encode());
        append(FoodTransactionWal.Kind.APPLIED, pickup.transactionId(), transition.encode());
        var appliedOnly = new FoodEndpointRouteHead(targetBirth, transition.target(), pickup.targetAfterImage(), targetId.endpointId(), route, 1, UUID.randomUUID(), index.sequence() + 1);
        reject(appliedOnly.operationId(), appliedOnly.encode()); assertEquals(1, index.activeCount()); assertTrue(index.routeHeads().isEmpty());
        append(FoodTransactionWal.Kind.SEALED, pickup.transactionId(), transition.encode()); var sealed = bound(UUID.randomUUID());
        append(FoodTransactionWal.Kind.ROUTE_BOUND, sealed.operationId(), sealed.encode()); assertEquals(sealed.headHash(), index.routeHead(targetId.endpointId()).headHash());
    }
    void legacyFinancialEndpointCannotAcquireInventedBirthThroughRouteBinding() throws Exception {
        setup(false, true); assertFalse(index.birthRequired()); assertNull(index.birth(targetId.endpointId()));
        var invented = bound(UUID.randomUUID()); reject(invented.operationId(), invented.encode()); assertTrue(index.routeHeads().isEmpty());
    }
    void routeFrameMustBindExactEnvelopeAndForcedWatermark() throws Exception {
        setup(true, true); var h = bound(UUID.randomUUID()); reject(UUID.randomUUID(), h.encode());
        var stale = new FoodEndpointRouteHead(targetBirth, transition.target(), consumedImage(), targetId.endpointId(), route, 1, h.operationId(), index.sequence());
        reject(stale.operationId(), stale.encode());
        byte[] truncated = Arrays.copyOf(h.encode(), h.encode().length - 1); reject(h.operationId(), truncated); assertTrue(index.routeHeads().isEmpty());
    }
    void immutableRouteHeadReplaysAcrossOwnerOpenWithoutRebindingOrChangingFinancialHead() throws Exception {
        setup(true, true); var h = bound(UUID.randomUUID()); var preBinding = index; append(FoodTransactionWal.Kind.ROUTE_BOUND, h.operationId(), h.encode());
        var boundIndex = index; assertThrows(UnsupportedOperationException.class, () -> index.routeHeads().clear());
        byte[] returned = index.routeHead(targetId.endpointId()).image().bytes(); Arrays.fill(returned, (byte) 0);
        assertArrayEquals(h.image().bytes(), index.routeHead(targetId.endpointId()).image().bytes()); assertTrue(preBinding.routeHeads().isEmpty());
        open(true); assertEquals(h.headHash(), index.routeHead(targetId.endpointId()).headHash());
        var replay = FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal, frames), lookup);
        assertEquals(index.sequence(), replay.sequence()); assertEquals(index.headHash(), replay.headHash());
        assertArrayEquals(h.encode(), replay.routeHead(targetId.endpointId()).encode()); assertEquals(boundIndex.routeHead(targetId.endpointId()).headHash(), replay.routeHead(targetId.endpointId()).headHash());
        assertEquals(transition.target(), replay.endpoint(targetId.endpointId()).receipt()); assertEquals(FoodTransactionJournalIndex.Stage.SEALED, replay.transaction(pickup.transactionId()).stage());
        var duplicate = bound(UUID.randomUUID()); reject(duplicate.operationId(), duplicate.encode());
    }
    private FoodEndpointRouteHead legacyBound(UUID operation,long sealed,long sequence){
        var image=consumedImage();
        var origin=new FoodLegacyResidentRouteOrigin(transition.target(),route,image,sealed,"a".repeat(64),
                "b".repeat(64),"c".repeat(64),2,1,UUID.randomUUID(),operation,sequence);
        return new FoodEndpointRouteHead(null,transition.target(),image,targetId.endpointId(),route,1,operation,sequence,origin);
    }
    private void rejectLegacy(FoodEndpointRouteHead head,UUID envelope) throws Exception{
        var original=index;var f=frame(FoodTransactionWal.Kind.LEGACY_ROUTE_BOUND,envelope,head.encode());
        assertThrows(IllegalArgumentException.class,()->index.acceptForced(f,lookup));assertSame(original,index);
    }
    void legacyRouteUsesDistinctProvenanceAndPreservesFinancialHistory() throws Exception{
        setup(false,true);long sealed=index.sequence();open(true);var receipt=index.endpoint(targetId.endpointId()).receipt();
        var head=legacyBound(UUID.randomUUID(),sealed,index.sequence()+1);
        append(FoodTransactionWal.Kind.LEGACY_ROUTE_BOUND,head.operationId(),head.encode());
        assertNull(index.birth(targetId.endpointId()));assertTrue(index.birthHistory().isEmpty());
        assertNull(index.routeHead(targetId.endpointId()).birth());assertNotNull(index.routeHead(targetId.endpointId()).legacyOrigin());
        assertEquals(receipt,index.endpoint(targetId.endpointId()).receipt());assertEquals(1,index.transactions().size());
        assertEquals(sealed,index.transaction(pickup.transactionId()).sealedSequence());
        open(true);var replayed=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal,frames),lookup);
        assertArrayEquals(head.encode(),replayed.routeHead(targetId.endpointId()).encode());
        assertEquals(receipt,replayed.endpoint(targetId.endpointId()).receipt());assertTrue(replayed.births().isEmpty());
        assertEquals(sealed,replayed.transaction(pickup.transactionId()).sealedSequence());
    }
    void legacyRouteRejectsWrongSealedSequenceAndStaleForce() throws Exception{
        setup(false,true);long sealed=index.sequence();open(true);open(true);
        var wrong=legacyBound(UUID.randomUUID(),sealed+1,index.sequence()+1);rejectLegacy(wrong,wrong.operationId());
        var stale=legacyBound(UUID.randomUUID(),sealed,index.sequence());rejectLegacy(stale,stale.operationId());
        var right=legacyBound(UUID.randomUUID(),sealed,index.sequence()+1);rejectLegacy(right,UUID.randomUUID());
        assertTrue(index.routeHeads().isEmpty());
    }
    void legacyRouteCannotUseFreshKindOrReuseOperation() throws Exception{
        setup(false,true);long sealed=index.sequence();open(true);
        var head=legacyBound(UUID.randomUUID(),sealed,index.sequence()+1);reject(head.operationId(),head.encode());
        var reused=legacyBound(frames.getFirst().event().transactionId(),sealed,index.sequence()+1);rejectLegacy(reused,reused.operationId());
        append(FoodTransactionWal.Kind.LEGACY_ROUTE_BOUND,head.operationId(),head.encode());
        var duplicate=legacyBound(UUID.randomUUID(),sealed,index.sequence()+1);rejectLegacy(duplicate,duplicate.operationId());
        assertEquals(1,index.routeHeads().size());
    }
    void legacyProvenanceCannotReplaceAnExistingBirth() throws Exception{
        setup(true,true);long sealed=index.sequence();open(true);
        var head=legacyBound(UUID.randomUUID(),sealed,index.sequence()+1);rejectLegacy(head,head.operationId());
        assertNotNull(index.birth(targetId.endpointId()));assertTrue(index.routeHeads().isEmpty());
    }
    void freshRouteCannotUseLegacyKind() throws Exception{
        setup(true,true);var head=bound(UUID.randomUUID());rejectLegacy(head,head.operationId());
        assertTrue(index.routeHeads().isEmpty());
    }
    void legacyPreflightRejectsBadRegistryDataWithoutPublishingAuthority() throws Exception{
        setup(false,true);long sealed=index.sequence();open(true);var previous=index;
        var valid=legacyBound(UUID.randomUUID(),sealed,index.sequence()+1);
        index.validateAppend(FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.LEGACY_ROUTE_BOUND,valid.operationId(),null,valid.encode()),lookup);
        assertSame(previous,index);assertTrue(index.routeHeads().isEmpty());assertNull(index.birth(targetId.endpointId()));
        var n=FoodInventoryImage.readCanonical(consumedImage().bytes(),FoodInventoryImage.MAX_BYTES);
        var slots=n.getList("slots",10);
        for(var item:slots)if(item instanceof NbtCompound slot&&slot.contains("stack",10)){
            slot.getCompound("stack").putString("id","jev:unknown_registry_item");break;
        }
        var badImage=FoodInventoryImage.fromBytes(FoodInventoryImage.canonicalBytes(n,FoodInventoryImage.MAX_BYTES));
        var operation=UUID.randomUUID();var origin=new FoodLegacyResidentRouteOrigin(transition.target(),route,badImage,sealed,
                "a".repeat(64),"b".repeat(64),"c".repeat(64),2,1,UUID.randomUUID(),operation,index.sequence()+1);
        var bad=new FoodEndpointRouteHead(null,transition.target(),badImage,targetId.endpointId(),route,1,operation,index.sequence()+1,origin);
        var event=FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.LEGACY_ROUTE_BOUND,operation,null,bad.encode());
        assertThrows(RuntimeException.class,()->index.validateAppend(event,lookup));
        assertSame(previous,index);assertTrue(index.routeHeads().isEmpty());
    }
}
