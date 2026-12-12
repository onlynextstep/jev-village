package dev.zyzy.jev.city.durability;

import java.util.*;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.*;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodActiveResidentDeathLoadSelectionTest {
    private void run(String method) throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodActiveResidentDeathLoadSelectionTestChecks", method); }
    @Test void deathCallbackAloneHasNoAuthorityToFilterAnUnboundResident() throws Throwable { run("deathCallbackAloneHasNoAuthorityToFilterAnUnboundResident"); }
    @Test void forcedFirstClaimDeathSuppressesOriginalAnchorWithoutRewritingInput() throws Throwable { run("forcedFirstClaimDeathSuppressesOriginalAnchorWithoutRewritingInput"); }
    @Test void committedKnownBeforeAndAfterCopiesAreBothSuppressedWithoutCargoBackfill() throws Throwable { run("committedKnownBeforeAndAfterCopiesAreBothSuppressedWithoutCargoBackfill"); }
    @Test void appliedOldNativeBeforeIsSuppressedRatherThanReceivingHistoricalFood() throws Throwable { run("appliedOldNativeBeforeIsSuppressedRatherThanReceivingHistoricalFood"); }
    @Test void foreignJournalIncarnationBirthAndUnknownFinancialHeadReject() throws Throwable { run("foreignJournalIncarnationBirthAndUnknownFinancialHeadReject"); }
    @Test void forgedUuidAndManagedPassengerRejectEvenWithoutAnyRouteHead() throws Throwable { run("forgedUuidAndManagedPassengerRejectEvenWithoutAnyRouteHead"); }
    @Test void nativeMirrorAndPackedInventoryMismatchRejectWithoutMutation() throws Throwable { run("nativeMirrorAndPackedInventoryMismatchRejectWithoutMutation"); }
    @Test void suppressionKeepsUnrelatedResidentPassengerTreeAndChunkFieldsExact() throws Throwable { run("suppressionKeepsUnrelatedResidentPassengerTreeAndChunkFieldsExact"); }
}

class FoodActiveResidentDeathLoadSelectionTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries() { SharedConstants.createGameVersion(); Bootstrap.initialize(); lookup = BuiltinRegistries.createWrapperLookup(); }
    private NbtCompound select(FoodActiveResidentDeathTestFixture f, NbtCompound raw) {
        return FoodResidentRouteLoadSelection.select(f.targetRoute, Optional.of(raw), Map.of(), f.index).orElseThrow();
    }
    private void suppress(FoodActiveResidentDeathTestFixture f, NbtCompound root) {
        var raw=f.entityChunk(root); byte[] before=f.canonical(raw); var result=select(f,raw);
        assertTrue(result.getList("Entities",10).isEmpty()); assertArrayEquals(before,f.canonical(raw));
        assertNull(f.index.routeHead(f.targetId.endpointId())); assertFalse(raw.getList("Entities",10).getCompound(0).contains("activeParent"));
    }
    private void reject(FoodActiveResidentDeathTestFixture f,NbtCompound raw) {
        byte[] before=f.canonical(raw); var copy=raw.copy(); assertThrows(IllegalArgumentException.class,()->select(f,raw));
        assertEquals(copy,raw); assertArrayEquals(before,f.canonical(raw));
    }
    void deathCallbackAloneHasNoAuthorityToFilterAnUnboundResident() {
        var f=new FoodActiveResidentDeathTestFixture(lookup,1); var p=f.plan(f.sourceBefore,f.sourceBeforeImage,f.targetBefore,f.targetBeforeImage);
        assertEquals(0,p.residentSnapshot().getFloat("Health")); assertNull(f.index.death(f.targetId.endpointId()));
        var raw=f.entityChunk(f.resident(f.targetBefore,f.targetBeforeImage,20)); var result=select(f,raw);
        assertEquals(raw,result); assertNotSame(raw,result); assertEquals(1,result.getList("Entities",10).size());
    }
    void forcedFirstClaimDeathSuppressesOriginalAnchorWithoutRewritingInput() {
        var f=new FoodActiveResidentDeathTestFixture(lookup,1); f.prepareDeath(f.sourceBefore,f.sourceBeforeImage,f.targetBefore,f.targetBeforeImage);
        suppress(f,f.resident(f.targetBefore,f.targetBeforeImage,20));
        assertEquals(f.death.destroyed(),f.index.endpoint(f.targetId.endpointId()).receipt());
        assertEquals(1,f.count(f.death.currentImage(),net.minecraft.item.Items.CARROT));
    }
    void committedKnownBeforeAndAfterCopiesAreBothSuppressedWithoutCargoBackfill() {
        var f=new FoodActiveResidentDeathTestFixture(lookup,1); f.commit(); f.prepareDeath(f.committed.source(),f.parent.sourceAfterImage(),f.targetBefore,f.targetBeforeImage);
        suppress(f,f.resident(f.targetBefore,f.targetBeforeImage,20));
        suppress(f,f.resident(f.committed.target(),f.parent.targetAfterImage(),20));
        assertEquals(FoodActiveResidentDeathContext.Outcome.RETURN_UNDELIVERED,f.death.activeParent().outcome());
        assertArrayEquals(f.targetBeforeImage.bytes(),f.death.currentImage().bytes());
    }
    void appliedOldNativeBeforeIsSuppressedRatherThanReceivingHistoricalFood() {
        var f=new FoodActiveResidentDeathTestFixture(lookup,1); f.applied(); f.prepareDeath(f.committed.source(),f.parent.sourceAfterImage(),f.targetBefore,f.targetBeforeImage);
        suppress(f,f.resident(f.targetBefore,f.targetBeforeImage,20));
        assertEquals(2,f.death.activeParent().unreplayedDestroyedQuantity()); assertEquals(1,f.count(f.death.currentImage(),net.minecraft.item.Items.CARROT));
        assertEquals(3,f.count(f.parent.targetAfterImage(),net.minecraft.item.Items.CARROT));
    }
    void foreignJournalIncarnationBirthAndUnknownFinancialHeadReject() {
        var f=new FoodActiveResidentDeathTestFixture(lookup,1); f.prepareDeath(f.sourceBefore,f.sourceBeforeImage,f.targetBefore,f.targetBeforeImage);
        var id=f.targetId; var foreignId=new FoodEndpointReceipt.Identity(id.kind(),id.cityId(),id.dimension(),id.endpointId(),UUID.randomUUID(),id.x(),id.y(),id.z());
        var wrongJournal=FoodEndpointReceipt.create(UUID.randomUUID(),id,f.targetBefore.revision(),f.targetBefore.operationId(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,f.targetBeforeImage.digest(),f.targetBefore.requiredWalSequence());
        var wrongIncarnation=FoodEndpointReceipt.create(f.journal,foreignId,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,f.targetBeforeImage.digest(),5);
        var unknown=FoodEndpointReceipt.create(f.journal,id,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,f.targetBeforeImage.digest(),5);
        for(var r:List.of(wrongJournal,wrongIncarnation,unknown))reject(f,f.entityChunk(f.resident(r,f.targetBeforeImage,20)));
        var wrongBorn=f.resident(f.targetBefore,f.targetBeforeImage,20);wrongBorn.put(FoodEndpointBirth.TAG,FoodEndpointBirth.create(f.journal,id,UUID.randomUUID(),4).toNbt());reject(f,f.entityChunk(wrongBorn));
    }
    void forgedUuidAndManagedPassengerRejectEvenWithoutAnyRouteHead() {
        var f=new FoodActiveResidentDeathTestFixture(lookup,1); f.prepareDeath(f.sourceBefore,f.sourceBeforeImage,f.targetBefore,f.targetBeforeImage);
        var forged=f.resident(f.targetBefore,f.targetBeforeImage,20);forged.putUuid("UUID",UUID.randomUUID());reject(f,f.entityChunk(forged));
        var cow=new NbtCompound();cow.putString("id","minecraft:cow");cow.putUuid("UUID",UUID.randomUUID());var riders=new NbtList();riders.add(f.resident(f.targetBefore,f.targetBeforeImage,20));cow.put("Passengers",riders);
        reject(f,f.entityChunk(null,cow));
        var root=f.resident(f.targetBefore,f.targetBeforeImage,20);var passenger=new NbtCompound();passenger.putString("id","minecraft:pig");passenger.putUuid("UUID",UUID.randomUUID());var list=new NbtList();list.add(passenger);root.put("Passengers",list);reject(f,f.entityChunk(root));
    }
    void nativeMirrorAndPackedInventoryMismatchRejectWithoutMutation() {
        var f=new FoodActiveResidentDeathTestFixture(lookup,1); f.prepareDeath(f.sourceBefore,f.sourceBeforeImage,f.targetBefore,f.targetBeforeImage);
        var badMirror=f.resident(f.targetBefore,f.targetBeforeImage,20);badMirror.putByteArray(FoodEndpointState.INVENTORY_TAG,f.parent.targetAfterImage().bytes());reject(f,f.entityChunk(badMirror));
        var badNative=f.resident(f.targetBefore,f.targetBeforeImage,20);badNative.put("Inventory",new NbtList());reject(f,f.entityChunk(badNative));
    }
    void suppressionKeepsUnrelatedResidentPassengerTreeAndChunkFieldsExact() {
        var f=new FoodActiveResidentDeathTestFixture(lookup,1); f.prepareDeath(f.sourceBefore,f.sourceBeforeImage,f.targetBefore,f.targetBeforeImage);
        var unrelated=new NbtCompound();unrelated.putString("id","minecraft:villager");unrelated.putUuid("UUID",UUID.randomUUID()); unrelated.putFloat("Health",20);
        var passenger=new NbtCompound();passenger.putString("id","minecraft:chicken");passenger.putUuid("UUID",UUID.randomUUID());var tree=new NbtList();tree.add(passenger);unrelated.put("Passengers",tree);
        var raw=f.entityChunk(f.resident(f.targetBefore,f.targetBeforeImage,20),unrelated);raw.putInt("DataVersion",3955);raw.putString("arbitrary","keep");byte[] before=f.canonical(raw);
        var result=select(f,raw);assertEquals(1,result.getList("Entities",10).size());assertEquals(unrelated,result.getList("Entities",10).getCompound(0));
        assertEquals(3955,result.getInt("DataVersion"));assertEquals("keep",result.getString("arbitrary"));assertArrayEquals(before,f.canonical(raw));
    }
}
