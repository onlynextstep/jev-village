package dev.zyzy.jev.city.durability;

import java.util.*;
import java.security.MessageDigest;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.registry.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodScatterChildAuthorityProjectionTest {
    private void run(String name)throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodScatterChildAuthorityProjectionChecks",name); }
    @Test void originalMembersRemainExactAndTheViewCannotGrantBootProof()throws Throwable {run("originalMembersRemainExactAndTheViewCannotGrantBootProof");}
    @Test void transferredChildBecomesAbsentAndTheActualTargetIsStillRequired()throws Throwable {run("transferredChildBecomesAbsentAndTheActualTargetIsStillRequired");}
    @Test void oldFinalRevivalCannotHideBehindTheUnchangedParentSeal()throws Throwable {run("oldFinalRevivalCannotHideBehindTheUnchangedParentSeal");}
    @Test void activeTargetFirstUsesDedicatedOwnerInsteadOfSelfWaitingParentGroup()throws Throwable {run("activeTargetFirstUsesDedicatedOwnerInsteadOfSelfWaitingParentGroup");}
    @Test void currentTargetSuccessorAllowsConsumptionButRejectsOldHeadAndFork()throws Throwable {run("currentTargetSuccessorAllowsConsumptionButRejectsOldHeadAndFork");}
    @Test void targetBirthAndIncarnationCannotBeReplacedByAnEqualInventory()throws Throwable {run("targetBirthAndIncarnationCannotBeReplacedByAnEqualInventory");}
    @Test void originalCancelledPersistedLootAndSpawnFalseRemainDistinctFromLive()throws Throwable {run("originalCancelledPersistedLootAndSpawnFalseRemainDistinctFromLive");}
    @Test void staleFrozenIndexAndAnotherJournalCannotAuthorizeCurrentRoute()throws Throwable {run("staleFrozenIndexAndAnotherJournalCannotAuthorizeCurrentRoute");}
    @Test void fullRawScopeRejectsComponentsPassengersAndUnregisteredForeignOrigin()throws Throwable {run("fullRawScopeRejectsComponentsPassengersAndUnregisteredForeignOrigin");}
    @Test void missingOtherOriginalChildAndSameRouteDeletionCannotEraseTarget()throws Throwable {run("missingOtherOriginalChildAndSameRouteDeletionCannotEraseTarget");}
    @Test void delegationNamesOnlyTheActualActiveOwnerAndStillNeedsItsLegValidator()throws Throwable {run("delegationNamesOnlyTheActualActiveOwnerAndStillNeedsItsLegValidator");}
    @Test void transferredTargetCannotAppearOnAnUnprovedForeignRoute()throws Throwable {run("transferredTargetCannotAppearOnAnUnprovedForeignRoute");}
    @Test void sealedTargetDeathRequiresOriginalTerminalAuthorityAndWholeTreeAbsence()throws Throwable {run("sealedTargetDeathRequiresOriginalTerminalAuthorityAndWholeTreeAbsence");}
    @Test void activeDeathNeverBecomesTerminalOrOrdinaryPresencePermission()throws Throwable {run("activeDeathNeverBecomesTerminalOrOrdinaryPresencePermission");}
    @Test void terminalTargetRejectsForgedPickupAnchorAndKeepsOriginalDeathSealAcrossBoot()throws Throwable {run("terminalTargetRejectsForgedPickupAnchorAndKeepsOriginalDeathSealAcrossBoot");}
    @Test void activeScatterDelegationDoesNotPretendUnfinishedCancellationWasSaved()throws Throwable {run("activeScatterDelegationDoesNotPretendUnfinishedCancellationWasSaved");}
    @Test void preflightBaselineDrainsOnlyTheExactHeldRawWithinItsInstallCut()throws Throwable {run("preflightBaselineDrainsOnlyTheExactHeldRawWithinItsInstallCut");}
    @Test void preflightBaselineKeepsItsCutImmutableAndRejectsWrongRouteAndFutureOldKeys()throws Throwable {run("preflightBaselineKeepsItsCutImmutableAndRejectsWrongRouteAndFutureOldKeys");}
    @Test void preflightBaselineDoesNotHideWrongBirthImageOrOriginalChildRevival()throws Throwable {run("preflightBaselineDoesNotHideWrongBirthImageOrOriginalChildRevival");}
    @Test void preflightBaselineRequiresTheExactForcedCurrentAndSealedDirectParent()throws Throwable {run("preflightBaselineRequiresTheExactForcedCurrentAndSealedDirectParent");}
    @Test void ordinaryForcedBeforeAndAfterRemainStrictWithoutChangingDelegation()throws Throwable {run("ordinaryForcedBeforeAndAfterRemainStrictWithoutChangingDelegation");}
    @Test void forcedMigrationDelegatesOnlyItsActualEndpointFromAndToRoutes()throws Throwable {run("forcedMigrationDelegatesOnlyItsActualEndpointFromAndToRoutes");}
    @Test void forcedRetirementDelegatesOnlyItsExactCurrentRouteAndStopsAtSeal()throws Throwable {run("forcedRetirementDelegatesOnlyItsExactCurrentRouteAndStopsAtSeal");}
    @Test void forcedDeathKeepsTerminalSourceAndLiveSiblingsStrictDuringItsOwnLeg()throws Throwable {run("forcedDeathKeepsTerminalSourceAndLiveSiblingsStrictDuringItsOwnLeg");}
    @Test void delegationCannotHideForeignTargetOrForeignActiveOwner()throws Throwable {run("delegationCannotHideForeignTargetOrForeignActiveOwner");}
}

/** Pure current-index and actual NBT checks. Controlled evidence fixtures do not
 * establish native IO, current-boot force, exposure, runtime pickup or payments.
 * The fixed-version forced-record fixture is shared in shape with ModelTest. */
class FoodScatterChildAuthorityProjectionChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();FoodSourceScatterTestChecks.initializeRegistries();}
    private static FoodInventoryImage image(ItemStack... stacks){return FoodInventoryImage.fromStacks(Arrays.asList(stacks),lookup);}
    private static FoodInventoryImage empty(int size){return FoodInventoryImage.fromStacks(Collections.nCopies(size,ItemStack.EMPTY),lookup);}
    private static byte[] bytes(NbtCompound raw){try{return FoodSaveAdmissionBridge.encodeNative(raw);}catch(java.io.IOException e){throw new IllegalArgumentException(e);}}
    private static String admissionDigest(OrderedSaveAdmission.Kind kind,byte[] raw){try{var d=MessageDigest.getInstance("SHA-256");d.update((byte)kind.ordinal());return HexFormat.of().formatHex(d.digest(raw));}catch(Exception e){throw new IllegalStateException(e);}}
    private static final class Fixture {
        final FoodSourceScatterTestChecks.F f=new FoodSourceScatterTestChecks.F();
        final UUID tx=UUID.randomUUID(),op=UUID.randomUUID();
        final FoodEndpointBirth targetBirth;final FoodEndpointReceipt targetBefore;final FoodInventoryImage targetBeforeImage;
        final FoodEndpointSaveWitness.Route targetRoute;
        final FoodScatterGroupProjection.Scope scope;
        final double targetX;
        FoodScatterChildPickupPlan plan;
        UUID admission=f.admission,worker=f.childWorker,witness=f.witness;
        long capture=100,epoch=100;
        Fixture(){this(false);}
        Fixture(boolean crossChunk){
            f.prepared();f.normalSeal();targetX=crossChunk?24.5:8.5;targetRoute=new FoodEndpointSaveWitness.Route(f.id.dimension(),"entities",crossChunk?1:0,0);
            var targetId=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,f.city,f.id.dimension(),UUID.randomUUID(),UUID.randomUUID(),(int)targetX,64,8);
            targetBirth=FoodEndpointBirth.create(f.journal,targetId,UUID.randomUUID(),f.next());
            f.append(FoodTransactionWal.Kind.BIRTH,targetBirth.operationId(),null,new FoodEndpointBirthRecord(targetBirth,empty(8)).encode());
            var anchor=FoodEndpointReceipt.create(f.journal,targetId,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,empty(8).digest(),f.next());
            f.append(FoodTransactionWal.Kind.ANCHOR,anchor.operationId(),null,new FoodEndpointAnchorRecord(anchor,empty(8),targetBirth).encode());
            var sourceId=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,f.city,f.id.dimension(),UUID.randomUUID(),UUID.randomUUID(),2,64,2);
            var sourceStacks=new ArrayList<ItemStack>(Collections.nCopies(27,ItemStack.EMPTY));sourceStacks.set(0,new ItemStack(Items.CARROT));var sourceImage=FoodInventoryImage.fromStacks(sourceStacks,lookup);
            var birth=FoodEndpointBirth.create(f.journal,sourceId,UUID.randomUUID(),f.next());f.append(FoodTransactionWal.Kind.BIRTH,birth.operationId(),null,new FoodEndpointBirthRecord(birth,sourceImage).encode());
            var sourceAnchor=FoodEndpointReceipt.create(f.journal,sourceId,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,sourceImage.digest(),f.next());f.append(FoodTransactionWal.Kind.ANCHOR,sourceAnchor.operationId(),null,new FoodEndpointAnchorRecord(sourceAnchor,sourceImage,birth).encode());
            var afterStacks=new ArrayList<ItemStack>(Collections.nCopies(8,ItemStack.EMPTY));afterStacks.set(0,new ItemStack(Items.CARROT));targetBeforeImage=FoodInventoryImage.fromStacks(afterStacks,lookup);
            var old=FoodPickupRecord.create(f.journal,UUID.randomUUID(),UUID.randomUUID(),sourceAnchor,anchor,sourceImage,empty(27),empty(8),targetBeforeImage,0,0,1,"jev-test",0,lookup);
            f.append(FoodTransactionWal.Kind.PREPARE,old.transactionId(),null,old.encode());var applied=FoodTransactionJournalIndex.Transition.applied(old,f.next());
            f.append(FoodTransactionWal.Kind.COMMIT,old.transactionId(),null,applied.encode());f.append(FoodTransactionWal.Kind.APPLIED,old.transactionId(),null,applied.encode());f.append(FoodTransactionWal.Kind.SEALED,old.transactionId(),null,applied.encode());
            var route=new FoodEndpointRouteHead(targetBirth,applied.target(),targetBeforeImage,targetId.endpointId(),targetRoute,1,UUID.randomUUID(),f.next());f.append(FoodTransactionWal.Kind.ROUTE_BOUND,route.operationId(),null,route.encode());
            UUID baselineOp=UUID.randomUUID();targetBefore=FoodEndpointReceipt.create(f.journal,targetId,applied.target().revision()+1,baselineOp,baselineOp,FoodEndpointReceipt.Phase.BASELINE,applied.target().headHash(),targetBeforeImage.digest(),f.next());
            f.append(FoodTransactionWal.Kind.ANCHOR,baselineOp,null,new FoodEndpointAnchorRecord(targetBefore,targetBeforeImage,targetBirth).encode());
            scope=new FoodScatterGroupProjection.Scope(f.plan.children().stream().map(c->new FoodScatterGroupProjection.Member(c.provisionalOrigin(),c.finalOrigin(),c.finalReceipt(),c.image())).toList());
            plan=plan(tx,op);
        }
        FoodScatterChildPickupPlan plan(UUID transaction,UUID operation){
            var child=f.plan.child(1);var sourceRaw=raw(f.childRoute,targetBefore,targetBeforeImage,true);var targetRaw=raw(targetRoute,targetBefore,targetBeforeImage,true);
            var sourceProof=proof(key(f.childRoute,sourceRaw,f.index.sequence()));var targetProof=f.childRoute.equals(targetRoute)?new FoodScatterSaveEvidence.PositiveCapture(witness,UUID.randomUUID(),sourceProof.capture(),sourceProof.writeEpoch(),sourceProof.syncEpoch()):proof(key(targetRoute,targetRaw,f.index.sequence()));
            return new FoodScatterChildPickupPlan(transaction,operation,child.finalOrigin(),child.finalReceipt(),child.image(),empty(1),child.route(),child.x(),child.y(),child.z(),targetBirth,targetBefore,targetBeforeImage,FoodScatterWholePickup.targetAfter(child.image(),targetBeforeImage,lookup).orElseThrow(),targetRoute,targetX,64.25,8.5,new FoodScatterChildPickupPlan.BeforeCapture(sourceProof,fence(sourceProof)),new FoodScatterChildPickupPlan.BeforeCapture(targetProof,fence(targetProof)),"jev-test",0,f.next());
        }
        FoodScatterSaveEvidence.CaptureKey key(FoodEndpointSaveWitness.Route route,byte[] raw,long forced){return new FoodScatterSaveEvidence.CaptureKey(admission,worker,route,capture++,OrderedSaveAdmission.Kind.SNAPSHOT,raw.length,admissionDigest(OrderedSaveAdmission.Kind.SNAPSHOT,raw),FoodEndpointSaveWitness.snapshotDigest(raw),forced);}
        FoodScatterSaveEvidence.PositiveCapture proof(FoodScatterSaveEvidence.CaptureKey key){return new FoodScatterSaveEvidence.PositiveCapture(witness,UUID.randomUUID(),key,epoch++,epoch++);}
        FoodScatterSaveEvidence.FenceCut fence(FoodScatterSaveEvidence.PositiveCapture proof){return new FoodScatterSaveEvidence.FenceCut(proof.capture().admissionSession(),proof.capture().workerGeneration(),proof.route(),epoch++,0,proof.capture().captureSequence());}
        FoodTransactionJournalIndex.ChildPickup current(){return f.index.childPickup(tx);}
        void append(FoodTransactionWal.Kind kind,byte[] payload){var event=FoodScatterChildPickupRecords.event(plan,kind,payload);f.append(event.kind(),event.transactionId(),event.parentId(),event.payloadBytes());}
        void append(FoodTransactionWal.Kind kind,FoodScatterChildPickupRecords.Payload payload){append(kind,payload.encode());}
        void reject(FoodTransactionWal.Kind kind,FoodScatterChildPickupRecords.Payload payload){var event=FoodScatterChildPickupRecords.event(plan,kind,payload.encode());assertThrows(IllegalArgumentException.class,()->f.index.acceptForced(f.frame(event.kind(),event.transactionId(),event.parentId(),event.payloadBytes()),lookup));}
        void prepared(){append(FoodTransactionWal.Kind.CHILD_PICKUP_PREPARED,plan.encode());}
        void commit(){append(FoodTransactionWal.Kind.CHILD_PICKUP_COMMITTED,FoodScatterChildPickupRecords.Committed.create(plan,f.next()));}
        FoodScatterChildPickupRecords.TargetSaved targetSaved(){var c=current().committed();var key=key(targetRoute,raw(targetRoute,c.targetAfter(),plan.targetAfterImage(),current().sourceIntent()==null),f.index.sequence());var intent=FoodScatterChildPickupRecords.Capture.target(plan,c,key,current().latestHash(),f.next());append(FoodTransactionWal.Kind.CHILD_PICKUP_CAPTURE,intent);var proof=proof(key);return FoodScatterChildPickupRecords.TargetSaved.create(plan,c,proof,fence(proof),current().latestHash(),f.next());}
        void target(){append(FoodTransactionWal.Kind.CHILD_PICKUP_TARGET_SAVED,targetSaved());}
        FoodScatterChildPickupRecords.SourceIntent intent(){return FoodScatterChildPickupRecords.SourceIntent.create(plan,current().committed(),current().latestTargetSaved(),current().latestHash(),f.next());}
        void removal(){append(FoodTransactionWal.Kind.CHILD_PICKUP_SOURCE_INTENT,intent());}
        FoodScatterChildPickupRecords.SourceAbsence absence(){var i=current().sourceIntent();var key=key(f.childRoute,raw(f.childRoute,current().committed().targetAfter(),plan.targetAfterImage(),false),f.index.sequence());append(FoodTransactionWal.Kind.CHILD_PICKUP_CAPTURE,FoodScatterChildPickupRecords.Capture.absence(plan,i,key,current().latestHash(),f.next()));var proof=proof(key);return FoodScatterChildPickupRecords.SourceAbsence.create(plan,i,proof,fence(proof),current().latestHash(),f.next());}
        void absent(){append(FoodTransactionWal.Kind.CHILD_PICKUP_SOURCE_ABSENCE,absence());}
        FoodScatterChildPickupRecords.Sealed seal(){return FoodScatterChildPickupRecords.Sealed.create(plan,current().committed(),current().latestTargetSaved(),current().sourceIntent(),current().latestAbsence(),current().latestHash(),f.next());}
        void finish(){append(FoodTransactionWal.Kind.CHILD_PICKUP_SEALED,seal());}
        byte[] raw(FoodEndpointSaveWitness.Route route,FoodEndpointReceipt targetReceipt,FoodInventoryImage targetImage,boolean sourcePresent){
            var root=new NbtCompound();root.putIntArray("Position",new int[]{route.chunkX(),route.chunkZ()});var nodes=new NbtList();
            if(route.equals(f.childRoute))for(var child:f.plan.children())if(sourcePresent||child.ledgerOrdinal()!=1)nodes.add(child(child));
            if(route.equals(targetRoute))nodes.add(target(targetReceipt,targetImage));root.put("Entities",nodes);return bytes(root);
        }
        NbtCompound child(FoodSourceScatterPlan.Child c){var n=new NbtCompound();n.putString("id","minecraft:item");n.putUuid("UUID",c.childUuid());position(n,c.x(),c.y(),c.z());n.putShort("Health",(short)5);n.putShort("PickupDelay",(short)0);n.put(FoodScatterItemOrigin.TAG,c.finalOrigin().toNbt());n.put(FoodEndpointReceipt.TAG,c.finalReceipt().toNbt());n.putByteArray(FoodEndpointState.INVENTORY_TAG,c.image().bytes());n.put("Item",FoodInventoryImage.readCanonical(c.image().bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10).getCompound(0).getCompound("stack").copy());return n;}
        NbtCompound target(FoodEndpointReceipt receipt,FoodInventoryImage image){var n=new NbtCompound();n.putString("id","minecraft:villager");n.putUuid("UUID",targetBirth.identity().endpointId());position(n,targetX,64.25,8.5);n.putFloat("Health",20);n.putShort("DeathTime",(short)0);n.put(FoodEndpointBirth.TAG,targetBirth.toNbt());n.put(FoodEndpointReceipt.TAG,receipt.toNbt());n.putByteArray(FoodEndpointState.INVENTORY_TAG,image.bytes());var slots=FoodInventoryImage.readCanonical(image.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10);var inventory=new NbtList();for(var value:slots){var slot=(NbtCompound)value;if(slot.contains("stack",10))inventory.add(slot.getCompound("stack").copy());}n.put("Inventory",inventory);return n;}
    }
    private static void position(NbtCompound n,double x,double y,double z){var p=new NbtList();p.add(NbtDouble.of(x));p.add(NbtDouble.of(y));p.add(NbtDouble.of(z));n.put("Pos",p);}
    private static FoodEndpointSnapshot.Projection project(FoodScatterChildAuthorityProjection.View v,FoodEndpointSaveWitness.Route route,byte[] raw){return FoodEndpointSnapshot.capture(route.dimension(),route.storageType(),route.chunkX(),route.chunkZ(),raw,false,v.registeredScope());}
    private static void finish(Fixture f){f.prepared();f.commit();f.target();f.removal();f.absent();f.finish();}
    private static FoodEndpointAnchorRecord nextBaseline(Fixture f,FoodInventoryImage actual){var before=f.current().seal().targetAfter();var op=UUID.randomUUID();var receipt=FoodEndpointReceipt.create(f.f.journal,before.identity(),before.revision()+1,op,op,FoodEndpointReceipt.Phase.BASELINE,before.headHash(),actual.digest(),f.f.next());var record=new FoodEndpointAnchorRecord(receipt,actual,f.targetBirth);f.f.append(FoodTransactionWal.Kind.ANCHOR,op,null,record.encode());return record;}
    private static byte[] raw(NbtCompound... nodes){var n=new NbtCompound();n.putIntArray("Position",new int[]{0,0});var list=new NbtList();for(var node:nodes)list.add(node);n.put("Entities",list);return bytes(n);}
    private static FoodScatterChildAuthorityProjection.TargetObligation target(FoodScatterChildAuthorityProjection.View v,Fixture f){return v.operation(f.f.op).targets().getFirst();}
    void originalMembersRemainExactAndTheViewCannotGrantBootProof(){
        var f=new Fixture();var v=FoodScatterChildAuthorityProjection.freeze(f.f.index);var op=v.operation(f.f.op);
        assertEquals(f.f.plan.childCount(),op.liveFinal().members().size());assertTrue(v.terminalAbsent().isEmpty());assertTrue(op.targets().isEmpty());
        v.requireSealedRoute(f.f.index,f.f.childRoute,project(v,f.f.childRoute,f.raw(f.f.childRoute,f.targetBefore,f.targetBeforeImage,true)));
        var seal=f.f.scatter().seal().encode();f.f.open();var reboot=FoodScatterChildAuthorityProjection.freeze(f.f.index);assertArrayEquals(seal,f.f.scatter().seal().encode());
        assertFalse(f.f.index.scatterChildrenCovered(f.f.scatter(),f.f.index.ownerOpenSequence()));assertEquals(op.liveFinal().members().keySet(),reboot.operation(f.f.op).liveFinal().members().keySet());
    }
    void transferredChildBecomesAbsentAndTheActualTargetIsStillRequired(){
        var f=new Fixture();finish(f);var v=FoodScatterChildAuthorityProjection.freeze(f.f.index);
        assertTrue(v.terminalAbsent().contains(f.plan.sourceUuid()));assertNull(v.operation(f.f.op).liveFinal().member(f.plan.sourceUuid()));assertNotNull(v.registeredScope().member(f.plan.sourceUuid()));
        v.requireSealedRoute(f.f.index,f.targetRoute,project(v,f.targetRoute,f.raw(f.targetRoute,f.current().seal().targetAfter(),f.plan.targetAfterImage(),false)));
        var current = f.current().seal().targetAfter();
        assertThrows(IllegalArgumentException.class, () -> target(v,f).requireCurrent(f.f.index, f.targetBirth, f.targetBefore, f.targetBeforeImage));
        assertEquals(current, target(v,f).transferredTo());
    }
    void preflightBaselineDrainsOnlyTheExactHeldRawWithinItsInstallCut(){
        var f=new Fixture();finish(f);var held=f.current().seal().targetAfter();var beforeRaw=f.raw(f.targetRoute,held,empty(8),false);var old=f.key(f.targetRoute,beforeRaw,f.f.index.sequence());var baseline=nextBaseline(f,empty(8));var transition=new FoodScatterChildAuthorityProjection.PreflightBaseline(held,baseline,f.targetRoute,Map.of(f.targetRoute,old.captureSequence()));var view=FoodScatterChildAuthorityProjection.freeze(f.f.index);var projection=project(view,f.targetRoute,beforeRaw);
        assertThrows(IllegalArgumentException.class,()->view.requireSealedRoute(f.f.index,f.targetRoute,projection));view.requirePreflightRoute(f.f.index,f.targetRoute,projection,old,transition);
        var newRaw=f.raw(f.targetRoute,baseline.receipt(),baseline.image(),false);var fresh=f.key(f.targetRoute,newRaw,f.f.index.sequence());view.requirePreflightRoute(f.f.index,f.targetRoute,project(view,f.targetRoute,newRaw),fresh,transition);view.requireSealedRoute(f.f.index,f.targetRoute,project(view,f.targetRoute,newRaw));
    }
    void preflightBaselineKeepsItsCutImmutableAndRejectsWrongRouteAndFutureOldKeys(){
        var f=new Fixture();finish(f);var held=f.current().seal().targetAfter();var oldRaw=f.raw(f.targetRoute,held,f.plan.targetAfterImage(),false);var key=f.key(f.targetRoute,oldRaw,f.f.index.sequence());var baseline=nextBaseline(f,f.plan.targetAfterImage());var mutable=new HashMap<FoodEndpointSaveWitness.Route,Long>();mutable.put(f.targetRoute,key.captureSequence());var transition=new FoodScatterChildAuthorityProjection.PreflightBaseline(held,baseline,f.targetRoute,mutable);mutable.put(f.targetRoute,Long.MAX_VALUE);assertEquals(key.captureSequence(),transition.installCuts().get(f.targetRoute));assertThrows(UnsupportedOperationException.class,()->transition.installCuts().clear());var view=FoodScatterChildAuthorityProjection.freeze(f.f.index);var raw=project(view,f.targetRoute,oldRaw);var later=f.key(f.targetRoute,oldRaw,f.f.index.sequence());assertThrows(IllegalArgumentException.class,()->view.requirePreflightRoute(f.f.index,f.targetRoute,raw,later,transition));var foreign=new FoodEndpointSaveWitness.Route(f.targetRoute.dimension(),"entities",9,0);var wrong=f.key(foreign,oldRaw,f.f.index.sequence());assertThrows(IllegalArgumentException.class,()->view.requirePreflightRoute(f.f.index,f.targetRoute,raw,wrong,transition));
    }
    void preflightBaselineDoesNotHideWrongBirthImageOrOriginalChildRevival(){
        var f=new Fixture();finish(f);var held=f.current().seal().targetAfter();var baseline=nextBaseline(f,empty(8));var transition=new FoodScatterChildAuthorityProjection.PreflightBaseline(held,baseline,f.targetRoute,Map.of(f.targetRoute,Long.MAX_VALUE));var view=FoodScatterChildAuthorityProjection.freeze(f.f.index);
        var oldImage=f.raw(f.targetRoute,held,f.plan.targetAfterImage(),false);assertThrows(IllegalArgumentException.class,()->view.requirePreflightRoute(f.f.index,f.targetRoute,project(view,f.targetRoute,oldImage),f.key(f.targetRoute,oldImage,f.f.index.sequence()),transition));
        var resurrected=f.raw(f.targetRoute,held,empty(8),true);assertThrows(IllegalArgumentException.class,()->view.requirePreflightRoute(f.f.index,f.targetRoute,project(view,f.targetRoute,resurrected),f.key(f.targetRoute,resurrected,f.f.index.sequence()),transition));
        final NbtCompound root;try{root=FoodSaveAdmissionBridge.decode(f.raw(f.targetRoute,held,empty(8),false));}catch(java.io.IOException bad){throw new IllegalArgumentException(bad);}for(var value:root.getList("Entities",10)){var node=(NbtCompound)value;if(node.getUuid("UUID").equals(f.plan.targetUuid()))node.put(FoodEndpointBirth.TAG,FoodEndpointBirth.create(f.f.journal,f.targetBirth.identity(),UUID.randomUUID(),f.targetBirth.requiredWalSequence()).toNbt());}var wrongBirth=bytes(root);assertThrows(IllegalArgumentException.class,()->view.requirePreflightRoute(f.f.index,f.targetRoute,project(view,f.targetRoute,wrongBirth),f.key(f.targetRoute,wrongBirth,f.f.index.sequence()),transition));
        var withoutPeers=raw(f.target(held,empty(8)));assertThrows(IllegalArgumentException.class,()->view.requirePreflightRoute(f.f.index,f.targetRoute,project(view,f.targetRoute,withoutPeers),f.key(f.targetRoute,withoutPeers,f.f.index.sequence()),transition));
    }
    void preflightBaselineRequiresTheExactForcedCurrentAndSealedDirectParent(){
        var f=new Fixture();finish(f);var held=f.current().seal().targetAfter();var baseline=nextBaseline(f,empty(8));var view=FoodScatterChildAuthorityProjection.freeze(f.f.index);var actual=f.raw(f.targetRoute,held,empty(8),false);var key=f.key(f.targetRoute,actual,f.f.index.sequence());var raw=project(view,f.targetRoute,actual);
        var forgedReceipt=FoodEndpointReceipt.create(f.f.journal,held.identity(),baseline.receipt().revision(),UUID.randomUUID(),UUID.randomUUID(),FoodEndpointReceipt.Phase.BASELINE,held.headHash(),empty(8).digest(),baseline.receipt().requiredWalSequence());var forged=new FoodScatterChildAuthorityProjection.PreflightBaseline(held,new FoodEndpointAnchorRecord(forgedReceipt,empty(8),f.targetBirth),f.targetRoute,Map.of(f.targetRoute,Long.MAX_VALUE));assertThrows(IllegalArgumentException.class,()->view.requirePreflightRoute(f.f.index,f.targetRoute,raw,key,forged));
        assertThrows(IllegalArgumentException.class,()->new FoodScatterChildAuthorityProjection.PreflightBaseline(f.targetBefore,baseline,f.targetRoute,Map.of(f.targetRoute,Long.MAX_VALUE)));
        var valid=new FoodScatterChildAuthorityProjection.PreflightBaseline(held,baseline,f.targetRoute,Map.of(f.targetRoute,Long.MAX_VALUE));f.f.open();assertThrows(IllegalArgumentException.class,()->view.requirePreflightRoute(f.f.index,f.targetRoute,raw,key,valid));
    }
    private static FoodEndpointAnchorRecord freshBarrel(Fixture f,int x){var id=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,f.f.city,f.f.id.dimension(),UUID.randomUUID(),UUID.randomUUID(),x,64,9);var stacks=new ArrayList<>(Collections.nCopies(27,ItemStack.EMPTY));stacks.set(0,new ItemStack(Items.CARROT));var contents=FoodInventoryImage.fromStacks(stacks,lookup);var birth=FoodEndpointBirth.create(f.f.journal,id,UUID.randomUUID(),f.f.next());f.f.append(FoodTransactionWal.Kind.BIRTH,birth.operationId(),null,new FoodEndpointBirthRecord(birth,contents).encode());var receipt=FoodEndpointReceipt.create(f.f.journal,id,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,contents.digest(),f.f.next());var anchor=new FoodEndpointAnchorRecord(receipt,contents,birth);f.f.append(FoodTransactionWal.Kind.ANCHOR,receipt.operationId(),null,anchor.encode());return anchor;}
    void ordinaryForcedBeforeAndAfterRemainStrictWithoutChangingDelegation(){
        var f=new Fixture();finish(f);var baseline=nextBaseline(f,empty(8));var source=freshBarrel(f,9);var stacks=new ArrayList<>(Collections.nCopies(8,ItemStack.EMPTY));stacks.set(0,new ItemStack(Items.CARROT));var after=FoodInventoryImage.fromStacks(stacks,lookup);var record=FoodPickupRecord.create(f.f.journal,UUID.randomUUID(),UUID.randomUUID(),source.receipt(),baseline.receipt(),source.image(),empty(27),empty(8),after,0,0,1,"jev-test",0,lookup);f.f.append(FoodTransactionWal.Kind.PREPARE,record.transactionId(),null,record.encode());var view=FoodScatterChildAuthorityProjection.freeze(f.f.index);var beforeRaw=f.raw(f.targetRoute,baseline.receipt(),empty(8),false);view.requireSealedRoute(f.f.index,f.targetRoute,project(view,f.targetRoute,beforeRaw));var premature=FoodTransactionJournalIndex.Transition.applied(record,f.f.next());var afterRaw=f.raw(f.targetRoute,premature.target(),after,false);assertThrows(IllegalArgumentException.class,()->view.requireSealedRoute(f.f.index,f.targetRoute,project(view,f.targetRoute,afterRaw)));
        f.f.append(FoodTransactionWal.Kind.COMMIT,record.transactionId(),null,premature.encode());var committed=FoodScatterChildAuthorityProjection.freeze(f.f.index);committed.requireSealedRoute(f.f.index,f.targetRoute,project(committed,f.targetRoute,beforeRaw));committed.requireSealedRoute(f.f.index,f.targetRoute,project(committed,f.targetRoute,afterRaw));f.f.append(FoodTransactionWal.Kind.APPLIED,record.transactionId(),null,premature.encode());var applied=FoodScatterChildAuthorityProjection.freeze(f.f.index);applied.requireSealedRoute(f.f.index,f.targetRoute,project(applied,f.targetRoute,afterRaw));var oldRaw=f.raw(f.targetRoute,f.current().seal().targetAfter(),f.plan.targetAfterImage(),false);assertThrows(IllegalArgumentException.class,()->applied.requireSealedRoute(f.f.index,f.targetRoute,project(applied,f.targetRoute,oldRaw)));
    }
    private static FoodResidentMigrationPlan migrating(Fixture f){var receipt=f.f.index.endpoint(f.plan.targetUuid()).receipt();var bound=f.f.index.routeHead(f.plan.targetUuid());var to=new FoodEndpointSaveWitness.Route(bound.route().dimension(),"entities",1,0);var current=consumedFour(f);var node=f.target(receipt,current);position(node,24.5,64.25,8.5);return new FoodResidentMigrationPlan(bound,f.targetBirth,receipt,current,f.plan.targetUuid(),bound.route(),to,bound.epoch()+1,UUID.randomUUID(),f.f.next(),FoodResidentMigrationPlan.canonicalResidentNbt(node));}
    private static FoodInventoryImage consumedFour(Fixture f){var stacks=new ArrayList<>(f.plan.targetAfterImage().decodeStacks(lookup));stacks.set(0,stacks.getFirst().copyWithCount(4));return FoodInventoryImage.fromStacks(stacks,lookup);}
    private static FoodScatterChildAuthorityProjection.ChangingTarget changing(FoodScatterChildAuthorityProjection.ChangingOwnerKind kind,UUID id,UUID op){return new FoodScatterChildAuthorityProjection.ChangingTarget(kind,id,op);}
    private static byte[] migrationDestination(Fixture f,FoodResidentMigrationPlan plan,boolean marker){var node=f.target(plan.receipt(),plan.image());position(node,24.5,64.25,8.5);if(marker)node.put(FoodResidentMigrationMarker.TAG,plan.marker().toNbt());var root=new NbtCompound();root.putIntArray("Position",new int[]{1,0});var nodes=new NbtList();nodes.add(node);root.put("Entities",nodes);return bytes(root);}
    private static void migrationSeal(Fixture f,FoodResidentMigrationPlan plan){var source=survivingChildren(f);var sha=FoodEndpointSaveWitness.snapshotDigest(source);var destinationSha=FoodEndpointSaveWitness.snapshotDigest(migrationDestination(f,plan,true));var owner=UUID.randomUUID();var manifest=new FoodResidentMigrationSaved.AbsenceManifest(plan.from(),800,OrderedSaveAdmission.Kind.SNAPSHOT,source.length,admissionDigest(OrderedSaveAdmission.Kind.SNAPSHOT,source),sha,Set.of(plan.rootUuid()));var positive=new FoodResidentMigrationSaved.SaveProof(owner,UUID.randomUUID(),plan.to(),destinationSha,destinationSha,3,4);var saved=new FoodResidentMigrationSaved(plan.headHash(),plan.operationId(),positive,manifest,f.f.next());f.f.append(FoodTransactionWal.Kind.MIGRATION_DEST_SAVED,plan.operationId(),null,saved.encode());var bound=new FoodEndpointRouteHead(f.targetBirth,plan.receipt(),plan.image(),plan.rootUuid(),plan.to(),plan.epoch(),plan.operationId(),f.f.next());var negative=new FoodResidentMigrationSaved.SaveProof(owner,UUID.randomUUID(),plan.from(),sha,sha,5,6);var seal=new FoodResidentMigrationSeal(saved.headHash(),plan.operationId(),positive,negative,new FoodResidentMigrationSeal.FenceProof(UUID.randomUUID(),UUID.randomUUID(),plan.from(),1,800),bound,f.f.next());f.f.append(FoodTransactionWal.Kind.MIGRATION_SEALED,plan.operationId(),null,seal.encode());}
    void forcedMigrationDelegatesOnlyItsActualEndpointFromAndToRoutes(){
        var f=new Fixture();finish(f);var plan=migrating(f);var owner=changing(FoodScatterChildAuthorityProjection.ChangingOwnerKind.MIGRATION,f.plan.targetUuid(),plan.operationId());var before=FoodScatterChildAuthorityProjection.freeze(f.f.index);var beforeSource=project(before,plan.from(),survivingChildren(f));assertThrows(IllegalArgumentException.class,()->before.requireForeignChangingRoute(f.f.index,plan.from(),beforeSource,owner));f.f.append(FoodTransactionWal.Kind.MIGRATION_PREPARED,plan.operationId(),null,plan.encode());var view=FoodScatterChildAuthorityProjection.freeze(f.f.index);var source=project(view,plan.from(),survivingChildren(f));assertThrows(IllegalArgumentException.class,()->view.requireSealedRoute(f.f.index,plan.from(),source));view.requireForeignChangingRoute(f.f.index,plan.from(),source,owner);var destination=project(view,plan.to(),migrationDestination(f,plan,true));view.requireForeignChangingRoute(f.f.index,plan.to(),destination,owner);
        assertThrows(IllegalArgumentException.class,()->view.requireForeignChangingRoute(f.f.index,plan.to(),destination,changing(FoodScatterChildAuthorityProjection.ChangingOwnerKind.RETIREMENT,f.plan.targetUuid(),plan.operationId())));assertThrows(IllegalArgumentException.class,()->view.requireForeignChangingRoute(f.f.index,plan.to(),destination,changing(FoodScatterChildAuthorityProjection.ChangingOwnerKind.MIGRATION,f.plan.targetUuid(),UUID.randomUUID())));var wrongRoute=new FoodEndpointSaveWitness.Route(plan.to().dimension(),"entities",2,0);assertThrows(IllegalArgumentException.class,()->view.requireForeignChangingRoute(f.f.index,wrongRoute,destination,owner));assertThrows(IllegalArgumentException.class,()->view.requireForeignChangingRoute(f.f.index,plan.from(),project(view,plan.from(),f.raw(plan.from(),plan.receipt(),plan.image(),true)),owner));
        migrationSeal(f,plan);var sealed=FoodScatterChildAuthorityProjection.freeze(f.f.index);assertThrows(IllegalArgumentException.class,()->sealed.requireForeignChangingRoute(f.f.index,plan.to(),project(sealed,plan.to(),migrationDestination(f,plan,true)),owner));sealed.requireSealedRoute(f.f.index,plan.to(),project(sealed,plan.to(),migrationDestination(f,plan,true)));
    }
    void forcedRetirementDelegatesOnlyItsExactCurrentRouteAndStopsAtSeal(){
        var f=new Fixture();finish(f);var migration=migrating(f);f.f.append(FoodTransactionWal.Kind.MIGRATION_PREPARED,migration.operationId(),null,migration.encode());migrationSeal(f,migration);var bound=f.f.index.routeHead(f.plan.targetUuid());var plan=new FoodResidentMarkerRetirementPlan(bound,f.targetBirth,migration.receipt(),migration.image(),migration.marker(),UUID.randomUUID(),f.f.next());var owner=changing(FoodScatterChildAuthorityProjection.ChangingOwnerKind.RETIREMENT,f.plan.targetUuid(),plan.operationId());f.f.append(FoodTransactionWal.Kind.MIGRATION_MARKER_RETIRE_PREPARED,plan.operationId(),null,plan.encode());var view=FoodScatterChildAuthorityProjection.freeze(f.f.index);for(boolean marker:new boolean[]{true,false}){var actual=project(view,bound.route(),migrationDestination(f,migration,marker));assertThrows(IllegalArgumentException.class,()->view.requireSealedRoute(f.f.index,bound.route(),actual));view.requireForeignChangingRoute(f.f.index,bound.route(),actual,owner);}assertThrows(IllegalArgumentException.class,()->view.requireForeignChangingRoute(f.f.index,migration.from(),project(view,migration.from(),survivingChildren(f)),owner));
        var after=migrationDestination(f,migration,false);var sha=FoodEndpointSaveWitness.snapshotDigest(after);var seal=new FoodResidentMarkerRetirementSeal(plan.headHash(),plan.operationId(),new FoodResidentMigrationSaved.SaveProof(UUID.randomUUID(),UUID.randomUUID(),bound.route(),sha,sha,7,8),new FoodResidentMigrationSeal.FenceProof(UUID.randomUUID(),UUID.randomUUID(),bound.route(),1,900),f.f.next());f.f.append(FoodTransactionWal.Kind.MIGRATION_MARKER_RETIRED,plan.operationId(),null,seal.encode());var finalView=FoodScatterChildAuthorityProjection.freeze(f.f.index);finalView.requireSealedRoute(f.f.index,bound.route(),project(finalView,bound.route(),after));assertThrows(IllegalArgumentException.class,()->finalView.requireForeignChangingRoute(f.f.index,bound.route(),project(finalView,bound.route(),after),owner));
    }
    void forcedDeathKeepsTerminalSourceAndLiveSiblingsStrictDuringItsOwnLeg(){
        var f=new Fixture();finish(f);var plan=prepareDeath(f);var view=FoodScatterChildAuthorityProjection.freeze(f.f.index);var owner=changing(FoodScatterChildAuthorityProjection.ChangingOwnerKind.RESIDENT_DEATH,f.plan.targetUuid(),plan.operationId());var absent=project(view,f.targetRoute,survivingChildren(f));assertThrows(IllegalArgumentException.class,()->view.requireSealedRoute(f.f.index,f.targetRoute,absent));view.requireForeignChangingRoute(f.f.index,f.targetRoute,absent,owner);var alive=f.target(plan.before(),plan.currentImage());alive.putFloat("Health",0);var nodes=f.f.plan.children().stream().filter(c->!c.childUuid().equals(f.plan.sourceUuid())).map(f::child).collect(java.util.stream.Collectors.toCollection(ArrayList::new));nodes.add(alive);view.requireForeignChangingRoute(f.f.index,f.targetRoute,project(view,f.targetRoute,raw(nodes.toArray(NbtCompound[]::new))),owner);
        assertThrows(IllegalArgumentException.class,()->view.requireForeignChangingRoute(f.f.index,f.targetRoute,project(view,f.targetRoute,raw()),owner));var resurrected=f.raw(f.targetRoute,plan.before(),plan.currentImage(),true);assertThrows(IllegalArgumentException.class,()->view.requireForeignChangingRoute(f.f.index,f.targetRoute,project(view,f.targetRoute,resurrected),owner));assertThrows(IllegalArgumentException.class,()->view.requireForeignChangingRoute(f.f.index,f.targetRoute,absent,changing(FoodScatterChildAuthorityProjection.ChangingOwnerKind.RESIDENT_DEATH,f.plan.targetUuid(),UUID.randomUUID())));sealDeath(f,plan);var terminal=FoodScatterChildAuthorityProjection.freeze(f.f.index);terminal.requireSealedRoute(f.f.index,f.targetRoute,project(terminal,f.targetRoute,survivingChildren(f)));assertThrows(IllegalArgumentException.class,()->terminal.requireForeignChangingRoute(f.f.index,f.targetRoute,project(terminal,f.targetRoute,survivingChildren(f)),owner));
        activeOrdinaryParentDeathKeepsBothDedicatedLegsSeparate();
    }
    private static byte[] barrelRaw(FoodEndpointBirth birth, FoodEndpointReceipt receipt, FoodInventoryImage image) {
        var node = new NbtCompound(); var id = receipt.identity();
        node.putString("id", "minecraft:barrel"); node.putInt("x", id.x()); node.putInt("y", id.y()); node.putInt("z", id.z());
        node.put(FoodEndpointBirth.TAG, birth.toNbt()); node.put(FoodEndpointReceipt.TAG, receipt.toNbt());
        node.putByteArray(FoodEndpointState.INVENTORY_TAG, image.bytes()); var nativeItems = new NbtList();
        var slots = FoodInventoryImage.readCanonical(image.bytes(), FoodInventoryImage.MAX_BYTES).getList("slots", 10);
        for (int i = 0; i < slots.size(); i++) if (slots.getCompound(i).contains("stack", 10)) {
            var stack = slots.getCompound(i).getCompound("stack").copy(); stack.putByte("Slot", (byte) i); nativeItems.add(stack);
        }
        node.put("Items", nativeItems); var blockEntities = new NbtList(); blockEntities.add(node);
        var root = new NbtCompound(); root.putInt("xPos", id.x() >> 4); root.putInt("zPos", id.z() >> 4);
        root.put("block_entities", blockEntities); return bytes(root);
    }
    private static void activeOrdinaryParentDeathKeepsBothDedicatedLegsSeparate() {
        var f = new Fixture(); finish(f); var baseline = nextBaseline(f, empty(8)); var barrel = freshBarrel(f, 9);
        var sourceBirth = f.f.index.birth(barrel.receipt().identity().endpointId()).birth();
        var sourceRoute = new FoodEndpointSaveWitness.Route(f.f.id.dimension(), "chunk", 0, 0);
        var stacks = new ArrayList<>(Collections.nCopies(8, ItemStack.EMPTY)); stacks.set(0, new ItemStack(Items.CARROT));
        var after = FoodInventoryImage.fromStacks(stacks, lookup);
        var parent = FoodPickupRecord.create(f.f.journal, UUID.randomUUID(), UUID.randomUUID(), barrel.receipt(), baseline.receipt(),
                barrel.image(), empty(27), empty(8), after, 0, 0, 1, "jev-test", 0, lookup);
        f.f.append(FoodTransactionWal.Kind.PREPARE, parent.transactionId(), null, parent.encode());
        var committed = FoodTransactionJournalIndex.Transition.applied(parent, f.f.next());
        f.f.append(FoodTransactionWal.Kind.COMMIT, parent.transactionId(), null, committed.encode());
        var op = UUID.randomUUID(); long sequence = f.f.next();
        var context = FoodActiveResidentDeathContext.create(parent, FoodTransactionJournalIndex.Stage.COMMITTED, committed,
                sourceBirth, sourceRoute, committed.source(), parent.sourceAfterImage(), committed.target(), after, op, sequence, null);
        var destroyed = FoodEndpointReceipt.create(f.f.journal, baseline.receipt().identity(), committed.target().revision() + 1,
                op, parent.transactionId(), FoodEndpointReceipt.Phase.DESTROYED, committed.target().headHash(), after.digest(), sequence);
        var resident = f.target(committed.target(), after); resident.putFloat("Health", 0);
        var plan = new FoodResidentDeathPlan(f.f.index.routeHead(f.plan.targetUuid()), committed.target(), destroyed, after,
                op, 55, sequence, FoodResidentDeathPlan.canonicalResidentNbt(resident), context);
        var owner = changing(FoodScatterChildAuthorityProjection.ChangingOwnerKind.RESIDENT_DEATH, f.plan.targetUuid(), op);
        var preforce = FoodScatterChildAuthorityProjection.freeze(f.f.index);
        var absent = survivingChildren(f);
        assertThrows(IllegalArgumentException.class, () -> preforce.requireForeignChangingRoute(f.f.index, f.targetRoute,
                project(preforce, f.targetRoute, absent), owner));
        f.f.append(FoodTransactionWal.Kind.RESIDENT_DEATH_PREPARED, op, parent.transactionId(), plan.encode());
        assertEquals(FoodTransactionJournalIndex.Stage.TERMINATING, f.f.index.transaction(parent.transactionId()).stage());
        var view = FoodScatterChildAuthorityProjection.freeze(f.f.index);
        view.requireForeignChangingRoute(f.f.index, f.targetRoute, project(view, f.targetRoute, absent), owner);
        var sourceAfter = barrelRaw(sourceBirth, context.sourceFinalReceipt(), context.sourceFinalImage());
        view.requireForeignChangingRoute(f.f.index, sourceRoute, project(view, sourceRoute, sourceAfter), owner);
        // Foreign checks do not grant either dedicated raw leg permission. The
        // dedicated owner must still reject this original, unsettled barrel.
        var sourceBefore = barrelRaw(sourceBirth, barrel.receipt(), barrel.image());
        view.requireForeignChangingRoute(f.f.index, sourceRoute, project(view, sourceRoute, sourceBefore), owner);
        assertFalse(FoodActiveResidentDeathContext.matches(barrel.receipt(), barrel.image(), context.sourceFinalReceipt(), context.sourceFinalImage()));
        assertThrows(IllegalArgumentException.class, () -> view.requireForeignChangingRoute(f.f.index, sourceRoute,
                project(view, sourceRoute, sourceAfter), changing(FoodScatterChildAuthorityProjection.ChangingOwnerKind.MIGRATION, f.plan.targetUuid(), op)));
        var wrongRoute = new FoodEndpointSaveWitness.Route(sourceRoute.dimension(), "chunk", 1, 0);
        assertThrows(IllegalArgumentException.class, () -> view.requireForeignChangingRoute(f.f.index, wrongRoute,
                project(view, sourceRoute, sourceAfter), owner));
        var revived = f.raw(f.targetRoute, committed.target(), after, true);
        assertThrows(IllegalArgumentException.class, () -> view.requireForeignChangingRoute(f.f.index, f.targetRoute,
                project(view, f.targetRoute, revived), owner));
    }
    private record Peer(FoodScatterChildPickupPlan plan,FoodEndpointBirth birth,FoodEndpointReceipt after){ }
    private static NbtCompound peerNode(FoodEndpointBirth birth,FoodEndpointReceipt receipt,FoodInventoryImage image){var node=new NbtCompound();node.putString("id","minecraft:villager");node.putUuid("UUID",birth.identity().endpointId());position(node,12.5,64.25,8.5);node.putFloat("Health",20);node.putShort("DeathTime",(short)0);node.put(FoodEndpointBirth.TAG,birth.toNbt());node.put(FoodEndpointReceipt.TAG,receipt.toNbt());node.putByteArray(FoodEndpointState.INVENTORY_TAG,image.bytes());var inventory=new NbtList();for(var value:FoodInventoryImage.readCanonical(image.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10)){var slot=(NbtCompound)value;if(slot.contains("stack",10))inventory.add(slot.getCompound("stack").copy());}node.put("Inventory",inventory);return node;}
    private static byte[] peersRaw(Fixture f,FoodEndpointBirth birth,FoodEndpointReceipt receipt,FoodInventoryImage image,boolean childTwo,boolean firstTarget){var nodes=new ArrayList<NbtCompound>();for(var child:f.f.plan.children())if(child.ledgerOrdinal()!=1&&(childTwo||child.ledgerOrdinal()!=2))nodes.add(f.child(child));if(firstTarget)nodes.add(f.target(f.current().seal().targetAfter(),f.plan.targetAfterImage()));nodes.add(peerNode(birth,receipt,image));return raw(nodes.toArray(NbtCompound[]::new));}
    private static void peerPut(Fixture f,FoodScatterChildPickupPlan plan,FoodTransactionWal.Kind kind,byte[] payload){var event=FoodScatterChildPickupRecords.event(plan,kind,payload);f.f.append(event.kind(),event.transactionId(),event.parentId(),event.payloadBytes());}
    private static void peerPut(Fixture f,FoodScatterChildPickupPlan plan,FoodTransactionWal.Kind kind,FoodScatterChildPickupRecords.Payload payload){peerPut(f,plan,kind,payload.encode());}
    private static Peer secondTransferredTarget(Fixture f){
        var id=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,f.f.city,f.f.id.dimension(),UUID.randomUUID(),UUID.randomUUID(),12,64,8);var birth=FoodEndpointBirth.create(f.f.journal,id,UUID.randomUUID(),f.f.next());f.f.append(FoodTransactionWal.Kind.BIRTH,birth.operationId(),null,new FoodEndpointBirthRecord(birth,empty(8)).encode());var anchor=FoodEndpointReceipt.create(f.f.journal,id,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,empty(8).digest(),f.f.next());f.f.append(FoodTransactionWal.Kind.ANCHOR,anchor.operationId(),null,new FoodEndpointAnchorRecord(anchor,empty(8),birth).encode());var source=freshBarrel(f,10);var slots=new ArrayList<>(Collections.nCopies(8,ItemStack.EMPTY));slots.set(0,new ItemStack(Items.CARROT));var inventory=FoodInventoryImage.fromStacks(slots,lookup);var ordinary=FoodPickupRecord.create(f.f.journal,UUID.randomUUID(),UUID.randomUUID(),source.receipt(),anchor,source.image(),empty(27),empty(8),inventory,0,0,1,"jev-test",0,lookup);f.f.append(FoodTransactionWal.Kind.PREPARE,ordinary.transactionId(),null,ordinary.encode());var applied=FoodTransactionJournalIndex.Transition.applied(ordinary,f.f.next());f.f.append(FoodTransactionWal.Kind.COMMIT,ordinary.transactionId(),null,applied.encode());f.f.append(FoodTransactionWal.Kind.APPLIED,ordinary.transactionId(),null,applied.encode());f.f.append(FoodTransactionWal.Kind.SEALED,ordinary.transactionId(),null,applied.encode());var bound=new FoodEndpointRouteHead(birth,applied.target(),inventory,id.endpointId(),f.targetRoute,1,UUID.randomUUID(),f.f.next());f.f.append(FoodTransactionWal.Kind.ROUTE_BOUND,bound.operationId(),null,bound.encode());var op=UUID.randomUUID();var before=FoodEndpointReceipt.create(f.f.journal,id,applied.target().revision()+1,op,op,FoodEndpointReceipt.Phase.BASELINE,applied.target().headHash(),inventory.digest(),f.f.next());f.f.append(FoodTransactionWal.Kind.ANCHOR,op,null,new FoodEndpointAnchorRecord(before,inventory,birth).encode());
        var child=f.f.plan.child(2);var afterImage=FoodScatterWholePickup.targetAfter(child.image(),inventory,lookup).orElseThrow();var beforeRaw=peersRaw(f,birth,before,inventory,true,true);var baseline=f.proof(f.key(f.targetRoute,beforeRaw,f.f.index.sequence()));var plan=new FoodScatterChildPickupPlan(UUID.randomUUID(),UUID.randomUUID(),child.finalOrigin(),child.finalReceipt(),child.image(),empty(1),child.route(),child.x(),child.y(),child.z(),birth,before,inventory,afterImage,f.targetRoute,12.5,64.25,8.5,new FoodScatterChildPickupPlan.BeforeCapture(baseline,f.fence(baseline)),new FoodScatterChildPickupPlan.BeforeCapture(baseline,f.fence(baseline)),"jev-test",0,f.f.next());peerPut(f,plan,FoodTransactionWal.Kind.CHILD_PICKUP_PREPARED,plan.encode());var commit=FoodScatterChildPickupRecords.Committed.create(plan,f.f.next());peerPut(f,plan,FoodTransactionWal.Kind.CHILD_PICKUP_COMMITTED,commit);var targetRaw=peersRaw(f,birth,commit.targetAfter(),afterImage,true,true);var targetKey=f.key(f.targetRoute,targetRaw,f.f.index.sequence());var capture=FoodScatterChildPickupRecords.Capture.target(plan,commit,targetKey,f.f.index.childPickup(plan.transactionId()).latestHash(),f.f.next());peerPut(f,plan,FoodTransactionWal.Kind.CHILD_PICKUP_CAPTURE,capture);var proof=f.proof(targetKey);var saved=FoodScatterChildPickupRecords.TargetSaved.create(plan,commit,proof,f.fence(proof),capture.headHash(),f.f.next());peerPut(f,plan,FoodTransactionWal.Kind.CHILD_PICKUP_TARGET_SAVED,saved);var intent=FoodScatterChildPickupRecords.SourceIntent.create(plan,commit,saved,saved.headHash(),f.f.next());peerPut(f,plan,FoodTransactionWal.Kind.CHILD_PICKUP_SOURCE_INTENT,intent);var finalRaw=peersRaw(f,birth,commit.targetAfter(),afterImage,false,true);var absenceKey=f.key(f.targetRoute,finalRaw,f.f.index.sequence());var absenceCapture=FoodScatterChildPickupRecords.Capture.absence(plan,intent,absenceKey,intent.headHash(),f.f.next());peerPut(f,plan,FoodTransactionWal.Kind.CHILD_PICKUP_CAPTURE,absenceCapture);var negative=f.proof(absenceKey);var absent=FoodScatterChildPickupRecords.SourceAbsence.create(plan,intent,negative,f.fence(negative),absenceCapture.headHash(),f.f.next());peerPut(f,plan,FoodTransactionWal.Kind.CHILD_PICKUP_SOURCE_ABSENCE,absent);var seal=FoodScatterChildPickupRecords.Sealed.create(plan,commit,saved,intent,absent,absent.headHash(),f.f.next());peerPut(f,plan,FoodTransactionWal.Kind.CHILD_PICKUP_SEALED,seal);return new Peer(plan,birth,commit.targetAfter());
    }
    void delegationCannotHideForeignTargetOrForeignActiveOwner(){
        var f=new Fixture();finish(f);var peer=secondTransferredTarget(f);var migration=migrating(f);f.f.append(FoodTransactionWal.Kind.MIGRATION_PREPARED,migration.operationId(),null,migration.encode());var owner=changing(FoodScatterChildAuthorityProjection.ChangingOwnerKind.MIGRATION,f.plan.targetUuid(),migration.operationId());var view=FoodScatterChildAuthorityProjection.freeze(f.f.index);var source=peersRaw(f,peer.birth(),peer.after(),peer.plan().targetAfterImage(),false,false);view.requireForeignChangingRoute(f.f.index,migration.from(),project(view,migration.from(),source),owner);
        var forged=FoodEndpointReceipt.create(peer.after().journalId(),peer.after().identity(),peer.after().revision(),UUID.randomUUID(),UUID.randomUUID(),peer.after().phase(),peer.after().parentHash(),peer.after().imageHash(),peer.after().requiredWalSequence());var bad=peersRaw(f,peer.birth(),forged,peer.plan().targetAfterImage(),false,false);assertThrows(IllegalArgumentException.class,()->view.requireForeignChangingRoute(f.f.index,migration.from(),project(view,migration.from(),bad),owner));
        var node=peerNode(peer.birth(),peer.after(),peer.plan().targetAfterImage());node.putFloat("Health",0);var op=UUID.randomUUID();var destroyed=FoodEndpointReceipt.create(f.f.journal,peer.after().identity(),peer.after().revision()+1,op,peer.plan().transactionId(),FoodEndpointReceipt.Phase.DESTROYED,peer.after().headHash(),peer.plan().targetAfterImage().digest(),f.f.next());var death=new FoodResidentDeathPlan(f.f.index.routeHead(peer.plan().targetUuid()),peer.after(),destroyed,peer.plan().targetAfterImage(),op,44,f.f.next(),FoodResidentDeathPlan.canonicalResidentNbt(node));f.f.append(FoodTransactionWal.Kind.RESIDENT_DEATH_PREPARED,op,peer.plan().transactionId(),death.encode());var both=FoodScatterChildAuthorityProjection.freeze(f.f.index);assertThrows(IllegalArgumentException.class,()->both.requireForeignChangingRoute(f.f.index,migration.from(),project(both,migration.from(),source),owner));
    }
    void oldFinalRevivalCannotHideBehindTheUnchangedParentSeal(){
        var f=new Fixture();var oldSeal=f.f.scatter().seal().encode();finish(f);var v=FoodScatterChildAuthorityProjection.freeze(f.f.index);
        var resurrected=project(v,f.targetRoute,f.raw(f.targetRoute,f.current().seal().targetAfter(),f.plan.targetAfterImage(),true));
        assertThrows(IllegalArgumentException.class,()->v.requireSealedRoute(f.f.index,f.targetRoute,resurrected));assertArrayEquals(oldSeal,f.f.scatter().seal().encode());
        var hidden=new FoodEndpointSnapshot.Projection(List.of(),Set.of(f.plan.sourceUuid()),Set.of(),Map.of());assertThrows(IllegalArgumentException.class,()->v.requireTerminalAbsent(hidden));
    }
    void activeTargetFirstUsesDedicatedOwnerInsteadOfSelfWaitingParentGroup(){
        var f=new Fixture();f.prepared();f.commit();var v=FoodScatterChildAuthorityProjection.freeze(f.f.index);var op=v.operation(f.f.op);
        assertEquals(f.tx,op.activePickups().get(f.plan.sourceUuid()));assertFalse(v.terminalAbsent().contains(f.plan.sourceUuid()));assertNull(op.liveFinal().member(f.plan.sourceUuid()));
        byte[] mid=f.raw(f.targetRoute,f.current().committed().targetAfter(),f.plan.targetAfterImage(),true);
        FoodScatterChildPickupCapture.targetAfter(f.plan,f.current().committed().requiredWalSequence(),f.key(f.targetRoute,mid,f.f.index.sequence()),mid,v.registeredScope());
        assertThrows(IllegalArgumentException.class,()->v.requireSealedRoute(f.f.index,f.targetRoute,project(v,f.targetRoute,mid)));
        f.target();f.removal();assertFalse(FoodScatterChildAuthorityProjection.freeze(f.f.index).terminalAbsent().contains(f.plan.sourceUuid()));
    }
    void currentTargetSuccessorAllowsConsumptionButRejectsOldHeadAndFork(){
        var f=new Fixture();finish(f);var v=FoodScatterChildAuthorityProjection.freeze(f.f.index);var old=f.current().seal().targetAfter();
        target(v,f).requireCurrent(f.f.index,f.targetBirth,old,empty(8));
        UUID op=UUID.randomUUID();var current=FoodEndpointReceipt.create(f.f.journal,old.identity(),old.revision()+1,op,op,FoodEndpointReceipt.Phase.BASELINE,old.headHash(),empty(8).digest(),f.f.next());
        f.f.append(FoodTransactionWal.Kind.ANCHOR,op,null,new FoodEndpointAnchorRecord(current,empty(8),f.targetBirth).encode());
        var now=FoodScatterChildAuthorityProjection.freeze(f.f.index);target(now,f).requireCurrent(f.f.index,f.targetBirth,current,empty(8));
        assertThrows(IllegalArgumentException.class,()->target(now,f).requireCurrent(f.f.index,f.targetBirth,old,empty(8)));
        var fork=FoodEndpointReceipt.create(f.f.journal,old.identity(),current.revision(),UUID.randomUUID(),UUID.randomUUID(),FoodEndpointReceipt.Phase.BASELINE,old.headHash(),empty(8).digest(),current.requiredWalSequence());
        assertThrows(IllegalArgumentException.class,()->target(now,f).requireCurrent(f.f.index,f.targetBirth,fork,empty(8)));
    }
    void targetBirthAndIncarnationCannotBeReplacedByAnEqualInventory(){
        var f=new Fixture();finish(f);var v=FoodScatterChildAuthorityProjection.freeze(f.f.index);var receipt=f.current().seal().targetAfter();
        var birth=FoodEndpointBirth.create(f.f.journal,f.targetBirth.identity(),UUID.randomUUID(),f.targetBirth.requiredWalSequence());
        assertThrows(IllegalArgumentException.class,()->target(v,f).requireCurrent(f.f.index,birth,receipt,f.plan.targetAfterImage()));
        assertThrows(IllegalArgumentException.class,()->target(v,f).requireCurrent(f.f.index,f.targetBirth,receipt,empty(1)));
    }
    void originalCancelledPersistedLootAndSpawnFalseRemainDistinctFromLive(){
        var f=new FoodSourceScatterTestChecks.F();f.prepared();var r=f.reconcile(Set.of(1,271));f.put(FoodTransactionWal.Kind.SCATTER_RECONCILE,r);f.saved(Set.of(1));f.cancelLoot();f.put(FoodTransactionWal.Kind.SCATTER_CAPTURE,f.sourceCapture());f.put(FoodTransactionWal.Kind.SCATTER_SEALED,f.seal());
        var v=FoodScatterChildAuthorityProjection.freeze(f.index);assertEquals(Set.of(f.plan.child(1).childUuid()),v.operation(f.op).liveFinal().members().keySet());
        assertTrue(v.terminalAbsent().contains(f.plan.child(271).childUuid()));assertTrue(v.terminalAbsent().contains(f.plan.child(2).childUuid()));assertTrue(v.operation(f.op).targets().isEmpty());
        var failed=new FoodSourceScatterTestChecks.F(false,true);failed.prepared();failed.put(FoodTransactionWal.Kind.SCATTER_RECONCILE,failed.reconcile(Set.of()));
        var fv=FoodScatterChildAuthorityProjection.freeze(failed.index);assertTrue(fv.operation(failed.op).terminalAbsent().contains(failed.plan.child(1).childUuid()));assertTrue(fv.terminalAbsent().isEmpty());assertTrue(fv.operation(failed.op).liveFinal().members().isEmpty());
    }
    void staleFrozenIndexAndAnotherJournalCannotAuthorizeCurrentRoute(){
        var f=new Fixture();var v=FoodScatterChildAuthorityProjection.freeze(f.f.index);f.f.open();assertThrows(IllegalArgumentException.class,()->v.requireIndex(f.f.index));
        var other=new Fixture();assertThrows(IllegalArgumentException.class,()->v.requireIndex(other.f.index));assertThrows(UnsupportedOperationException.class,()->v.operations().clear());
    }
    void fullRawScopeRejectsComponentsPassengersAndUnregisteredForeignOrigin(){
        var f=new Fixture();var v=FoodScatterChildAuthorityProjection.freeze(f.f.index);var c=f.f.plan.child(1);var altered=f.child(c);altered.getCompound("Item").putInt("count",1);
        assertThrows(IllegalArgumentException.class,()->project(v,f.f.childRoute,raw(altered)));
        var boat=new NbtCompound();boat.putString("id","minecraft:boat");boat.putUuid("UUID",UUID.randomUUID());position(boat,8.5,64,8.5);var passengers=new NbtList();passengers.add(f.child(c));boat.put("Passengers",passengers);
        assertThrows(IllegalArgumentException.class,()->project(v,f.f.childRoute,raw(boat)));
        var foreign=new Fixture();assertThrows(IllegalArgumentException.class,()->project(v,f.f.childRoute,foreign.raw(foreign.f.childRoute,foreign.targetBefore,foreign.targetBeforeImage,true)));
    }
    void missingOtherOriginalChildAndSameRouteDeletionCannotEraseTarget(){
        var f=new Fixture();finish(f);var v=FoodScatterChildAuthorityProjection.freeze(f.f.index);
        var onlyTarget=project(v,f.targetRoute,raw(f.target(f.current().seal().targetAfter(),f.plan.targetAfterImage())));
        assertThrows(IllegalArgumentException.class,()->v.requireSealedRoute(f.f.index,f.targetRoute,onlyTarget));
        var deletion=FoodEndpointSnapshot.capture(f.targetRoute.dimension(),"entities",0,0,new byte[0],true,v.registeredScope());assertThrows(IllegalArgumentException.class,()->v.requireSealedRoute(f.f.index,f.targetRoute,deletion));
    }
    void delegationNamesOnlyTheActualActiveOwnerAndStillNeedsItsLegValidator(){
        var f=new Fixture();f.prepared();f.commit();var v=FoodScatterChildAuthorityProjection.freeze(f.f.index);
        byte[] mid=f.raw(f.targetRoute,f.current().committed().targetAfter(),f.plan.targetAfterImage(),true);
        v.requireForeignRoute(f.f.index,f.targetRoute,project(v,f.targetRoute,mid),f.tx);
        assertThrows(IllegalArgumentException.class,()->v.requireForeignRoute(f.f.index,f.targetRoute,project(v,f.targetRoute,mid),UUID.randomUUID()));
        byte[] badOwnLeg=f.raw(f.targetRoute,f.current().committed().targetAfter(),f.plan.targetAfterImage(),false);
        // Delegation is deliberately not a claim that this owner's source leg is valid.
        v.requireForeignRoute(f.f.index,f.targetRoute,project(v,f.targetRoute,badOwnLeg),f.tx);
        assertThrows(IllegalArgumentException.class,()->FoodScatterChildPickupCapture.targetAfter(f.plan,f.current().committed().requiredWalSequence(),f.key(f.targetRoute,badOwnLeg,f.f.index.sequence()),badOwnLeg,v.registeredScope()));
        f.target();f.removal();f.absent();f.finish();var done=FoodScatterChildAuthorityProjection.freeze(f.f.index);
        assertThrows(IllegalArgumentException.class,()->done.requireForeignRoute(f.f.index,f.targetRoute,project(done,f.targetRoute,badOwnLeg),f.tx));
    }
    void transferredTargetCannotAppearOnAnUnprovedForeignRoute(){
        var f=new Fixture();finish(f);var v=FoodScatterChildAuthorityProjection.freeze(f.f.index);
        var route=new FoodEndpointSaveWitness.Route(f.targetRoute.dimension(),"entities",1,0);
        var target=f.target(f.current().seal().targetAfter(),f.plan.targetAfterImage());position(target,24.5,64.25,8.5);
        var root=new NbtCompound();root.putIntArray("Position",new int[]{1,0});var nodes=new NbtList();nodes.add(target);root.put("Entities",nodes);
        var projection=project(v,route,bytes(root));assertThrows(IllegalArgumentException.class,()->v.requireSealedRoute(f.f.index,route,projection));
    }
    private static FoodResidentDeathPlan prepareDeath(Fixture f){
        var stacks=new ArrayList<>(f.plan.targetAfterImage().decodeStacks(lookup));stacks.set(0,stacks.getFirst().copyWithCount(4));var current=FoodInventoryImage.fromStacks(stacks,lookup);
        var before=f.current().seal().targetAfter();var node=f.target(before,current);node.putFloat("Health",0);var op=UUID.randomUUID();
        var destroyed=FoodEndpointReceipt.create(f.f.journal,before.identity(),before.revision()+1,op,before.transactionId(),FoodEndpointReceipt.Phase.DESTROYED,before.headHash(),current.digest(),f.f.next());
        var plan=new FoodResidentDeathPlan(f.f.index.routeHead(f.plan.targetUuid()),before,destroyed,current,op,42,f.f.next(),FoodResidentDeathPlan.canonicalResidentNbt(node));
        f.f.append(FoodTransactionWal.Kind.RESIDENT_DEATH_PREPARED,op,f.tx,plan.encode());return plan;
    }
    private static FoodResidentDeathAbsence deathAbsence(Fixture f,FoodResidentDeathPlan plan,long capture){
        byte[] actual=raw();var digest=FoodEndpointSaveWitness.snapshotDigest(actual);
        var manifest=new FoodResidentMigrationSaved.AbsenceManifest(plan.route(),capture,OrderedSaveAdmission.Kind.EMPTY_ENTITY_CHUNK,actual.length,admissionDigest(OrderedSaveAdmission.Kind.EMPTY_ENTITY_CHUNK,actual),digest,Set.of(plan.rootUuid()));
        var previous=f.f.index.death(plan.rootUuid()).latestAbsence();var absence=new FoodResidentDeathAbsence(plan.headHash(),plan.operationId(),manifest,previous==null?plan.headHash():previous.headHash(),f.f.next());
        f.f.append(FoodTransactionWal.Kind.RESIDENT_DEATH_ABSENCE,plan.operationId(),f.tx,absence.encode());return absence;
    }
    private static FoodResidentDeathSeal sealDeath(Fixture f,FoodResidentDeathPlan plan){
        var absence=deathAbsence(f,plan,500);var digest=absence.manifest().snapshotDigest();
        var negative=new FoodResidentMigrationSaved.SaveProof(UUID.randomUUID(),UUID.randomUUID(),plan.route(),digest,digest,5,6);
        var seal=new FoodResidentDeathSeal(plan.headHash(),plan.operationId(),absence.headHash(),negative,new FoodResidentMigrationSeal.FenceProof(UUID.randomUUID(),UUID.randomUUID(),plan.route(),1,500),f.f.next(),500);
        f.f.append(FoodTransactionWal.Kind.RESIDENT_DEATH_SEALED,plan.operationId(),f.tx,seal.encode());return seal;
    }
    private static byte[] survivingChildren(Fixture f){
        return raw(f.f.plan.children().stream().filter(c->!c.childUuid().equals(f.plan.sourceUuid())).map(f::child).toArray(NbtCompound[]::new));
    }
    void sealedTargetDeathRequiresOriginalTerminalAuthorityAndWholeTreeAbsence(){
        var f=new Fixture();finish(f);var originalParent=f.f.scatter().seal().encode();var originalPickup=f.current().seal().encode();var plan=prepareDeath(f);sealDeath(f,plan);
        var v=FoodScatterChildAuthorityProjection.freeze(f.f.index);var obligation=target(v,f);assertEquals(plan.destroyed(),obligation.sealedDeath(f.f.index).plan().destroyed());
        assertEquals(4,obligation.sealedDeath(f.f.index).plan().currentImage().decodeStacks(lookup).getFirst().getCount());assertTrue(v.terminalAbsent().contains(f.plan.targetUuid()));assertTrue(v.terminalAbsent().contains(f.plan.sourceUuid()));
        var actual=project(v,f.targetRoute,survivingChildren(f));v.requireSealedRoute(f.f.index,f.targetRoute,actual);obligation.requireTerminal(f.f.index,actual);
        var staleTarget=project(v,f.targetRoute,f.raw(f.targetRoute,f.current().seal().targetAfter(),f.plan.targetAfterImage(),false));assertThrows(IllegalArgumentException.class,()->v.requireSealedRoute(f.f.index,f.targetRoute,staleTarget));
        var boat=new NbtCompound();boat.putString("id","minecraft:boat");boat.putUuid("UUID",UUID.randomUUID());position(boat,8.5,64,8.5);var passengers=new NbtList();passengers.add(f.target(f.current().seal().targetAfter(),f.plan.targetAfterImage()));boat.put("Passengers",passengers);
        var hidden=project(v,f.targetRoute,raw(boat));assertThrows(IllegalArgumentException.class,()->obligation.requireTerminal(f.f.index,hidden));
        assertArrayEquals(originalParent,f.f.scatter().seal().encode());assertArrayEquals(originalPickup,f.current().seal().encode());
    }
    void activeDeathNeverBecomesTerminalOrOrdinaryPresencePermission(){
        var f=new Fixture();finish(f);prepareDeath(f);var v=FoodScatterChildAuthorityProjection.freeze(f.f.index);assertFalse(v.terminalAbsent().contains(f.plan.targetUuid()));
        assertThrows(IllegalArgumentException.class,()->target(v,f).sealedDeath(f.f.index));assertThrows(IllegalArgumentException.class,()->target(v,f).requireCurrent(f.f.index,f.targetBirth,f.current().seal().targetAfter(),f.plan.targetAfterImage()));
        var actual=project(v,f.targetRoute,survivingChildren(f));assertThrows(IllegalArgumentException.class,()->v.requireSealedRoute(f.f.index,f.targetRoute,actual));
    }
    void terminalTargetRejectsForgedPickupAnchorAndKeepsOriginalDeathSealAcrossBoot(){
        var f=new Fixture();finish(f);var plan=prepareDeath(f);var seal=sealDeath(f,plan);var v=FoodScatterChildAuthorityProjection.freeze(f.f.index);var obligation=target(v,f);
        var forged=new FoodScatterChildAuthorityProjection.TargetObligation(f.plan.sourceUuid(),UUID.randomUUID(),f.targetBirth,f.current().seal().targetAfter());assertThrows(IllegalArgumentException.class,()->forged.sealedDeath(f.f.index));
        var oldAbsenceHash=seal.absenceHash();f.f.open();deathAbsence(f,plan,501);var reboot=FoodScatterChildAuthorityProjection.freeze(f.f.index);var terminal=target(reboot,f).sealedDeath(f.f.index);
        assertEquals(oldAbsenceHash,terminal.seal().absenceHash());assertNotEquals(oldAbsenceHash,terminal.latestAbsence().headHash());assertArrayEquals(seal.encode(),terminal.seal().encode());
        reboot.requireSealedRoute(f.f.index,f.targetRoute,project(reboot,f.targetRoute,survivingChildren(f)));assertThrows(IllegalArgumentException.class,()->v.requireIndex(f.f.index));
    }
    void activeScatterDelegationDoesNotPretendUnfinishedCancellationWasSaved(){
        var fixture=new Fixture();var f=new FoodSourceScatterTestChecks.F();f.prepared();f.put(FoodTransactionWal.Kind.SCATTER_RECONCILE,f.reconcile(Set.of(1,271)));
        var v=FoodScatterChildAuthorityProjection.freeze(f.index);assertTrue(v.terminalAbsent().isEmpty());
        var nodes=new ArrayList<NbtCompound>();for(int ordinal:List.of(1,271)){var c=f.plan.child(ordinal);var node=fixture.child(c);node.put(FoodScatterItemOrigin.TAG,c.provisionalOrigin().toNbt());node.remove(FoodEndpointReceipt.TAG);node.remove(FoodEndpointState.INVENTORY_TAG);nodes.add(node);}
        var actual=project(v,f.childRoute,raw(nodes.toArray(NbtCompound[]::new)));v.requireForeignScatterRoute(f.index,f.childRoute,actual,f.op);
        assertThrows(IllegalArgumentException.class,()->v.requireSealedRoute(f.index,f.childRoute,actual));assertThrows(IllegalArgumentException.class,()->v.requireForeignScatterRoute(f.index,f.childRoute,actual,UUID.randomUUID()));
        finish(fixture);var done=FoodScatterChildAuthorityProjection.freeze(fixture.f.index);var revived=project(done,fixture.targetRoute,fixture.raw(fixture.targetRoute,fixture.current().seal().targetAfter(),fixture.plan.targetAfterImage(),true));
        assertThrows(IllegalArgumentException.class,()->done.requireForeignScatterRoute(fixture.f.index,fixture.targetRoute,revived,fixture.f.op));
    }
}
