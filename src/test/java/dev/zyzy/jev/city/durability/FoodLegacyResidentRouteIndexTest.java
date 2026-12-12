package dev.zyzy.jev.city.durability;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtDouble;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodLegacyResidentRouteIndexTest {
    private void run(String method)throws Throwable{MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodLegacyResidentRouteIndexTestChecks",method);}
    @Test void originalSevenFramesMigrateRetireAndReplayWithoutBirth()throws Throwable{run("originalSevenFramesMigrateRetireAndReplayWithoutBirth");}
    @Test void subsequentFinanceKeepsOriginalLegacyProvenanceAndCausalLoadRules()throws Throwable{run("subsequentFinanceKeepsOriginalLegacyProvenanceAndCausalLoadRules");}
    @Test void changedOriginsUnknownReceiptsDuplicatesIncarnationsAndForeignKindsReject()throws Throwable{run("changedOriginsUnknownReceiptsDuplicatesIncarnationsAndForeignKindsReject");}
}

class FoodLegacyResidentRouteIndexTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();}
    private final UUID journal=UUID.randomUUID(),city=UUID.randomUUID(),session=UUID.randomUUID();
    private final FoodEndpointReceipt.Identity sourceId=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,city,"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),2,-60,0);
    private final FoodEndpointReceipt.Identity residentId=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,city,"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),0,-60,1);
    private final FoodEndpointSaveWitness.Route from=new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",0,0),to=new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",1,0);
    private final SimpleInventory source=new SimpleInventory(27),resident=new SimpleInventory(8);
    private final List<FoodTransactionWal.Frame> frames=new ArrayList<>();
    private FoodTransactionJournalIndex index=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal,List.of()),lookup);
    private FoodEndpointReceipt sourceReceipt,residentReceipt;
    private FoodLegacyResidentRouteOrigin origin;
    private FoodEndpointRouteHead routeHead;
    private FoodResidentMigrationPlan migration;
    private FoodResidentMigrationSaved saved;
    private FoodResidentMarkerRetirementPlan retirement;
    private FoodTransactionWal.Frame frame(FoodTransactionWal.Kind kind,UUID operation,byte[] bytes){
        var event=FoodTransactionWal.Event.capture(kind,operation,null,bytes);long sequence=index.sequence()+1;
        var body=sequence+"|"+kind+"|"+operation+"|none|"+event.payload()+"|"+index.headHash();
        return new FoodTransactionWal.Frame(sequence,index.headHash(),FoodResidentMigrationPlan.digest(body.getBytes(StandardCharsets.US_ASCII)),event);
    }
    private void append(FoodTransactionWal.Kind kind,UUID operation,byte[] bytes){var f=frame(kind,operation,bytes);index=index.acceptForced(f,lookup);frames.add(f);}
    private void reject(FoodTransactionWal.Kind kind,UUID operation,byte[] bytes){var before=index;var f=frame(kind,operation,bytes);assertThrows(IllegalArgumentException.class,()->index.acceptForced(f,lookup));assertSame(before,index);}
    private FoodInventoryImage image(SimpleInventory inventory){return FoodInventoryImage.capture(inventory,lookup);}
    private void install(SimpleInventory inventory,FoodInventoryImage image){var stacks=image.decodeStacks(lookup);for(int slot=0;slot<inventory.size();slot++)inventory.setStack(slot,stacks.get(slot).copy());}
    private FoodEndpointReceipt anchor(FoodEndpointReceipt.Identity identity,FoodInventoryImage image){return FoodEndpointReceipt.create(journal,identity,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,image.digest(),index.sequence()+1);}
    private void setup(){
        append(FoodTransactionWal.Kind.OWNER_OPEN,UUID.randomUUID(),new byte[0]);source.setStack(5,new ItemStack(Items.CARROT,5));resident.setStack(7,new ItemStack(Items.WHEAT_SEEDS,4));
        sourceReceipt=anchor(sourceId,image(source));append(FoodTransactionWal.Kind.ANCHOR,sourceReceipt.operationId(),new FoodEndpointAnchorRecord(sourceReceipt,image(source)).encode());
        residentReceipt=anchor(residentId,image(resident));append(FoodTransactionWal.Kind.ANCHOR,residentReceipt.operationId(),new FoodEndpointAnchorRecord(residentReceipt,image(resident)).encode());
        var pickup=FoodPickupRecord.plan(journal,UUID.randomUUID(),UUID.randomUUID(),sourceReceipt,residentReceipt,source,resident,1,"jev",71,lookup).orElseThrow();
        append(FoodTransactionWal.Kind.PREPARE,pickup.transactionId(),pickup.encode());var transition=FoodTransactionJournalIndex.Transition.applied(pickup,5);
        append(FoodTransactionWal.Kind.COMMIT,pickup.transactionId(),transition.encode());append(FoodTransactionWal.Kind.APPLIED,pickup.transactionId(),transition.encode());append(FoodTransactionWal.Kind.SEALED,pickup.transactionId(),transition.encode());
        sourceReceipt=transition.source();residentReceipt=transition.target();install(source,pickup.sourceAfterImage());install(resident,pickup.targetAfterImage());
        assertEquals(7,index.sequence());assertEquals(7,index.transaction(pickup.transactionId()).sealedSequence());assertFalse(index.birthRequired());
        assertNull(index.birth(residentId.endpointId()));assertEquals(5,residentReceipt.requiredWalSequence());
    }
    private FoodLegacyResidentRouteOrigin origin(FoodEndpointReceipt receipt,long sealed,UUID operation,long sequence,String manifest){
        return new FoodLegacyResidentRouteOrigin(receipt,from,image(resident),sealed,"a".repeat(64),"b".repeat(64),manifest,2,1,session,operation,sequence);
    }
    private FoodEndpointRouteHead head(FoodLegacyResidentRouteOrigin provenance){return new FoodEndpointRouteHead(null,provenance.receipt(),provenance.image(),residentId.endpointId(),from,1,provenance.operationId(),provenance.requiredWalSequence(),provenance);}
    private void bind(){origin=origin(residentReceipt,7,UUID.randomUUID(),8,"c".repeat(64));routeHead=head(origin);append(FoodTransactionWal.Kind.LEGACY_ROUTE_BOUND,routeHead.operationId(),routeHead.encode());
        append(FoodTransactionWal.Kind.OWNER_OPEN,UUID.randomUUID(),FoodTransactionJournalIndex.birthOwnerPayload());assertEquals(9,index.sequence());assertTrue(index.birthRequired());}
    private NbtCompound residentNbt(FoodEndpointReceipt receipt,FoodInventoryImage image,FoodEndpointSaveWitness.Route destination){
        var n=new NbtCompound();n.putString("id","minecraft:villager");n.putUuid("UUID",residentId.endpointId());var pos=new NbtList();pos.add(NbtDouble.of(destination.chunkX()*16+0.5));pos.add(NbtDouble.of(-60));pos.add(NbtDouble.of(destination.chunkZ()*16+1.5));n.put("Pos",pos);
        n.put(FoodEndpointReceipt.TAG,receipt.toNbt());n.putByteArray(FoodEndpointState.INVENTORY_TAG,image.bytes());var packed=new NbtList();
        for(var element:FoodInventoryImage.readCanonical(image.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10)){var slot=(NbtCompound)element;if(slot.contains("stack"))packed.add(slot.getCompound("stack").copy());}n.put("Inventory",packed);return n;
    }
    private FoodResidentMigrationSaved.SaveProof proof(FoodEndpointSaveWitness.Route route,String digest){return new FoodResidentMigrationSaved.SaveProof(session,UUID.randomUUID(),route,digest,digest,2,3);}
    private FoodResidentMigrationSeal.FenceProof fence(FoodEndpointSaveWitness.Route route){return new FoodResidentMigrationSeal.FenceProof(UUID.randomUUID(),UUID.randomUUID(),route,1,19);}
    private void migrate(){
        var operation=UUID.randomUUID();migration=new FoodResidentMigrationPlan(routeHead,null,residentReceipt,image(resident),residentId.endpointId(),from,to,2,operation,index.sequence()+1,FoodResidentMigrationPlan.canonicalResidentNbt(residentNbt(residentReceipt,image(resident),to)),origin);
        append(FoodTransactionWal.Kind.MIGRATION_PREPARED,operation,migration.encode());
        var absence=new FoodResidentMigrationSaved.AbsenceManifest(from,18,OrderedSaveAdmission.Kind.DELETION,0,"d".repeat(64),FoodEndpointSaveWitness.snapshotDigest(new byte[0]),Set.of(residentId.endpointId()));
        saved=new FoodResidentMigrationSaved(migration.headHash(),operation,proof(to,"e".repeat(64)),absence,index.sequence()+1);append(FoodTransactionWal.Kind.MIGRATION_DEST_SAVED,operation,saved.encode());
        routeHead=new FoodEndpointRouteHead(null,residentReceipt,image(resident),residentId.endpointId(),to,2,operation,index.sequence()+1,origin);
        var seal=new FoodResidentMigrationSeal(saved.headHash(),operation,saved.destination(),proof(from,absence.snapshotDigest()),fence(from),routeHead,index.sequence()+1);
        append(FoodTransactionWal.Kind.MIGRATION_SEALED,operation,seal.encode());
    }
    private void retire(){
        var operation=UUID.randomUUID();retirement=new FoodResidentMarkerRetirementPlan(routeHead,null,residentReceipt,image(resident),migration.marker(),operation,index.sequence()+1,origin);
        append(FoodTransactionWal.Kind.MIGRATION_MARKER_RETIRE_PREPARED,operation,retirement.encode());
        var seal=new FoodResidentMarkerRetirementSeal(retirement.headHash(),operation,proof(to,"f".repeat(64)),fence(to),index.sequence()+1);append(FoodTransactionWal.Kind.MIGRATION_MARKER_RETIRED,operation,seal.encode());
    }
    void originalSevenFramesMigrateRetireAndReplayWithoutBirth(){
        setup();var originalPrefix=List.copyOf(frames);bind();migrate();assertEquals(12,index.sequence());retire();assertEquals(14,index.sequence());
        var replay=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal,frames),lookup);assertArrayEquals(routeHead.encode(),replay.routeHead(residentId.endpointId()).encode());
        assertEquals(FoodTransactionJournalIndex.MigrationStage.SEALED,replay.migration(residentId.endpointId()).stage());assertTrue(replay.markerRetired(migration.marker()));assertEquals(origin,replay.routeHead(residentId.endpointId()).legacyOrigin());
        assertNull(replay.birth(residentId.endpointId()));assertTrue(replay.births().isEmpty());assertTrue(replay.birthHistory().isEmpty());assertEquals(residentReceipt,replay.endpoint(residentId.endpointId()).receipt());
        assertEquals(originalPrefix,frames.subList(0,7));assertEquals(1,image(resident).decodeStacks(lookup).stream().filter(s->s.isOf(Items.CARROT)).mapToInt(ItemStack::getCount).sum());
    }
    void subsequentFinanceKeepsOriginalLegacyProvenanceAndCausalLoadRules(){
        setup();bind();migrate();retire();var originalResident=residentReceipt;var originalSource=sourceReceipt;
        sourceReceipt=FoodEndpointReceipt.create(journal,sourceId,2,UUID.randomUUID(),UUID.randomUUID(),FoodEndpointReceipt.Phase.BASELINE,sourceReceipt.headHash(),image(source).digest(),index.sequence()+1);
        append(FoodTransactionWal.Kind.ANCHOR,sourceReceipt.operationId(),new FoodEndpointAnchorRecord(sourceReceipt,image(source)).encode());
        var residentBaseline=FoodEndpointReceipt.create(journal,residentId,2,UUID.randomUUID(),UUID.randomUUID(),FoodEndpointReceipt.Phase.BASELINE,residentReceipt.headHash(),image(resident).digest(),index.sequence()+1);
        append(FoodTransactionWal.Kind.ANCHOR,residentBaseline.operationId(),new FoodEndpointAnchorRecord(residentBaseline,image(resident)).encode());
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.EXACT_BEFORE,index.validateLoadSnapshot(originalResident,image(resident)));
        var pickup=FoodPickupRecord.plan(journal,UUID.randomUUID(),UUID.randomUUID(),sourceReceipt,residentBaseline,source,resident,1,"jev",71,lookup).orElseThrow();
        append(FoodTransactionWal.Kind.PREPARE,pickup.transactionId(),pickup.encode());assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,index.validateLoadSnapshot(originalResident,image(resident)));
        var transition=FoodTransactionJournalIndex.Transition.applied(pickup,index.sequence()+1);append(FoodTransactionWal.Kind.COMMIT,pickup.transactionId(),transition.encode());
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.EXACT_BEFORE,index.validateLoadSnapshot(residentBaseline,pickup.targetBeforeImage()));assertEquals(FoodTransactionJournalIndex.SnapshotMatch.EXACT_AFTER,index.validateLoadSnapshot(transition.target(),pickup.targetAfterImage()));
        append(FoodTransactionWal.Kind.APPLIED,pickup.transactionId(),transition.encode());append(FoodTransactionWal.Kind.SEALED,pickup.transactionId(),transition.encode());residentReceipt=transition.target();sourceReceipt=transition.source();install(source,pickup.sourceAfterImage());install(resident,pickup.targetAfterImage());
        assertEquals(20,index.sequence());assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,index.validateLoadSnapshot(originalResident,image(resident)));
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.HISTORICAL_SEALED,index.validateObsoleteRouteSnapshot(originalResident,image(resident)));
        assertEquals(origin,index.routeHead(residentId.endpointId()).legacyOrigin());assertEquals(originalResident,origin.receipt());assertEquals(originalResident,index.routeHead(residentId.endpointId()).receipt());assertNull(index.birth(residentId.endpointId()));
        var nextRoute=new FoodEndpointSaveWitness.Route(to.dimension(),"entities",2,0);var operation=UUID.randomUUID();
        var next=new FoodResidentMigrationPlan(routeHead,null,residentReceipt,image(resident),residentId.endpointId(),to,nextRoute,3,operation,21,FoodResidentMigrationPlan.canonicalResidentNbt(residentNbt(residentReceipt,image(resident),nextRoute)),origin);
        append(FoodTransactionWal.Kind.MIGRATION_PREPARED,operation,next.encode());assertEquals(origin,index.migration(residentId.endpointId()).plan().legacyOrigin());assertNotEquals(originalSource,sourceReceipt);
        assertEquals(index.headHash(),FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal,frames),lookup).headHash());
    }
    void changedOriginsUnknownReceiptsDuplicatesIncarnationsAndForeignKindsReject(){
        setup();var operation=UUID.randomUUID();var wrongSeal=origin(residentReceipt,6,operation,8,"c".repeat(64));reject(FoodTransactionWal.Kind.LEGACY_ROUTE_BOUND,operation,head(wrongSeal).encode());
        var unknown=FoodEndpointReceipt.create(journal,residentId,1,UUID.randomUUID(),UUID.randomUUID(),FoodEndpointReceipt.Phase.APPLIED,residentReceipt.parentHash(),residentReceipt.imageHash(),5);
        var unknownOrigin=origin(unknown,7,operation,8,"c".repeat(64));reject(FoodTransactionWal.Kind.LEGACY_ROUTE_BOUND,operation,head(unknownOrigin).encode());
        var otherId=new FoodEndpointReceipt.Identity(residentId.kind(),city,residentId.dimension(),residentId.endpointId(),UUID.randomUUID(),residentId.x(),residentId.y(),residentId.z());
        var otherReceipt=FoodEndpointReceipt.create(journal,otherId,1,UUID.randomUUID(),UUID.randomUUID(),FoodEndpointReceipt.Phase.APPLIED,residentReceipt.parentHash(),residentReceipt.imageHash(),5);
        var otherOrigin=origin(otherReceipt,7,operation,8,"c".repeat(64));reject(FoodTransactionWal.Kind.LEGACY_ROUTE_BOUND,operation,head(otherOrigin).encode());
        var proper=origin(residentReceipt,7,operation,8,"c".repeat(64));reject(FoodTransactionWal.Kind.ROUTE_BOUND,operation,head(proper).encode());bind();
        var duplicate=origin(residentReceipt,7,UUID.randomUUID(),10,"c".repeat(64));reject(FoodTransactionWal.Kind.LEGACY_ROUTE_BOUND,duplicate.operationId(),head(duplicate).encode());
        var changed=origin(residentReceipt,7,origin.operationId(),8,"f".repeat(64));var forgedSource=head(changed);var op=UUID.randomUUID();
        var plan=new FoodResidentMigrationPlan(forgedSource,null,residentReceipt,image(resident),residentId.endpointId(),from,to,2,op,10,FoodResidentMigrationPlan.canonicalResidentNbt(residentNbt(residentReceipt,image(resident),to)),changed);
        reject(FoodTransactionWal.Kind.MIGRATION_PREPARED,op,plan.encode());assertEquals(9,index.sequence());assertEquals(origin,index.routeHead(residentId.endpointId()).legacyOrigin());
    }
}
