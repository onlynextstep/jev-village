package dev.zyzy.jev.city.durability;

import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryWrapper;
import static org.junit.jupiter.api.Assertions.*;

/** Real fixed-version items, complete native projections and immutable WAL replay.
 * This harness does not apply Mixins or claim a real Minecraft death/save. */
final class FoodActiveResidentDeathTestFixture {
    final RegistryWrapper.WrapperLookup lookup;
    final UUID journal = UUID.randomUUID(), city = UUID.randomUUID();
    final FoodEndpointReceipt.Identity sourceId = new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,
            city, "minecraft:overworld", UUID.randomUUID(), UUID.randomUUID(), 2, -60, 0);
    final FoodEndpointReceipt.Identity targetId = new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,
            city, "minecraft:overworld", UUID.randomUUID(), UUID.randomUUID(), 0, -60, 1);
    final FoodEndpointSaveWitness.Route sourceRoute = new FoodEndpointSaveWitness.Route("minecraft:overworld", "chunk", 0, 0);
    final FoodEndpointSaveWitness.Route targetRoute = new FoodEndpointSaveWitness.Route("minecraft:overworld", "entities", 0, 0);
    final List<FoodTransactionWal.Frame> frames = new ArrayList<>();
    final SimpleInventory source = new SimpleInventory(27), target = new SimpleInventory(8);
    FoodTransactionJournalIndex index;
    FoodEndpointBirth sourceBirth, targetBirth;
    FoodEndpointReceipt sourceBefore, targetBefore;
    FoodInventoryImage sourceBeforeImage, targetBeforeImage;
    FoodPickupRecord parent;
    FoodTransactionJournalIndex.Transition committed;
    FoodResidentDeathPlan death;

    FoodActiveResidentDeathTestFixture(RegistryWrapper.WrapperLookup lookup, int ownCarrots) {
        this.lookup = lookup;
        index = FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal, List.of()), lookup);
        append(FoodTransactionWal.Kind.OWNER_OPEN, UUID.randomUUID(), null, FoodTransactionJournalIndex.birthOwnerPayload());
        var cargo = new ItemStack(Items.CARROT, 7);
        var component = new NbtCompound(); component.putString("origin", "active-death-parent");
        cargo.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(component)); source.setStack(3, cargo);
        target.setStack(7, new ItemStack(Items.WHEAT_SEEDS, 4));
        if (ownCarrots > 0) target.setStack(2, cargo.copyWithCount(ownCarrots));
        sourceBeforeImage = FoodInventoryImage.capture(source, lookup); targetBeforeImage = FoodInventoryImage.capture(target, lookup);
        sourceBirth = FoodEndpointBirth.create(journal, sourceId, UUID.randomUUID(), nextSequence());
        append(FoodTransactionWal.Kind.BIRTH, sourceBirth.operationId(), null, new FoodEndpointBirthRecord(sourceBirth, sourceBeforeImage).encode());
        sourceBefore = anchor(sourceId, sourceBeforeImage);
        append(FoodTransactionWal.Kind.ANCHOR, sourceBefore.operationId(), null, new FoodEndpointAnchorRecord(sourceBefore, sourceBeforeImage, sourceBirth).encode());
        targetBirth = FoodEndpointBirth.create(journal, targetId, UUID.randomUUID(), nextSequence());
        append(FoodTransactionWal.Kind.BIRTH, targetBirth.operationId(), null, new FoodEndpointBirthRecord(targetBirth, targetBeforeImage).encode());
        targetBefore = anchor(targetId, targetBeforeImage);
        append(FoodTransactionWal.Kind.ANCHOR, targetBefore.operationId(), null, new FoodEndpointAnchorRecord(targetBefore, targetBeforeImage, targetBirth).encode());
        parent = FoodPickupRecord.plan(journal, UUID.randomUUID(), UUID.randomUUID(), sourceBefore, targetBefore,
                source, target, 2, "jev-test", 31, lookup).orElseThrow();
        append(FoodTransactionWal.Kind.PREPARE, parent.transactionId(), null, parent.encode());
        assertNull(index.routeHead(targetId.endpointId()));
    }
    long nextSequence() { return index.sequence() + 1; }
    FoodEndpointReceipt anchor(FoodEndpointReceipt.Identity identity, FoodInventoryImage image) {
        return FoodEndpointReceipt.create(journal, identity, 0, UUID.randomUUID(), null, FoodEndpointReceipt.Phase.ANCHOR,
                FoodEndpointReceipt.ZERO_HASH, image.digest(), nextSequence());
    }
    FoodTransactionWal.Frame frame(FoodTransactionWal.Kind kind, UUID operation, UUID parentId, byte[] payload) {
        var event = FoodTransactionWal.Event.capture(kind, operation, parentId, payload);
        String body = nextSequence() + "|" + kind + "|" + operation + "|" + (parentId == null ? "none" : parentId)
                + "|" + event.payload() + "|" + index.headHash();
        return new FoodTransactionWal.Frame(nextSequence(), index.headHash(),
                FoodResidentMigrationPlan.digest(body.getBytes(StandardCharsets.US_ASCII)), event);
    }
    void append(FoodTransactionWal.Kind kind, UUID operation, UUID parentId, byte[] payload) {
        var frame = frame(kind, operation, parentId, payload);
        index = index.acceptForced(frame, lookup); frames.add(frame);
    }
    void reject(FoodTransactionWal.Kind kind, UUID operation, UUID parentId, byte[] payload) {
        var before = index; long sequence = index.sequence(); String hash = index.headHash();
        var frame = frame(kind, operation, parentId, payload);
        assertThrows(IllegalArgumentException.class, () -> index.acceptForced(frame, lookup));
        assertSame(before, index); assertEquals(sequence, index.sequence()); assertEquals(hash, index.headHash());
    }
    void commit() {
        committed = FoodTransactionJournalIndex.Transition.applied(parent, nextSequence());
        append(FoodTransactionWal.Kind.COMMIT, parent.transactionId(), null, committed.encode());
    }
    void applied() { if (committed == null) commit(); append(FoodTransactionWal.Kind.APPLIED, parent.transactionId(), null, committed.encode()); }
    FoodTransactionJournalIndex replay() { return FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal, frames), lookup); }
    int count(FoodInventoryImage image, net.minecraft.item.Item item) {
        return image.decodeStacks(lookup).stream().filter(stack -> stack.isOf(item)).mapToInt(ItemStack::getCount).sum();
    }
    NbtCompound resident(FoodEndpointReceipt receipt, FoodInventoryImage image, float health) {
        var node = new NbtCompound(); node.putString("id", "minecraft:villager"); node.putUuid("UUID", targetId.endpointId());
        node.putFloat("Health", health); node.putShort("DeathTime", (short) 0);
        var pos = new NbtList(); pos.add(NbtDouble.of(0.5)); pos.add(NbtDouble.of(-60)); pos.add(NbtDouble.of(1.5)); node.put("Pos", pos);
        node.put(FoodEndpointReceipt.TAG, receipt.toNbt()); node.put(FoodEndpointBirth.TAG, targetBirth.toNbt());
        node.putByteArray(FoodEndpointState.INVENTORY_TAG, image.bytes()); var inventory = new NbtList();
        for (var element : FoodInventoryImage.readCanonical(image.bytes(), FoodInventoryImage.MAX_BYTES).getList("slots", 10)) {
            var slot = (NbtCompound) element; if (slot.contains("stack")) inventory.add(slot.getCompound("stack").copy());
        }
        node.put("Inventory", inventory); var food = new NbtCompound(); food.putInt("schema", 1); food.putString("city", city.toString());
        food.putInt("progress", 40); food.putLong("due", 1); food.putLong("meals", 0); food.putLong("missed", 0); food.putBoolean("pending", true);
        node.put("jev_city_food_v1", food); return node;
    }
    NbtCompound entityChunk(NbtCompound resident, NbtCompound... others) {
        var chunk = new NbtCompound(); chunk.putIntArray("Position", new int[]{0, 0}); var roots = new NbtList();
        if (resident != null) roots.add(resident.copy()); for (var other : others) roots.add(other.copy()); chunk.put("Entities", roots); return chunk;
    }
    NbtCompound sourceChunk(FoodEndpointReceipt receipt, FoodInventoryImage image) {
        var node = new NbtCompound(); node.putString("id", "minecraft:barrel"); node.putInt("x", 2); node.putInt("y", -60); node.putInt("z", 0);
        node.put(FoodEndpointReceipt.TAG, receipt.toNbt()); node.put(FoodEndpointBirth.TAG, sourceBirth.toNbt());
        node.putByteArray(FoodEndpointState.INVENTORY_TAG, image.bytes()); var inventory = new NbtList();
        var slots = FoodInventoryImage.readCanonical(image.bytes(), FoodInventoryImage.MAX_BYTES).getList("slots", 10);
        for (int slotIndex = 0; slotIndex < slots.size(); slotIndex++) {
            var slot = slots.getCompound(slotIndex);
            if (slot.contains("stack")) { var stack = slot.getCompound("stack").copy(); stack.putByte("Slot", (byte) slotIndex); inventory.add(stack); }
        }
        node.put("Items", inventory); var nodes = new NbtList(); nodes.add(node); var chunk = new NbtCompound();
        chunk.putInt("xPos", sourceRoute.chunkX()); chunk.putInt("zPos", sourceRoute.chunkZ()); chunk.put("block_entities", nodes); return chunk;
    }
    byte[] canonical(NbtCompound node) { return FoodInventoryImage.canonicalBytes(node, FoodTransactionWal.MAX_PAYLOAD_BYTES); }
    FoodDeathSaveEvidence.PositiveProof positive(FoodEndpointSaveWitness.Route route, byte[] raw, UUID session) {
        String digest = FoodResidentMigrationPlan.digest(raw);
        return new FoodDeathSaveEvidence.PositiveProof(session, UUID.randomUUID(), route, digest, digest, 1, 2);
    }
    FoodResidentDeathRouteProvenance provenance() {
        byte[] raw = canonical(entityChunk(resident(targetBefore, targetBeforeImage, 20)));
        return new FoodResidentDeathRouteProvenance(targetBirth, null, targetBefore, targetBeforeImage,
                targetRoute, positive(targetRoute, raw, UUID.randomUUID()), raw);
    }
    FoodResidentDeathPlan plan(FoodEndpointReceipt sr, FoodInventoryImage si, FoodEndpointReceipt tr, FoodInventoryImage ti) {
        UUID operation = UUID.randomUUID(); long sequence = nextSequence();
        var context = FoodActiveResidentDeathContext.create(parent, index.transaction(parent.transactionId()).stage(), committed,
                sourceBirth, sourceRoute, sr, si, tr, ti, operation, sequence, provenance());
        var destroyed = FoodEndpointReceipt.create(journal, targetId, tr.revision() + 1, operation, parent.transactionId(),
                FoodEndpointReceipt.Phase.DESTROYED, tr.headHash(), ti.digest(), sequence);
        return new FoodResidentDeathPlan(null, tr, destroyed, ti, operation, 80, sequence,
                FoodResidentDeathPlan.canonicalResidentNbt(resident(tr, ti, 0)), context);
    }
    void prepareDeath(FoodEndpointReceipt sr, FoodInventoryImage si, FoodEndpointReceipt tr, FoodInventoryImage ti) {
        death = plan(sr, si, tr, ti);
        append(FoodTransactionWal.Kind.RESIDENT_DEATH_PREPARED, death.operationId(), parent.transactionId(), death.encode());
    }
    FoodActiveResidentDeathSourceSaved sourceSaved(UUID witness, UUID admission, long capture) {
        var context = death.activeParent(); var previous = index.death(targetId.endpointId()).latestSourceSaved();
        byte[] raw = canonical(sourceChunk(context.sourceFinalReceipt(), context.sourceFinalImage()));
        return new FoodActiveResidentDeathSourceSaved(death.headHash(), death.operationId(), context.sourceFinalReceipt(), context.sourceFinalImage(),
                positive(sourceRoute, raw, witness), new FoodDeathSaveEvidence.FenceProof(admission, UUID.randomUUID(), sourceRoute, 3, 0),
                capture, raw, previous == null ? death.headHash() : previous.headHash(), nextSequence(), capture);
    }
    void recordSource(FoodActiveResidentDeathSourceSaved saved) {
        append(FoodTransactionWal.Kind.RESIDENT_DEATH_SOURCE_SAVED, death.operationId(), parent.transactionId(), saved.encode());
    }
    FoodResidentDeathAbsence absence(long capture) {
        var previous = index.death(targetId.endpointId()).latestAbsence(); byte[] raw = canonical(entityChunk(null));
        var manifest = new FoodResidentMigrationSaved.AbsenceManifest(targetRoute, capture, OrderedSaveAdmission.Kind.SNAPSHOT,
                raw.length, FoodResidentMigrationPlan.digest(raw), "c".repeat(64), Set.of(targetId.endpointId()));
        return new FoodResidentDeathAbsence(death.headHash(), death.operationId(), manifest,
                previous == null ? death.headHash() : previous.headHash(), nextSequence());
    }
    void recordAbsence(FoodResidentDeathAbsence absence) {
        append(FoodTransactionWal.Kind.RESIDENT_DEATH_ABSENCE, death.operationId(), parent.transactionId(), absence.encode());
    }
    FoodResidentDeathSeal seal(UUID witness, UUID admission) {
        var d = index.death(targetId.endpointId()); var a = d.latestAbsence(); var source = d.latestSourceSaved();
        var negative = new FoodResidentMigrationSaved.SaveProof(witness, UUID.randomUUID(), targetRoute,
                a.manifest().snapshotDigest(), a.manifest().snapshotDigest(), 1, 2);
        return new FoodResidentDeathSeal(death.headHash(), death.operationId(), a.headHash(), negative,
                new FoodResidentMigrationSeal.FenceProof(admission, UUID.randomUUID(), targetRoute, 3, 0),
                nextSequence(), a.manifest().captureSequence(), source == null ? null : source.headHash());
    }
    void recordSeal(FoodResidentDeathSeal seal) {
        append(FoodTransactionWal.Kind.RESIDENT_DEATH_SEALED, death.operationId(), parent.transactionId(), seal.encode());
    }
    FoodResidentMigrationSaved.SaveProof proof(FoodEndpointSaveWitness.Route route, byte[] raw, UUID witnessSession) {
        String digest = FoodResidentMigrationPlan.digest(raw);
        return new FoodResidentMigrationSaved.SaveProof(witnessSession, UUID.randomUUID(), route, digest, digest, 1, 2);
    }
    FoodResidentMigrationSeal.FenceProof fence(FoodEndpointSaveWitness.Route route, UUID admissionSession, UUID generation) {
        return new FoodResidentMigrationSeal.FenceProof(admissionSession, generation, route, 2, 0);
    }
}
