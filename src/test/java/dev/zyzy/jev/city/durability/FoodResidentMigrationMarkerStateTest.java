package dev.zyzy.jev.city.durability;

import java.util.UUID;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodResidentMigrationMarkerStateTest {
    private void run(String method)throws Throwable{MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodResidentMigrationMarkerStateTestChecks",method);}
    @Test void legacyInstallationChecksRealNativeStateWithoutManufacturingBirth()throws Throwable{run("legacyInstallationChecksRealNativeStateWithoutManufacturingBirth");}
    @Test void freshInstallationStillRequiresExactOriginalBirth()throws Throwable{run("freshInstallationStillRequiresExactOriginalBirth");}
    @Test void mixedBirthCancellationAndMalformedEvidenceRejectAndRemainPreserved()throws Throwable{run("mixedBirthCancellationAndMalformedEvidenceRejectAndRemainPreserved");}
    @Test void wrongReceiptJournalIncarnationRootAndInventoryStateReject()throws Throwable{run("wrongReceiptJournalIncarnationRootAndInventoryStateReject");}
}

class FoodResidentMigrationMarkerStateTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();}
    private final UUID journal=UUID.randomUUID();
    private final FoodEndpointReceipt.Identity identity=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,UUID.randomUUID(),"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),0,-60,1);
    private final FoodEndpointBirth birth=FoodEndpointBirth.create(journal,identity,UUID.randomUUID(),2);
    private FoodInventoryImage image(){var inventory=new SimpleInventory(8);inventory.setStack(2,new ItemStack(Items.CARROT,1));inventory.setStack(7,new ItemStack(Items.WHEAT_SEEDS,4));return FoodInventoryImage.capture(inventory,lookup);}
    private FoodEndpointReceipt receipt(){return FoodEndpointReceipt.create(journal,identity,1,UUID.randomUUID(),UUID.randomUUID(),FoodEndpointReceipt.Phase.APPLIED,"d".repeat(64),image().digest(),5);}
    private FoodResidentMigrationMarker legacy(FoodEndpointReceipt receipt){
        var origin=new FoodLegacyResidentRouteOrigin(receipt,new FoodEndpointSaveWitness.Route(identity.dimension(),"entities",0,0),image(),7,"a".repeat(64),"b".repeat(64),"c".repeat(64),1,1,UUID.randomUUID(),UUID.randomUUID(),9);
        return new FoodResidentMigrationMarker(null,receipt,identity.endpointId(),UUID.randomUUID(),2,"e".repeat(64),origin);
    }
    private FoodEndpointState state(FoodEndpointReceipt receipt){
        var state=FoodEndpointState.fromNbt(receipt.toNbt());var mirror=new NbtCompound();mirror.putByteArray("slots",image().bytes());state.readInventoryMirror(mirror.get("slots"));return state;
    }
    private void rejectPreserved(FoodResidentMigrationMarker marker,FoodEndpointState state,UUID root){
        NbtElement receipt=state.toNbt(),born=state.birthNbtForSave(),cancel=state.cancellationNbtForSave();String diagnostic=state.diagnostic();boolean writable=state.writable();var markerTag=marker.toNbt();
        assertThrows(IllegalStateException.class,()->marker.requireNativeState(state,root));
        assertEquals(receipt,state.toNbt());assertEquals(born,state.birthNbtForSave());assertEquals(cancel,state.cancellationNbtForSave());assertEquals(diagnostic,state.diagnostic());assertEquals(writable,state.writable());assertEquals(markerTag,marker.toNbt());
    }
    void legacyInstallationChecksRealNativeStateWithoutManufacturingBirth(){
        var receipt=receipt();var marker=legacy(receipt);var nativeState=state(receipt);assertTrue(nativeState.writable());var before=nativeState.toNbt();var markerBefore=marker.toNbt();
        marker.requireNativeState(nativeState,identity.endpointId());assertEquals(before,nativeState.toNbt());assertNull(nativeState.birth());assertFalse(nativeState.hasBirthEvidence());assertFalse(nativeState.hasCancellationEvidence());assertEquals(markerBefore,marker.toNbt());
        assertEquals(marker,FoodResidentMigrationMarker.fromNbt(markerBefore));
        // The guard grants no WAL proof and does not install the marker or change any inventory.
    }
    void freshInstallationStillRequiresExactOriginalBirth(){
        var receipt=receipt();var marker=new FoodResidentMigrationMarker(birth,receipt,identity.endpointId(),UUID.randomUUID(),2,"e".repeat(64));var nativeState=state(receipt);nativeState.readBirth(birth.toNbt());
        assertTrue(nativeState.writable());var before=nativeState.birthNbtForSave();marker.requireNativeState(nativeState,identity.endpointId());assertEquals(before,nativeState.birthNbtForSave());assertEquals(receipt,nativeState.receipt());
        rejectPreserved(marker,state(receipt),identity.endpointId());var changed=state(receipt);changed.readBirth(FoodEndpointBirth.create(journal,identity,UUID.randomUUID(),2).toNbt());rejectPreserved(marker,changed,identity.endpointId());
    }
    void mixedBirthCancellationAndMalformedEvidenceRejectAndRemainPreserved(){
        var receipt=receipt();var marker=legacy(receipt);var mixed=state(receipt);mixed.readBirth(birth.toNbt());assertTrue(mixed.writable());rejectPreserved(marker,mixed,identity.endpointId());
        var malformedTag=new NbtCompound();malformedTag.putString("bad","preserve");var malformed=state(receipt);malformed.readBirth(malformedTag);assertTrue(malformed.hasBirthEvidence());rejectPreserved(marker,malformed,identity.endpointId());
        var cancelled=state(receipt);cancelled.readCancellation(FoodBirthCancellation.create(birth,UUID.randomUUID(),UUID.randomUUID(),8).toNbt());assertTrue(cancelled.hasCancellationEvidence());rejectPreserved(marker,cancelled,identity.endpointId());
        var badCancellation=state(receipt);badCancellation.readCancellation(malformedTag);assertTrue(badCancellation.hasCancellationEvidence());rejectPreserved(marker,badCancellation,identity.endpointId());
        var invalidReceipt=FoodEndpointState.fromNbt(malformedTag);rejectPreserved(marker,invalidReceipt,identity.endpointId());
    }
    void wrongReceiptJournalIncarnationRootAndInventoryStateReject(){
        var receipt=receipt();var marker=legacy(receipt);rejectPreserved(marker,state(receipt),UUID.randomUUID());
        var changed=FoodEndpointReceipt.create(journal,identity,2,UUID.randomUUID(),UUID.randomUUID(),FoodEndpointReceipt.Phase.APPLIED,receipt.headHash(),image().digest(),12);rejectPreserved(marker,state(changed),identity.endpointId());
        var foreign=FoodEndpointReceipt.create(UUID.randomUUID(),identity,1,receipt.operationId(),receipt.transactionId(),receipt.phase(),receipt.parentHash(),receipt.imageHash(),5);rejectPreserved(marker,state(foreign),identity.endpointId());
        var otherId=new FoodEndpointReceipt.Identity(identity.kind(),identity.cityId(),identity.dimension(),identity.endpointId(),UUID.randomUUID(),identity.x(),identity.y(),identity.z());
        var replacement=FoodEndpointReceipt.create(journal,otherId,1,receipt.operationId(),receipt.transactionId(),receipt.phase(),receipt.parentHash(),receipt.imageHash(),5);rejectPreserved(marker,state(replacement),identity.endpointId());
        var inventoryInvalid=state(receipt);inventoryInvalid.readInventoryMirror(new NbtCompound());assertFalse(inventoryInvalid.writable());rejectPreserved(marker,inventoryInvalid,identity.endpointId());
        assertThrows(IllegalStateException.class,()->marker.requireNativeState(null,identity.endpointId()));
    }
}
