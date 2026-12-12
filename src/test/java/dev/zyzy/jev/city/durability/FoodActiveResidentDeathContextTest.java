package dev.zyzy.jev.city.durability;

import java.util.*;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodActiveResidentDeathContextTest {
    private void run(String method) throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodActiveResidentDeathContextTestChecks", method); }
    @Test void preparedDeathCancelsWithoutAddingUndeliveredCargo() throws Throwable { run("preparedDeathCancelsWithoutAddingUndeliveredCargo"); }
    @Test void committedPlannedHeadsCannotProveActualTargetDelivery() throws Throwable { run("committedPlannedHeadsCannotProveActualTargetDelivery"); }
    @Test void sourceOnlyApplicationUsesDistinctDirectCompensationWithFullComponents() throws Throwable { run("sourceOnlyApplicationUsesDistinctDirectCompensationWithFullComponents"); }
    @Test void actuallyDeliveredCurrentTargetNeverRefunds() throws Throwable { run("actuallyDeliveredCurrentTargetNeverRefunds"); }
    @Test void durableAppliedAndOldNativeTargetBeforeCannotBecomeCancellation() throws Throwable { run("durableAppliedAndOldNativeTargetBeforeCannotBecomeCancellation"); }
    @Test void durableAppliedAndBothOldNativeImagesStillDeductsSourceOnce() throws Throwable { run("durableAppliedAndBothOldNativeImagesStillDeductsSourceOnce"); }
    @Test void durableAppliedSourceBeforeTargetAfterKeepsDeliveryAndDebitsSourceOnce() throws Throwable { run("durableAppliedSourceBeforeTargetAfterKeepsDeliveryAndDebitsSourceOnce"); }
    @Test void impossibleSourceBeforeTargetAfterRejectsWithoutChangingPhysicalInventory() throws Throwable { run("impossibleSourceBeforeTargetAfterRejectsWithoutChangingPhysicalInventory"); }
    @Test void completeSlotAndComponentMismatchRejectsEvenWhenTotalsAgree() throws Throwable { run("completeSlotAndComponentMismatchRejectsEvenWhenTotalsAgree"); }
    @Test void wrongBirthRouteReceiptParentAndStageCannotAcquireTerminalAuthority() throws Throwable { run("wrongBirthRouteReceiptParentAndStageCannotAcquireTerminalAuthority"); }
}

class FoodActiveResidentDeathContextTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries() { SharedConstants.createGameVersion(); Bootstrap.initialize(); lookup = BuiltinRegistries.createWrapperLookup(); }
    private FoodActiveResidentDeathContext create(FoodActiveResidentDeathTestFixture f,
            FoodEndpointReceipt source, FoodInventoryImage sourceImage, FoodEndpointReceipt target, FoodInventoryImage targetImage) {
        return FoodActiveResidentDeathContext.create(f.parent, f.index.transaction(f.parent.transactionId()).stage(), f.committed,
                f.sourceBirth, f.sourceRoute, source, sourceImage, target, targetImage, UUID.randomUUID(), f.nextSequence(), null);
    }
    void preparedDeathCancelsWithoutAddingUndeliveredCargo() {
        var f = new FoodActiveResidentDeathTestFixture(lookup, 1);
        var sourceBefore = FoodInventoryImage.capture(f.source, lookup); var targetBefore = FoodInventoryImage.capture(f.target, lookup);
        var context = create(f, f.sourceBefore, f.sourceBeforeImage, f.targetBefore, f.targetBeforeImage);
        assertEquals(FoodActiveResidentDeathContext.Outcome.CANCEL_UNDELIVERED, context.outcome());
        assertEquals(0, context.unreplayedDestroyedQuantity());
        assertArrayEquals(f.sourceBeforeImage.bytes(), context.sourceFinalImage().bytes());
        assertEquals(7, f.count(context.sourceFinalImage(), Items.CARROT));
        assertTrue(context.sourceFinalReceipt().isSuccessorOf(f.sourceBefore));
        assertEquals(FoodEndpointReceipt.Phase.CANCELLED, context.sourceFinalReceipt().phase());
        assertArrayEquals(sourceBefore.bytes(), FoodInventoryImage.capture(f.source, lookup).bytes());
        assertArrayEquals(targetBefore.bytes(), FoodInventoryImage.capture(f.target, lookup).bytes());
    }
    void committedPlannedHeadsCannotProveActualTargetDelivery() {
        var f = new FoodActiveResidentDeathTestFixture(lookup, 1); f.commit();
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.EXACT_AFTER, f.index.validateSnapshot(f.committed.target(), f.parent.targetAfterImage()));
        assertEquals(f.targetBefore, f.index.endpoint(f.targetId.endpointId()).receipt());
        var context = create(f, f.sourceBefore, f.sourceBeforeImage, f.targetBefore, f.targetBeforeImage);
        assertEquals(FoodActiveResidentDeathContext.Outcome.CANCEL_UNDELIVERED, context.outcome());
        assertEquals(0, context.unreplayedDestroyedQuantity());
        assertArrayEquals(f.sourceBeforeImage.bytes(), context.sourceFinalImage().bytes());
        assertNotEquals(f.committed.source(), context.sourceFinalReceipt());
        assertEquals(f.sourceBefore.revision() + 1, context.sourceFinalReceipt().revision());
    }
    void sourceOnlyApplicationUsesDistinctDirectCompensationWithFullComponents() {
        var f = new FoodActiveResidentDeathTestFixture(lookup, 1); f.commit();
        var context = create(f, f.committed.source(), f.parent.sourceAfterImage(), f.targetBefore, f.targetBeforeImage);
        assertEquals(FoodActiveResidentDeathContext.Outcome.RETURN_UNDELIVERED, context.outcome());
        assertEquals(0, context.unreplayedDestroyedQuantity());
        assertTrue(context.sourceFinalReceipt().isSuccessorOf(f.committed.source()));
        assertEquals(f.committed.source().revision() + 1, context.sourceFinalReceipt().revision());
        assertEquals(FoodEndpointReceipt.Phase.CANCELLED, context.sourceFinalReceipt().phase());
        assertNotEquals(f.sourceBefore, context.sourceFinalReceipt());
        assertArrayEquals(f.sourceBeforeImage.bytes(), context.sourceFinalImage().bytes());
        assertEquals(7, f.count(context.sourceFinalImage(), Items.CARROT));
        assertEquals(f.sourceBeforeImage.decodeStacks(lookup).get(3).get(DataComponentTypes.CUSTOM_DATA),
                context.sourceFinalImage().decodeStacks(lookup).get(3).get(DataComponentTypes.CUSTOM_DATA));
    }
    void actuallyDeliveredCurrentTargetNeverRefunds() {
        var f = new FoodActiveResidentDeathTestFixture(lookup, 1); f.commit();
        var context = create(f, f.committed.source(), f.parent.sourceAfterImage(), f.committed.target(), f.parent.targetAfterImage());
        assertEquals(FoodActiveResidentDeathContext.Outcome.DESTROY_DELIVERED, context.outcome());
        assertEquals(0, context.unreplayedDestroyedQuantity());
        assertTrue(context.sourceFinalReceipt().isSuccessorOf(f.committed.source()));
        assertEquals(FoodEndpointReceipt.Phase.APPLIED, context.sourceFinalReceipt().phase());
        assertArrayEquals(f.parent.sourceAfterImage().bytes(), context.sourceFinalImage().bytes());
        assertEquals(5, f.count(context.sourceFinalImage(), Items.CARROT));
        assertEquals(3, f.count(f.parent.targetAfterImage(), Items.CARROT));
        assertEquals(4, f.count(f.parent.targetAfterImage(), Items.WHEAT_SEEDS));
    }
    void durableAppliedAndOldNativeTargetBeforeCannotBecomeCancellation() {
        var f = new FoodActiveResidentDeathTestFixture(lookup, 1); f.applied();
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.EXACT_BEFORE, f.index.validateSnapshot(f.targetBefore, f.targetBeforeImage));
        var context = create(f, f.committed.source(), f.parent.sourceAfterImage(), f.targetBefore, f.targetBeforeImage);
        assertEquals(FoodActiveResidentDeathContext.Outcome.DESTROY_DELIVERED, context.outcome());
        assertEquals(f.parent.quantity(), context.unreplayedDestroyedQuantity());
        assertTrue(context.sourceFinalReceipt().isSuccessorOf(f.committed.source()));
        assertArrayEquals(f.parent.sourceAfterImage().bytes(), context.sourceFinalImage().bytes());
        assertEquals(5 + 1 + 2, f.count(context.sourceFinalImage(), Items.CARROT)
                + f.count(f.targetBeforeImage, Items.CARROT) + context.unreplayedDestroyedQuantity());
    }
    void durableAppliedAndBothOldNativeImagesStillDeductsSourceOnce() {
        var f = new FoodActiveResidentDeathTestFixture(lookup, 1); f.applied();
        var context = create(f, f.sourceBefore, f.sourceBeforeImage, f.targetBefore, f.targetBeforeImage);
        assertEquals(FoodActiveResidentDeathContext.Outcome.DESTROY_DELIVERED, context.outcome());
        assertEquals(2, context.unreplayedDestroyedQuantity());
        assertTrue(context.sourceFinalReceipt().isSuccessorOf(f.sourceBefore));
        assertArrayEquals(f.parent.sourceAfterImage().bytes(), context.sourceFinalImage().bytes());
        assertEquals(7, f.count(FoodInventoryImage.capture(f.source, lookup), Items.CARROT), "Pure intent never executes source debit");
    }
    void durableAppliedSourceBeforeTargetAfterKeepsDeliveryAndDebitsSourceOnce() {
        var f = new FoodActiveResidentDeathTestFixture(lookup, 1); f.applied();
        var context = create(f, f.sourceBefore, f.sourceBeforeImage, f.committed.target(), f.parent.targetAfterImage());
        assertEquals(FoodActiveResidentDeathContext.Outcome.DESTROY_DELIVERED, context.outcome());
        assertEquals(0, context.unreplayedDestroyedQuantity());
        assertTrue(context.sourceFinalReceipt().isSuccessorOf(f.sourceBefore));
        assertEquals(FoodEndpointReceipt.Phase.APPLIED, context.sourceFinalReceipt().phase());
        assertArrayEquals(f.parent.sourceAfterImage().bytes(), context.sourceFinalImage().bytes());
        assertEquals(8, f.count(context.sourceFinalImage(), Items.CARROT) + f.count(context.targetObservedImage(), Items.CARROT));
        assertEquals(7, f.count(FoodInventoryImage.capture(f.source, lookup), Items.CARROT));
    }
    void impossibleSourceBeforeTargetAfterRejectsWithoutChangingPhysicalInventory() {
        var f = new FoodActiveResidentDeathTestFixture(lookup, 1); f.commit();
        byte[] source = FoodInventoryImage.capture(f.source, lookup).bytes(), target = FoodInventoryImage.capture(f.target, lookup).bytes();
        assertThrows(IllegalArgumentException.class, () -> create(f, f.sourceBefore, f.sourceBeforeImage, f.committed.target(), f.parent.targetAfterImage()));
        assertArrayEquals(source, FoodInventoryImage.capture(f.source, lookup).bytes());
        assertArrayEquals(target, FoodInventoryImage.capture(f.target, lookup).bytes());
    }
    void completeSlotAndComponentMismatchRejectsEvenWhenTotalsAgree() {
        var f = new FoodActiveResidentDeathTestFixture(lookup, 1); f.commit();
        var sameCount = f.parent.sourceAfterImage().decodeStacks(lookup); var carrot = sameCount.get(3).copy();
        var forged = new NbtCompound(); forged.putString("origin", "foreign"); carrot.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(forged));
        sameCount.set(3, carrot); var wrongComponent = FoodInventoryImage.fromStacks(sameCount, lookup);
        assertEquals(f.count(f.parent.sourceAfterImage(), Items.CARROT), f.count(wrongComponent, Items.CARROT));
        assertThrows(IllegalArgumentException.class, () -> create(f, f.committed.source(), wrongComponent, f.targetBefore, f.targetBeforeImage));
        var moved = f.parent.targetBeforeImage().decodeStacks(lookup); moved.set(6, moved.get(7)); moved.set(7, ItemStack.EMPTY);
        assertThrows(IllegalArgumentException.class, () -> create(f, f.sourceBefore, f.sourceBeforeImage, f.targetBefore, FoodInventoryImage.fromStacks(moved, lookup)));
    }
    void wrongBirthRouteReceiptParentAndStageCannotAcquireTerminalAuthority() {
        var f = new FoodActiveResidentDeathTestFixture(lookup, 1); f.commit();
        var foreignBirth = FoodEndpointBirth.create(f.journal, f.targetId, UUID.randomUUID(), 2);
        assertThrows(IllegalArgumentException.class, () -> FoodActiveResidentDeathContext.create(f.parent, FoodTransactionJournalIndex.Stage.COMMITTED, f.committed,
                foreignBirth, f.sourceRoute, f.sourceBefore, f.sourceBeforeImage, f.targetBefore, f.targetBeforeImage, UUID.randomUUID(), f.nextSequence(), null));
        assertThrows(IllegalArgumentException.class, () -> FoodActiveResidentDeathContext.create(f.parent, FoodTransactionJournalIndex.Stage.COMMITTED, f.committed,
                f.sourceBirth, f.targetRoute, f.sourceBefore, f.sourceBeforeImage, f.targetBefore, f.targetBeforeImage, UUID.randomUUID(), f.nextSequence(), null));
        assertThrows(IllegalArgumentException.class, () -> FoodActiveResidentDeathContext.create(f.parent, FoodTransactionJournalIndex.Stage.PREPARED, f.committed,
                f.sourceBirth, f.sourceRoute, f.sourceBefore, f.sourceBeforeImage, f.targetBefore, f.targetBeforeImage, UUID.randomUUID(), f.nextSequence(), null));
        assertThrows(IllegalArgumentException.class, () -> FoodActiveResidentDeathContext.create(f.parent, FoodTransactionJournalIndex.Stage.COMMITTED, null,
                f.sourceBirth, f.sourceRoute, f.sourceBefore, f.sourceBeforeImage, f.targetBefore, f.targetBeforeImage, UUID.randomUUID(), f.nextSequence(), null));
    }
}
