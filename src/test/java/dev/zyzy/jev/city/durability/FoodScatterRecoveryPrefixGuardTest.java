package dev.zyzy.jev.city.durability;

import java.util.*;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.*;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodScatterRecoveryPrefixGuardTest {
    private void run(String method) throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodScatterRecoveryPrefixGuardChecks",method); }
    @Test void originalCancelledPersistedLootMayDrainAlongsideCompleteRetainedChildren() throws Throwable { run("originalCancelledPersistedLootMayDrainAlongsideCompleteRetainedChildren"); }
    @Test void absentCancelledLootDoesNotRemoveTheRetainedPresenceRequirement() throws Throwable { run("absentCancelledLootDoesNotRemoveTheRetainedPresenceRequirement"); }
    @Test void cancelledPermissionDoesNotAuthorizeUnpersistedOrSpawnFalseChildren() throws Throwable { run("cancelledPermissionDoesNotAuthorizeUnpersistedOrSpawnFalseChildren"); }
    @Test void callerWithholdsCancelledPermissionOutsideItsActualCut() throws Throwable { run("callerWithholdsCancelledPermissionOutsideItsActualCut"); }
    @Test void sealedBootRequiresFinalRetainedImagesAndCancelledAbsence() throws Throwable { run("sealedBootRequiresFinalRetainedImagesAndCancelledAbsence"); }
    @Test void actualItemComponentMismatchCannotBeCalledOriginalPrefix() throws Throwable { run("actualItemComponentMismatchCannotBeCalledOriginalPrefix"); }
    @Test void wrongReceiptOriginAndPhysicalRouteAreRejectedByActualSnapshotCodec() throws Throwable { run("wrongReceiptOriginAndPhysicalRouteAreRejectedByActualSnapshotCodec"); }
    @Test void fixedDecisionFromAnotherPlanCannotAuthorizeThisPrefix() throws Throwable { run("fixedDecisionFromAnotherPlanCannotAuthorizeThisPrefix"); }
}

/** Actual fixed-version Item/NBT projections. Boolean cut permission is supplied
 * by the production policy; this pure guard neither establishes cuts nor grants
 * native save authority, and these checks are not game or native IO evidence. */
class FoodScatterRecoveryPrefixGuardChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries() { SharedConstants.createGameVersion(); Bootstrap.initialize(); lookup=BuiltinRegistries.createWrapperLookup(); }
    private static final String HASH="a".repeat(64);
    private static FoodInventoryImage image(ItemStack... stacks) { return FoodInventoryImage.fromStacks(Arrays.asList(stacks),lookup); }
    private static FoodInventoryImage empty() { return FoodInventoryImage.fromStacks(Collections.nCopies(27,ItemStack.EMPTY),lookup); }
    private static byte[] bytes(NbtCompound raw) { try { return FoodSaveAdmissionBridge.encodeNative(raw); } catch(java.io.IOException e) { throw new IllegalArgumentException(e); } }
    private static ItemStack marked(String cargo) { var stack=new ItemStack(Items.IRON_INGOT,2); var raw=new NbtCompound(); raw.putString("cargo",cargo); stack.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(raw)); return stack; }

    private static final class Fixture {
        final FoodEndpointSaveWitness.Route sourceRoute=new FoodEndpointSaveWitness.Route("minecraft:overworld","chunk",0,0);
        final FoodEndpointSaveWitness.Route childRoute=new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",0,0);
        final FoodSourceScatterPlan plan;
        final FoodSourceScatterRecords.Reconcile fixed;
        final FoodScatterGroupProjection.Scope scope;
        Fixture() {
            UUID journal=UUID.randomUUID(),operation=UUID.randomUUID(),admission=UUID.randomUUID();
            var id=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,UUID.randomUUID(),sourceRoute.dimension(),UUID.randomUUID(),UUID.randomUUID(),8,64,8);
            var birth=FoodEndpointBirth.create(journal,id,UUID.randomUUID(),1);
            var stacks=new ArrayList<ItemStack>(Collections.nCopies(27,ItemStack.EMPTY));
            stacks.set(0,marked("original")); stacks.set(1,new ItemStack(Items.EMERALD,3)); stacks.set(2,new ItemStack(Items.CARROT,5));
            var source=FoodInventoryImage.fromStacks(stacks,lookup);
            var before=FoodEndpointReceipt.create(journal,id,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,source.digest(),2);
            var key=new FoodScatterSaveEvidence.CaptureKey(admission,UUID.randomUUID(),sourceRoute,1,OrderedSaveAdmission.Kind.SNAPSHOT,500,HASH,HASH,3);
            var proof=new FoodScatterSaveEvidence.PositiveCapture(UUID.randomUUID(),UUID.randomUUID(),key,1,1);
            var fence=new FoodScatterSaveEvidence.FenceCut(admission,key.workerGeneration(),sourceRoute,1,1,1);
            var childCut=new FoodScatterSaveEvidence.FenceCut(admission,UUID.randomUUID(),childRoute,1,0,0);
            var splits=new ArrayList<FoodScatterObservation.Split>();
            for(int slot=0;slot<3;slot++) splits.add(new FoodScatterObservation.Split(slot+1,slot,image(stacks.get(slot)),image(ItemStack.EMPTY),image(stacks.get(slot)),UUID.randomUUID(),8.5,64.25,8.5,childRoute,true,slot!=2));
            var observation=FoodScatterObservation.create(operation,sourceRoute.dimension(),8,64,8,100,source,empty(),before,splits);
            var loot=new FoodSourceScatterPlan.BlockLoot(271,UUID.randomUUID(),UUID.randomUUID(),image(new ItemStack(Items.BARREL)),8.5,64.25,8.5,childRoute,true,true);
            var original=new FoodSourceScatterPlan(operation,10,birth,before,sourceRoute,proof,fence,List.of(fence,childCut),observation,splits.stream().map(s->UUID.randomUUID()).toList(),List.of(loot));
            plan=FoodSourceScatterPlan.decode(original.encode(),lookup);
            UUID sourceSession=UUID.randomUUID(),childSession=UUID.randomUUID();
            var read=new FoodScatterSaveEvidence.ReadEvidence(HASH,HASH,2,List.of(
                new FoodScatterSaveEvidence.RouteRead(sourceRoute,sourceSession,0,new FoodScatterSaveEvidence.NativeReadCut(sourceSession,0),500,HASH),
                new FoodScatterSaveEvidence.RouteRead(childRoute,childSession,17,new FoodScatterSaveEvidence.NativeReadCut(childSession,17),500,HASH)));
            fixed=FoodSourceScatterRecords.Reconcile.decode(FoodSourceScatterRecords.Reconcile.create(plan,Set.of(1,271),FoodSourceScatterRecords.SourceDisposition.RETAIN,read,HASH,11).encode());
            scope=new FoodScatterGroupProjection.Scope(plan.children().stream().map(c->new FoodScatterGroupProjection.Member(c.provisionalOrigin(),c.finalOrigin(),c.finalReceipt(),c.image())).toList());
        }
        NbtCompound child(int ordinal,boolean fin) {
            var c=plan.child(ordinal); var raw=new NbtCompound(); raw.putString("id","minecraft:item"); raw.putUuid("UUID",c.childUuid());
            var pos=new NbtList(); pos.add(NbtDouble.of(c.x())); pos.add(NbtDouble.of(c.y())); pos.add(NbtDouble.of(c.z())); raw.put("Pos",pos);
            raw.put(FoodScatterItemOrigin.TAG,(fin?c.finalOrigin():c.provisionalOrigin()).toNbt());
            raw.put("Item",FoodInventoryImage.readCanonical(c.image().bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10).getCompound(0).getCompound("stack").copy());
            if(fin) { raw.put(FoodEndpointReceipt.TAG,c.finalReceipt().toNbt()); raw.putByteArray(FoodEndpointState.INVENTORY_TAG,c.image().bytes()); }
            return raw;
        }
        FoodEndpointSnapshot.Projection actual(NbtCompound... nodes) { return actualAt(childRoute,nodes); }
        FoodEndpointSnapshot.Projection actualAt(FoodEndpointSaveWitness.Route route,NbtCompound... nodes) {
            var raw=new NbtCompound(); raw.putIntArray("Position",new int[]{route.chunkX(),route.chunkZ()}); var list=new NbtList(); Arrays.stream(nodes).forEach(list::add); raw.put("Entities",list);
            return FoodEndpointSnapshot.capture(route.dimension(),route.storageType(),route.chunkX(),route.chunkZ(),bytes(raw),false,scope);
        }
        void validate(FoodEndpointSnapshot.Projection actual,boolean allowCancelled,boolean finalOnly) { FoodScatterRecoveryPrefixGuard.validate(plan,fixed,childRoute,actual,allowCancelled,finalOnly); }
    }

    void originalCancelledPersistedLootMayDrainAlongsideCompleteRetainedChildren() {
        var f=new Fixture(); assertEquals(Set.of(1),f.fixed.retained()); assertEquals(Set.of(271),f.fixed.cancelledPersistedLoot()); assertEquals(Set.of(3),f.fixed.destroyed());
        f.validate(f.actual(f.child(1,false),f.child(271,false)),true,false);
        f.validate(f.actual(f.child(1,true),f.child(271,true)),true,false);
    }
    void absentCancelledLootDoesNotRemoveTheRetainedPresenceRequirement() {
        var f=new Fixture(); f.validate(f.actual(f.child(1,false)),true,false);
        assertThrows(IllegalStateException.class,()->f.validate(f.actual(),true,false));
        assertThrows(IllegalStateException.class,()->f.validate(f.actual(f.child(271,false)),true,false));
    }
    void cancelledPermissionDoesNotAuthorizeUnpersistedOrSpawnFalseChildren() {
        var f=new Fixture();
        assertThrows(IllegalStateException.class,()->f.validate(f.actual(f.child(1,false),f.child(2,false)),true,false));
        assertThrows(IllegalStateException.class,()->f.validate(f.actual(f.child(1,false),f.child(3,false)),true,false));
    }
    void callerWithholdsCancelledPermissionOutsideItsActualCut() {
        var f=new Fixture(); var actual=f.actual(f.child(1,true),f.child(271,true));
        f.validate(actual,true,false);
        // The production caller computes the actual initial/mutation cut. This
        // guard cannot invent a cut from the item's bytes or its WAL ordinal.
        assertThrows(IllegalStateException.class,()->f.validate(actual,false,false));
    }
    void sealedBootRequiresFinalRetainedImagesAndCancelledAbsence() {
        var f=new Fixture(); f.validate(f.actual(f.child(1,true)),false,true);
        assertThrows(IllegalStateException.class,()->f.validate(f.actual(f.child(1,false)),false,true));
        assertThrows(IllegalStateException.class,()->f.validate(f.actual(f.child(1,true),f.child(271,true)),false,true));
    }
    void actualItemComponentMismatchCannotBeCalledOriginalPrefix() {
        var f=new Fixture(); var wrong=f.child(1,false);
        wrong.put("Item",FoodInventoryImage.readCanonical(image(marked("different")).bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10).getCompound(0).getCompound("stack").copy());
        assertThrows(IllegalArgumentException.class,()->f.actual(wrong));
    }
    void wrongReceiptOriginAndPhysicalRouteAreRejectedByActualSnapshotCodec() {
        var f=new Fixture(); var wrongReceipt=f.child(1,true); wrongReceipt.put(FoodEndpointReceipt.TAG,f.plan.child(271).finalReceipt().toNbt());
        assertThrows(IllegalArgumentException.class,()->f.actual(wrongReceipt));
        var wrongOrigin=f.child(1,false); wrongOrigin.put(FoodScatterItemOrigin.TAG,f.plan.child(271).provisionalOrigin().toNbt());
        assertThrows(IllegalArgumentException.class,()->f.actual(wrongOrigin));
        var wrongRoute=new FoodEndpointSaveWitness.Route(f.childRoute.dimension(),"entities",1,0); var moved=f.child(1,false); moved.getList("Pos",6).set(0,NbtDouble.of(24.5));
        assertThrows(IllegalArgumentException.class,()->f.actualAt(wrongRoute,moved));
    }
    void fixedDecisionFromAnotherPlanCannotAuthorizeThisPrefix() {
        var f=new Fixture(); var other=new Fixture(); var actual=f.actual(f.child(1,true));
        assertThrows(IllegalArgumentException.class,()->FoodScatterRecoveryPrefixGuard.validate(f.plan,other.fixed,f.childRoute,actual,true,false));
    }
}
