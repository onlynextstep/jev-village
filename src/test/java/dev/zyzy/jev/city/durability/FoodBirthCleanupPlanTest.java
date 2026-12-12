package dev.zyzy.jev.city.durability;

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
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class FoodBirthCleanupPlanTest {
    private void run(String name)throws Throwable{MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodBirthCleanupPlanTestChecks",name);}
    @Test void forcedPreparationReplaysCurrentImageWithoutChangingOriginalBirthOrReleasingAddress()throws Throwable{run("forcedPreparationReplaysCurrentImageWithoutChangingOriginalBirthOrReleasingAddress");}
    @Test void codecOwnsFullSlotsAndComponentsAndRejectsMalformedCanonicalPayload()throws Throwable{run("codecOwnsFullSlotsAndComponentsAndRejectsMalformedCanonicalPayload");}
    @Test void codecRejectsWrongSlotCountRouteDimensionAndRegistryItems()throws Throwable{run("codecRejectsWrongSlotCountRouteDimensionAndRegistryItems");}
    @Test void preparationRequiresExactCancelledBirthAndOriginalCancelOperation()throws Throwable{run("preparationRequiresExactCancelledBirthAndOriginalCancelOperation");}
    @Test void cleanupOperationCannotRepeatOrReuseAnyEarlierOperation()throws Throwable{run("cleanupOperationCannotRepeatOrReuseAnyEarlierOperation");}
    @Test void preparationRejectsWrongWalWatermarkAndEnvelopeIdentity()throws Throwable{run("preparationRejectsWrongWalWatermarkAndEnvelopeIdentity");}
    @Test void historicalOrFinancialRegistrationCannotPrepareCleanup()throws Throwable{run("historicalOrFinancialRegistrationCannotPrepareCleanup");}
}
class FoodBirthCleanupPlanTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();}
    private final UUID journal=UUID.randomUUID(),cancel=UUID.randomUUID();
    private final FoodEndpointReceipt.Identity identity=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,UUID.randomUUID(),"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),2,-60,0);
    private final FoodEndpointSaveWitness.Route route=new FoodEndpointSaveWitness.Route("minecraft:overworld","chunk",0,0);
    private FoodTransactionJournalIndex index=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal,List.of()),lookup);
    private final List<FoodTransactionWal.Frame> frames=new ArrayList<>();private FoodEndpointBirthRecord born;
    private FoodInventoryImage image(int count,String origin){var inventory=new SimpleInventory(27);var stack=new ItemStack(Items.CARROT,count);
        var data=new NbtCompound();data.putString("origin",origin);stack.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(data));inventory.setStack(6,stack);return FoodInventoryImage.capture(inventory,lookup);}
    private FoodTransactionWal.Frame frame(FoodTransactionWal.Kind kind,UUID operation,byte[] payload)throws Exception {
        var event=FoodTransactionWal.Event.capture(kind,operation,null,payload);long seq=index.sequence()+1;
        String body=seq+"|"+kind+"|"+operation+"|none|"+event.payload()+"|"+index.headHash();
        String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body.getBytes(StandardCharsets.US_ASCII)));
        return new FoodTransactionWal.Frame(seq,index.headHash(),hash,event);
    }
    private void append(FoodTransactionWal.Kind kind,UUID operation,byte[] payload)throws Exception {var f=frame(kind,operation,payload);index=index.acceptForced(f,lookup);frames.add(f);}
    private void reject(UUID operation,byte[] payload)throws Exception {var f=frame(FoodTransactionWal.Kind.BIRTH_CLEANUP_PREPARED,operation,payload);var before=index;
        assertThrows(IllegalArgumentException.class,()->index.acceptForced(f,lookup));assertSame(before,index);}
    private void setup(boolean abandon)throws Exception {
        append(FoodTransactionWal.Kind.OWNER_OPEN,UUID.randomUUID(),FoodTransactionJournalIndex.birthOwnerPayload());
        born=new FoodEndpointBirthRecord(FoodEndpointBirth.create(journal,identity,UUID.randomUUID(),index.sequence()+1),image(4,"original"));
        append(FoodTransactionWal.Kind.BIRTH,born.birth().operationId(),born.encode());
        if(abandon)append(FoodTransactionWal.Kind.BIRTH_ABANDONED,cancel,born.encode());
    }
    private FoodBirthCleanupPlan plan(UUID operation,UUID cancellation,long sequence){return new FoodBirthCleanupPlan(
        FoodBirthCancellation.create(born.birth(),cancellation,operation,sequence),image(2,"current"),route);}
    void forcedPreparationReplaysCurrentImageWithoutChangingOriginalBirthOrReleasingAddress()throws Exception {
        setup(true);var before=index;var plan=plan(UUID.randomUUID(),cancel,index.sequence()+1);
        append(FoodTransactionWal.Kind.BIRTH_CLEANUP_PREPARED,plan.marker().operationId(),plan.encode());
        UUID id=identity.endpointId();assertNull(before.cleanupPlan(id));assertEquals(plan.marker(),index.cleanupPlan(id).marker());
        assertArrayEquals(plan.image().bytes(),index.cleanupPlan(id).image().bytes());assertEquals(route,index.cleanupPlan(id).route());
        assertEquals(born.birth(),index.birth(id).birth());assertArrayEquals(born.image().bytes(),index.birth(id).image().bytes());
        assertTrue(index.birthAbandoned(id));assertEquals(cancel,index.birthAbandonmentOperation(id));assertNull(index.endpoint(id));
        assertTrue(index.transactions().isEmpty());assertTrue(index.knownHeads().isEmpty());assertFalse(index.birthHistorical(id));
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,index.validateBirthSnapshot(born.birth(),plan.image()));
        assertThrows(UnsupportedOperationException.class,()->index.cleanupPlans().clear());
        var replay=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal,frames),lookup);
        assertArrayEquals(plan.encode(),replay.cleanupPlan(id).encode());assertEquals(cancel,replay.birthAbandonmentOperation(id));
        var next=FoodEndpointReceipt.create(journal,identity,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,
            FoodEndpointReceipt.ZERO_HASH,plan.image().digest(),index.sequence()+1);
        var illegal=frame(FoodTransactionWal.Kind.ANCHOR,next.operationId(),new FoodEndpointAnchorRecord(next,plan.image(),born.birth()).encode());
        assertThrows(IllegalArgumentException.class,()->index.acceptForced(illegal,lookup));
    }
    void codecOwnsFullSlotsAndComponentsAndRejectsMalformedCanonicalPayload()throws Exception {
        setup(true);var plan=plan(UUID.randomUUID(),cancel,index.sequence()+1);var bytes=plan.encode();var decoded=FoodBirthCleanupPlan.decode(bytes,lookup);Arrays.fill(bytes,(byte)0);
        assertArrayEquals(plan.image().bytes(),decoded.image().bytes());assertEquals(27,decoded.image().size());
        var stacks=decoded.image().decodeStacks(lookup);assertTrue(stacks.get(0).isEmpty());assertEquals(2,stacks.get(6).getCount());
        assertEquals("current",stacks.get(6).get(DataComponentTypes.CUSTOM_DATA).copyNbt().getString("origin"));
        for(String key:List.of("schema","marker","image","route")){
            var n=FoodInventoryImage.readCanonical(plan.encode(),FoodTransactionWal.MAX_PAYLOAD_BYTES);n.remove(key);
            assertThrows(IllegalArgumentException.class,()->FoodBirthCleanupPlan.decode(FoodInventoryImage.canonicalBytes(n,FoodTransactionWal.MAX_PAYLOAD_BYTES),lookup));}
        var unknown=FoodInventoryImage.readCanonical(plan.encode(),FoodTransactionWal.MAX_PAYLOAD_BYTES);unknown.putString("extra","reject");
        assertThrows(IllegalArgumentException.class,()->FoodBirthCleanupPlan.decode(FoodInventoryImage.canonicalBytes(unknown,FoodTransactionWal.MAX_PAYLOAD_BYTES),lookup));
        var badType=FoodInventoryImage.readCanonical(plan.encode(),FoodTransactionWal.MAX_PAYLOAD_BYTES);badType.getCompound("route").putLong("chunkX",0);
        assertThrows(IllegalArgumentException.class,()->FoodBirthCleanupPlan.decode(FoodInventoryImage.canonicalBytes(badType,FoodTransactionWal.MAX_PAYLOAD_BYTES),lookup));
    }
    void codecRejectsWrongSlotCountRouteDimensionAndRegistryItems()throws Exception {
        setup(true);var plan=plan(UUID.randomUUID(),cancel,index.sequence()+1);
        assertThrows(IllegalArgumentException.class,()->new FoodBirthCleanupPlan(plan.marker(),FoodInventoryImage.capture(new SimpleInventory(8),lookup),route));
        assertThrows(IllegalArgumentException.class,()->new FoodBirthCleanupPlan(plan.marker(),plan.image(),new FoodEndpointSaveWitness.Route("minecraft:overworld","chunk",1,0)));
        assertThrows(IllegalArgumentException.class,()->new FoodBirthCleanupPlan(plan.marker(),plan.image(),new FoodEndpointSaveWitness.Route("minecraft:the_nether","chunk",0,0)));
        assertThrows(IllegalArgumentException.class,()->new FoodBirthCleanupPlan(plan.marker(),plan.image(),new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",0,0)));
        var rawImage=FoodInventoryImage.readCanonical(plan.image().bytes(),FoodInventoryImage.MAX_BYTES);rawImage.getList("slots",10).getCompound(6).getCompound("stack").putString("id","jev:missing_item");
        var n=FoodInventoryImage.readCanonical(plan.encode(),FoodTransactionWal.MAX_PAYLOAD_BYTES);n.putByteArray("image",FoodInventoryImage.canonicalBytes(rawImage,FoodInventoryImage.MAX_BYTES));
        assertThrows(IllegalArgumentException.class,()->FoodBirthCleanupPlan.decode(FoodInventoryImage.canonicalBytes(n,FoodTransactionWal.MAX_PAYLOAD_BYTES),lookup));
    }
    void preparationRequiresExactCancelledBirthAndOriginalCancelOperation()throws Exception {
        setup(false);var pending=plan(UUID.randomUUID(),cancel,index.sequence()+1);reject(pending.marker().operationId(),pending.encode());
        append(FoodTransactionWal.Kind.BIRTH_ABANDONED,cancel,born.encode());
        var wrong=plan(UUID.randomUUID(),UUID.randomUUID(),index.sequence()+1);reject(wrong.marker().operationId(),wrong.encode());
        var different=FoodEndpointBirth.create(journal,identity,UUID.randomUUID(),born.birth().requiredWalSequence());
        var foreign=new FoodBirthCleanupPlan(FoodBirthCancellation.create(different,cancel,UUID.randomUUID(),index.sequence()+1),image(2,"current"),route);
        reject(foreign.marker().operationId(),foreign.encode());assertTrue(index.cleanupPlans().isEmpty());
    }
    void cleanupOperationCannotRepeatOrReuseAnyEarlierOperation()throws Exception {
        setup(true);assertThrows(IllegalArgumentException.class,()->plan(cancel,cancel,index.sequence()+1));
        var prior=plan(frames.getFirst().event().transactionId(),cancel,index.sequence()+1);reject(prior.marker().operationId(),prior.encode());
        var valid=plan(UUID.randomUUID(),cancel,index.sequence()+1);append(FoodTransactionWal.Kind.BIRTH_CLEANUP_PREPARED,valid.marker().operationId(),valid.encode());
        reject(valid.marker().operationId(),valid.encode());var fresh=plan(UUID.randomUUID(),cancel,index.sequence()+1);reject(fresh.marker().operationId(),fresh.encode());
        assertArrayEquals(valid.encode(),index.cleanupPlan(identity.endpointId()).encode());
    }
    void preparationRejectsWrongWalWatermarkAndEnvelopeIdentity()throws Exception {
        setup(true);var wrong=plan(UUID.randomUUID(),cancel,index.sequence()+2);reject(wrong.marker().operationId(),wrong.encode());
        var valid=plan(UUID.randomUUID(),cancel,index.sequence()+1);reject(UUID.randomUUID(),valid.encode());
        var old=plan(UUID.randomUUID(),cancel,index.sequence());reject(old.marker().operationId(),old.encode());
    }
    void historicalOrFinancialRegistrationCannotPrepareCleanup()throws Exception {
        setup(false);append(FoodTransactionWal.Kind.BIRTH_RETIRED,UUID.randomUUID(),born.encode());
        var retired=plan(UUID.randomUUID(),cancel,index.sequence()+1);reject(retired.marker().operationId(),retired.encode());
        var anchor=FoodEndpointReceipt.create(journal,identity,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,born.image().digest(),index.sequence()+1);
        append(FoodTransactionWal.Kind.ANCHOR,anchor.operationId(),new FoodEndpointAnchorRecord(anchor,born.image(),born.birth()).encode());
        var financial=plan(UUID.randomUUID(),cancel,index.sequence()+1);reject(financial.marker().operationId(),financial.encode());
    }
}
