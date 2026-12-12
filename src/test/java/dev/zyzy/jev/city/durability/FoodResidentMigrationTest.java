package dev.zyzy.jev.city.durability;

import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.*;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodResidentMigrationTest {
    private void run(String name)throws Throwable{MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodResidentMigrationTestChecks",name);}
    @Test void fullChainAtomicallyMovesRouteAndPreservesInventoryAndFinancialHistory()throws Throwable{run("fullChainAtomicallyMovesRouteAndPreservesInventoryAndFinancialHistory");}
    @Test void immutablePendingAndSealedReplaySurviveOwnerOpenWithoutAnotherMigration()throws Throwable{run("immutablePendingAndSealedReplaySurviveOwnerOpenWithoutAnotherMigration");}
    @Test void prepareRejectsUnknownSourceWrongEpochAndGlobalOperationReuse()throws Throwable{run("prepareRejectsUnknownSourceWrongEpochAndGlobalOperationReuse");}
    @Test void activeMigrationBlocksBaselineAndDuplicateIntent()throws Throwable{run("activeMigrationBlocksBaselineAndDuplicateIntent");}
    @Test void destinationManifestMustBindExactPlanSourceRootAndSequence()throws Throwable{run("destinationManifestMustBindExactPlanSourceRootAndSequence");}
    @Test void sealRequiresSavedManifestNegativeDigestAndExactNewHead()throws Throwable{run("sealRequiresSavedManifestNegativeDigestAndExactNewHead");}
    @Test void fullResidentCodecRejectsIdentityNativeMirrorAndPassengerCorruption()throws Throwable{run("fullResidentCodecRejectsIdentityNativeMirrorAndPassengerCorruption");}
    @Test void codecsOwnBytesAndRejectSchemaPrimitiveDigestAndTrailingCorruption()throws Throwable{run("codecsOwnBytesAndRejectSchemaPrimitiveDigestAndTrailingCorruption");}
    @Test void successiveEpochsPreserveBothMigrationOperationsAndCannotReuseOldSource()throws Throwable{run("successiveEpochsPreserveBothMigrationOperationsAndCannotReuseOldSource");}
    @Test void manifestReplacementRequiresDirectForcedParentAndRetainsOriginalHistory()throws Throwable{run("manifestReplacementRequiresDirectForcedParentAndRetainsOriginalHistory");}
    @Test void reloadedDestinationMayHaveNewNativeDigestButNegativeMustBindLatestManifest()throws Throwable{run("reloadedDestinationMayHaveNewNativeDigestButNegativeMustBindLatestManifest");}
}

class FoodResidentMigrationTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();}
    private final UUID journal=UUID.randomUUID(),city=UUID.randomUUID(),session=UUID.randomUUID();
    private final FoodEndpointReceipt.Identity srcId=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,city,"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),2,181,2);
    private final FoodEndpointReceipt.Identity id=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,city,"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),3,181,3);
    private final FoodEndpointSaveWitness.Route from=new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",0,0),to=new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",1,0);
    private FoodTransactionJournalIndex index=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal,List.of()),lookup);
    private final List<FoodTransactionWal.Frame> frames=new ArrayList<>();
    private FoodEndpointBirth birth;
    private FoodEndpointReceipt receipt;
    private FoodInventoryImage image;
    private FoodEndpointRouteHead source;
    private FoodResidentMigrationPlan plan;
    private FoodResidentMigrationSaved saved;
    private FoodTransactionWal.Frame frame(FoodTransactionWal.Kind kind,UUID op,byte[] bytes){var e=FoodTransactionWal.Event.capture(kind,op,null,bytes);long seq=index.sequence()+1;
        String body=seq+"|"+kind+"|"+op+"|none|"+e.payload()+"|"+index.headHash();return new FoodTransactionWal.Frame(seq,index.headHash(),FoodResidentMigrationPlan.digest(body.getBytes(StandardCharsets.US_ASCII)),e);}
    private void append(FoodTransactionWal.Kind kind,UUID op,byte[] bytes){var f=frame(kind,op,bytes);index=index.acceptForced(f,lookup);frames.add(f);}
    private void reject(FoodTransactionWal.Kind kind,UUID op,byte[] bytes){var before=index;var f=frame(kind,op,bytes);assertThrows(IllegalArgumentException.class,()->index.acceptForced(f,lookup));assertSame(before,index);}
    private FoodEndpointReceipt anchor(FoodEndpointReceipt.Identity identity,FoodInventoryImage inv){return FoodEndpointReceipt.create(journal,identity,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,inv.digest(),index.sequence()+1);}
    private void setup(){
        append(FoodTransactionWal.Kind.OWNER_OPEN,UUID.randomUUID(),FoodTransactionJournalIndex.birthOwnerPayload());
        var src=new SimpleInventory(27);var carrot=new ItemStack(Items.CARROT,7);var component=new NbtCompound();component.putString("farm","actual-component");carrot.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(component));src.setStack(5,carrot);
        var dst=new SimpleInventory(8);dst.setStack(7,new ItemStack(Items.WHEAT_SEEDS,4));
        var si=FoodInventoryImage.capture(src,lookup);var di=FoodInventoryImage.capture(dst,lookup);
        var sb=FoodEndpointBirth.create(journal,srcId,UUID.randomUUID(),2);append(FoodTransactionWal.Kind.BIRTH,sb.operationId(),new FoodEndpointBirthRecord(sb,si).encode());
        var sr=anchor(srcId,si);append(FoodTransactionWal.Kind.ANCHOR,sr.operationId(),new FoodEndpointAnchorRecord(sr,si,sb).encode());
        birth=FoodEndpointBirth.create(journal,id,UUID.randomUUID(),4);append(FoodTransactionWal.Kind.BIRTH,birth.operationId(),new FoodEndpointBirthRecord(birth,di).encode());
        var dr=anchor(id,di);append(FoodTransactionWal.Kind.ANCHOR,dr.operationId(),new FoodEndpointAnchorRecord(dr,di,birth).encode());
        var pickup=FoodPickupRecord.plan(journal,UUID.randomUUID(),UUID.randomUUID(),sr,dr,src,dst,2,"jev-test",71,lookup).orElseThrow();append(FoodTransactionWal.Kind.PREPARE,pickup.transactionId(),pickup.encode());
        var transition=FoodTransactionJournalIndex.Transition.applied(pickup,7);append(FoodTransactionWal.Kind.COMMIT,pickup.transactionId(),transition.encode());append(FoodTransactionWal.Kind.APPLIED,pickup.transactionId(),transition.encode());append(FoodTransactionWal.Kind.SEALED,pickup.transactionId(),transition.encode());receipt=transition.target();
        var stacks=pickup.targetAfterImage().decodeStacks(lookup);stacks.set(pickup.targetSlot(),stacks.get(pickup.targetSlot()).copyWithCount(1));image=FoodInventoryImage.fromStacks(stacks,lookup);
        source=new FoodEndpointRouteHead(birth,receipt,image,id.endpointId(),from,1,UUID.randomUUID(),10);append(FoodTransactionWal.Kind.ROUTE_BOUND,source.operationId(),source.encode());
        plan=plan(source,to,UUID.randomUUID(),index.sequence()+1);
    }
    private NbtCompound resident(FoodEndpointSaveWitness.Route route){var n=new NbtCompound();n.putString("id","minecraft:villager");n.putUuid("UUID",id.endpointId());
        var pos=new NbtList();pos.add(NbtDouble.of(route.chunkX()*16+3));pos.add(NbtDouble.of(181));pos.add(NbtDouble.of(route.chunkZ()*16+3));n.put("Pos",pos);
        n.put(FoodEndpointBirth.TAG,birth.toNbt());n.put(FoodEndpointReceipt.TAG,receipt.toNbt());n.putByteArray(FoodEndpointState.INVENTORY_TAG,image.bytes());
        var items=new NbtList();var slots=FoodInventoryImage.readCanonical(image.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10);
        for(int i=0;i<8;i++)if(slots.getCompound(i).contains("stack"))items.add(slots.getCompound(i).getCompound("stack").copy());n.put("Inventory",items);return n;}
    private FoodResidentMigrationPlan plan(FoodEndpointRouteHead old,FoodEndpointSaveWitness.Route dest,UUID op,long seq){return new FoodResidentMigrationPlan(old,birth,receipt,image,id.endpointId(),old.route(),dest,old.epoch()+1,op,seq,FoodResidentMigrationPlan.canonicalResidentNbt(resident(dest)));}
    private FoodResidentMigrationSaved.SaveProof proof(FoodEndpointSaveWitness.Route route,String digest){return new FoodResidentMigrationSaved.SaveProof(session,UUID.randomUUID(),route,digest,digest,3,4);}
    private FoodResidentMigrationSaved save(FoodResidentMigrationPlan p,long seq){return new FoodResidentMigrationSaved(p.headHash(),p.operationId(),proof(p.to(),"a".repeat(64)),new FoodResidentMigrationSaved.AbsenceManifest(p.from(),18,OrderedSaveAdmission.Kind.DELETION,0,"b".repeat(64),"c".repeat(64),Set.of(id.endpointId())),seq);}
    private void prepare(){append(FoodTransactionWal.Kind.MIGRATION_PREPARED,plan.operationId(),plan.encode());}
    private void destination(){saved=save(plan,index.sequence()+1);append(FoodTransactionWal.Kind.MIGRATION_DEST_SAVED,plan.operationId(),saved.encode());}
    private FoodResidentMigrationSeal seal(){long seq=index.sequence()+1;return new FoodResidentMigrationSeal(saved.headHash(),plan.operationId(),saved.destination(),proof(plan.from(),saved.absence().snapshotDigest()),new FoodResidentMigrationSeal.FenceProof(UUID.randomUUID(),UUID.randomUUID(),plan.from(),2,18),new FoodEndpointRouteHead(birth,receipt,image,id.endpointId(),plan.to(),plan.epoch(),plan.operationId(),seq),seq);}
    void fullChainAtomicallyMovesRouteAndPreservesInventoryAndFinancialHistory(){setup();var before=index;prepare();assertEquals(source.headHash(),index.routeHead(id.endpointId()).headHash());destination();assertEquals(source.headHash(),index.routeHead(id.endpointId()).headHash());var sealed=seal();append(FoodTransactionWal.Kind.MIGRATION_SEALED,plan.operationId(),sealed.encode());
        assertEquals(13,index.sequence());assertEquals(to,index.routeHead(id.endpointId()).route());assertEquals(2,index.routeHead(id.endpointId()).epoch());assertEquals(FoodTransactionJournalIndex.MigrationStage.SEALED,index.migration(id.endpointId()).stage());assertEquals(receipt,index.endpoint(id.endpointId()).receipt());assertArrayEquals(image.bytes(),index.routeHead(id.endpointId()).image().bytes());assertEquals(1,index.transactions().size());assertEquals(0,index.activeCount());assertEquals(from,before.routeHead(id.endpointId()).route());assertNull(before.migration(id.endpointId()));}
    void immutablePendingAndSealedReplaySurviveOwnerOpenWithoutAnotherMigration(){setup();prepare();destination();var pending=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal,frames),lookup);assertEquals(FoodTransactionJournalIndex.MigrationStage.DEST_SAVED,pending.migration(id.endpointId()).stage());append(FoodTransactionWal.Kind.OWNER_OPEN,UUID.randomUUID(),FoodTransactionJournalIndex.birthOwnerPayload());var sealed=seal();append(FoodTransactionWal.Kind.MIGRATION_SEALED,plan.operationId(),sealed.encode());var replay=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal,frames),lookup);assertEquals(index.headHash(),replay.headHash());assertEquals(2,replay.routeHead(id.endpointId()).epoch());assertThrows(UnsupportedOperationException.class,()->replay.migrationHistory().clear());assertEquals(1,replay.migrationHistory().size());assertEquals(from,pending.routeHead(id.endpointId()).route());}
    void prepareRejectsUnknownSourceWrongEpochAndGlobalOperationReuse(){setup();var foreignHead=new FoodEndpointRouteHead(birth,receipt,image,id.endpointId(),from,1,UUID.randomUUID(),10);var foreign=plan(foreignHead,to,UUID.randomUUID(),11);reject(FoodTransactionWal.Kind.MIGRATION_PREPARED,foreign.operationId(),foreign.encode());
        var reused=plan(source,to,frames.getFirst().event().transactionId(),11);reject(FoodTransactionWal.Kind.MIGRATION_PREPARED,reused.operationId(),reused.encode());
        assertThrows(IllegalArgumentException.class,()->new FoodResidentMigrationPlan(source,birth,receipt,image,id.endpointId(),from,to,3,UUID.randomUUID(),11,plan.residentNbt()));assertTrue(index.migrations().isEmpty());}
    void activeMigrationBlocksBaselineAndDuplicateIntent(){setup();prepare();var duplicate=plan(source,to,UUID.randomUUID(),12);reject(FoodTransactionWal.Kind.MIGRATION_PREPARED,duplicate.operationId(),duplicate.encode());var baseline=FoodEndpointReceipt.create(journal,id,receipt.revision()+1,UUID.randomUUID(),UUID.randomUUID(),FoodEndpointReceipt.Phase.BASELINE,receipt.headHash(),image.digest(),12);reject(FoodTransactionWal.Kind.ANCHOR,baseline.operationId(),new FoodEndpointAnchorRecord(baseline,image,birth).encode());assertTrue(index.migrationActive(id.endpointId()));assertEquals(receipt,index.endpoint(id.endpointId()).receipt());}
    void destinationManifestMustBindExactPlanSourceRootAndSequence(){setup();prepare();var good=save(plan,12);var wrong=new FoodResidentMigrationSaved("f".repeat(64),plan.operationId(),good.destination(),good.absence(),12);reject(FoodTransactionWal.Kind.MIGRATION_DEST_SAVED,plan.operationId(),wrong.encode());
        var m=good.absence();var excluded=new FoodResidentMigrationSaved.AbsenceManifest(m.route(),m.captureSequence(),m.kind(),m.byteLength(),m.admissionDigest(),m.snapshotDigest(),Set.of(UUID.randomUUID()));reject(FoodTransactionWal.Kind.MIGRATION_DEST_SAVED,plan.operationId(),new FoodResidentMigrationSaved(plan.headHash(),plan.operationId(),good.destination(),excluded,12).encode());reject(FoodTransactionWal.Kind.MIGRATION_DEST_SAVED,UUID.randomUUID(),good.encode());reject(FoodTransactionWal.Kind.MIGRATION_DEST_SAVED,plan.operationId(),save(plan,13).encode());assertEquals(FoodTransactionJournalIndex.MigrationStage.PREPARED,index.migration(id.endpointId()).stage());destination();reject(FoodTransactionWal.Kind.MIGRATION_DEST_SAVED,plan.operationId(),saved.encode());}
    void sealRequiresSavedManifestNegativeDigestAndExactNewHead(){setup();prepare();saved=save(plan,12);var premature=seal();reject(FoodTransactionWal.Kind.MIGRATION_SEALED,plan.operationId(),premature.encode());destination();var good=seal();var wrong=new FoodResidentMigrationSeal(good.savedHash(),good.operationId(),good.destination(),proof(from,"d".repeat(64)),good.fence(),good.currentRoute(),13);reject(FoodTransactionWal.Kind.MIGRATION_SEALED,plan.operationId(),wrong.encode());
        var stacks=image.decodeStacks(lookup);stacks.set(0,ItemStack.EMPTY);var changed=FoodInventoryImage.fromStacks(stacks,lookup);var head=new FoodEndpointRouteHead(birth,receipt,changed,id.endpointId(),to,2,plan.operationId(),13);reject(FoodTransactionWal.Kind.MIGRATION_SEALED,plan.operationId(),new FoodResidentMigrationSeal(good.savedHash(),good.operationId(),good.destination(),good.absence(),good.fence(),head,13).encode());append(FoodTransactionWal.Kind.MIGRATION_SEALED,plan.operationId(),good.encode());reject(FoodTransactionWal.Kind.MIGRATION_SEALED,plan.operationId(),good.encode());}
    void fullResidentCodecRejectsIdentityNativeMirrorAndPassengerCorruption(){setup();var n=resident(to);n.putUuid("UUID",UUID.randomUUID());assertThrows(IllegalArgumentException.class,()->new FoodResidentMigrationPlan(source,birth,receipt,image,id.endpointId(),from,to,2,UUID.randomUUID(),11,FoodResidentMigrationPlan.canonicalResidentNbt(n)));
        var passenger=resident(to);passenger.put("Passengers",new NbtList());assertThrows(IllegalArgumentException.class,()->new FoodResidentMigrationPlan(source,birth,receipt,image,id.endpointId(),from,to,2,UUID.randomUUID(),11,FoodResidentMigrationPlan.canonicalResidentNbt(passenger)));
        var nativeMismatch=resident(to);nativeMismatch.put("Inventory",new NbtList());var acceptedStructure=new FoodResidentMigrationPlan(source,birth,receipt,image,id.endpointId(),from,to,2,UUID.randomUUID(),11,FoodResidentMigrationPlan.canonicalResidentNbt(nativeMismatch));assertThrows(IllegalArgumentException.class,()->FoodResidentMigrationPlan.decode(acceptedStructure.encode(),lookup));assertEquals(plan.marker(),FoodResidentMigrationMarker.fromNbt(plan.marker().toNbt()));}
    void codecsOwnBytesAndRejectSchemaPrimitiveDigestAndTrailingCorruption(){setup();byte[] bytes=plan.residentNbt();Arrays.fill(bytes,(byte)0);assertEquals(plan.headHash(),FoodResidentMigrationPlan.decode(plan.encode(),lookup).headHash());var raw=FoodInventoryImage.readCanonical(plan.encode(),FoodTransactionWal.MAX_PAYLOAD_BYTES);raw.putInt("schema",2);byte[] wrongSchema=FoodInventoryImage.canonicalBytes(raw,FoodTransactionWal.MAX_PAYLOAD_BYTES);assertThrows(IllegalArgumentException.class,()->FoodResidentMigrationPlan.decode(wrongSchema,lookup));
        var marker=plan.marker().toNbt();marker.putInt("epoch",2);assertThrows(IllegalArgumentException.class,()->FoodResidentMigrationMarker.fromNbt(marker));raw=FoodInventoryImage.readCanonical(plan.encode(),FoodTransactionWal.MAX_PAYLOAD_BYTES);raw.putString("residentNbtHash","f".repeat(64));var tampered=FoodInventoryImage.canonicalBytes(raw,FoodTransactionWal.MAX_PAYLOAD_BYTES);assertThrows(IllegalArgumentException.class,()->FoodResidentMigrationPlan.decode(tampered,lookup));
        var saved=save(plan,12);assertEquals(saved,FoodResidentMigrationSaved.decode(saved.encode()));assertThrows(IllegalArgumentException.class,()->FoodResidentMigrationSaved.decode(Arrays.copyOf(saved.encode(),saved.encode().length+1)));var immutable=saved.absence().excludedUuids();assertThrows(UnsupportedOperationException.class,()->immutable.clear());}
    void successiveEpochsPreserveBothMigrationOperationsAndCannotReuseOldSource(){setup();prepare();destination();var first=seal();append(FoodTransactionWal.Kind.MIGRATION_SEALED,plan.operationId(),first.encode());var oldPlan=plan;var nextRoute=new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",2,0);
        var nextNbt=resident(nextRoute);nextNbt.put(FoodResidentMigrationMarker.TAG,oldPlan.marker().toNbt());var current=index.routeHead(id.endpointId());
        plan=new FoodResidentMigrationPlan(current,birth,receipt,image,id.endpointId(),current.route(),nextRoute,3,UUID.randomUUID(),14,FoodResidentMigrationPlan.canonicalResidentNbt(nextNbt));
        prepare();destination();var second=seal();append(FoodTransactionWal.Kind.MIGRATION_SEALED,plan.operationId(),second.encode());assertEquals(3,index.routeHead(id.endpointId()).epoch());assertEquals(2,index.migrationHistory().size());assertEquals(1,index.migrations().size());var stale=plan(source,to,UUID.randomUUID(),17);reject(FoodTransactionWal.Kind.MIGRATION_PREPARED,stale.operationId(),stale.encode());assertEquals(FoodTransactionJournalIndex.MigrationStage.SEALED,index.migrationHistory().get(oldPlan.operationId()).stage());}
    void manifestReplacementRequiresDirectForcedParentAndRetainsOriginalHistory(){setup();prepare();destination();var before=index;var original=saved;
        var freshAbsence=new FoodResidentMigrationSaved.AbsenceManifest(from,19,OrderedSaveAdmission.Kind.EMPTY_ENTITY_CHUNK,42,"d".repeat(64),"e".repeat(64),Set.of(id.endpointId()));
        var successor=new FoodResidentMigrationSaved(plan.headHash(),plan.operationId(),proof(to,"f".repeat(64)),freshAbsence,13,original.headHash());
        var fork=new FoodResidentMigrationSaved(plan.headHash(),plan.operationId(),successor.destination(),freshAbsence,13,FoodEndpointReceipt.ZERO_HASH);
        reject(FoodTransactionWal.Kind.MIGRATION_DEST_SAVED,plan.operationId(),fork.encode());append(FoodTransactionWal.Kind.MIGRATION_DEST_SAVED,plan.operationId(),successor.encode());saved=successor;
        assertEquals(2,index.migration(id.endpointId()).savedHistory().size());assertEquals(1,before.migration(id.endpointId()).savedHistory().size());
        assertEquals(original,index.migration(id.endpointId()).savedHistory().getFirst());assertEquals(original,before.migration(id.endpointId()).saved());
        assertThrows(UnsupportedOperationException.class,()->index.migration(id.endpointId()).savedHistory().clear());
        var replay=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal,frames),lookup);assertEquals(successor,replay.migration(id.endpointId()).saved());
        var stale=new FoodResidentMigrationSaved(plan.headHash(),plan.operationId(),successor.destination(),freshAbsence,14,original.headHash());reject(FoodTransactionWal.Kind.MIGRATION_DEST_SAVED,plan.operationId(),stale.encode());
        var oldSeal=seal();var wrong=new FoodResidentMigrationSeal(original.headHash(),plan.operationId(),oldSeal.destination(),oldSeal.absence(),oldSeal.fence(),oldSeal.currentRoute(),14);reject(FoodTransactionWal.Kind.MIGRATION_SEALED,plan.operationId(),wrong.encode());
        append(FoodTransactionWal.Kind.MIGRATION_SEALED,plan.operationId(),oldSeal.encode());assertEquals(2,index.migration(id.endpointId()).savedHistory().size());}
    void reloadedDestinationMayHaveNewNativeDigestButNegativeMustBindLatestManifest(){setup();prepare();destination();var original=saved;append(FoodTransactionWal.Kind.OWNER_OPEN,UUID.randomUUID(),FoodTransactionJournalIndex.birthOwnerPayload());
        UUID newSession=UUID.randomUUID();var positive=new FoodResidentMigrationSaved.SaveProof(newSession,UUID.randomUUID(),to,"d".repeat(64),"d".repeat(64),5,7);
        var negative=new FoodResidentMigrationSaved.SaveProof(newSession,UUID.randomUUID(),from,saved.absence().snapshotDigest(),saved.absence().snapshotDigest(),6,7);
        var fence=new FoodResidentMigrationSeal.FenceProof(UUID.randomUUID(),UUID.randomUUID(),from,1,22);
        var head=new FoodEndpointRouteHead(birth,receipt,image,id.endpointId(),to,2,plan.operationId(),14);
        var wrongNegative=new FoodResidentMigrationSaved.SaveProof(newSession,UUID.randomUUID(),from,"e".repeat(64),"e".repeat(64),6,7);
        reject(FoodTransactionWal.Kind.MIGRATION_SEALED,plan.operationId(),new FoodResidentMigrationSeal(saved.headHash(),plan.operationId(),positive,wrongNegative,fence,head,14).encode());
        var seal=new FoodResidentMigrationSeal(saved.headHash(),plan.operationId(),positive,negative,fence,head,14);append(FoodTransactionWal.Kind.MIGRATION_SEALED,plan.operationId(),seal.encode());
        assertEquals(original,index.migration(id.endpointId()).saved());assertEquals(session,original.destination().ownerSession());assertEquals(newSession,index.migration(id.endpointId()).seal().destination().ownerSession());
        assertNotEquals(original.destination().snapshotDigest(),seal.destination().snapshotDigest());assertEquals(to,index.routeHead(id.endpointId()).route());}
}
