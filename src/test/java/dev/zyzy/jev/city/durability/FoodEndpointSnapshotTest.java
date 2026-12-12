package dev.zyzy.jev.city.durability;

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.registry.*;
import org.junit.jupiter.api.*;
import java.io.IOException;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class FoodEndpointSnapshotTest {
    @Test void unrelatedDimensionsCanSaveButOverworldFinancialReceiptCannotCrossDimension() throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodEndpointSnapshotTestChecks", "unrelatedDimensionsCanSaveButOverworldFinancialReceiptCannotCrossDimension"); }
    @Test void sparseResidentNativeCompressionMatchesEveryPersistentStackInOriginalOrder() throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodEndpointSnapshotTestChecks", "sparseResidentNativeCompressionMatchesEveryPersistentStackInOriginalOrder"); }
    @Test void passengersAreProjectedByVehicleSaveRouteDespiteTheirOwnPositionInAnotherChunk() throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodEndpointSnapshotTestChecks", "passengersAreProjectedByVehicleSaveRouteDespiteTheirOwnPositionInAnotherChunk"); }
    @Test void duplicateUuidAndMalformedPassengersOrNonfinitePositionCannotBecomeNegativeEvidence() throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodEndpointSnapshotTestChecks", "duplicateUuidAndMalformedPassengersOrNonfinitePositionCannotBecomeNegativeEvidence"); }
    @Test void mismatchedNativeQuantityComponentsReceiptIdentityOrMirrorTypeRejectEntireCapture() throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodEndpointSnapshotTestChecks", "mismatchedNativeQuantityComponentsReceiptIdentityOrMirrorTypeRejectEntireCapture"); }
    @Test void barrelSlotsAreExactAndDuplicateOutOfRangeLootOrWrongActualRouteAreRejected() throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodEndpointSnapshotTestChecks", "barrelSlotsAreExactAndDuplicateOutOfRangeLootOrWrongActualRouteAreRejected"); }
    @Test void deletionAndEmptyChunkAreExplicitAndMalformedPayloadCannotSilentlyBecomeEmpty() throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodEndpointSnapshotTestChecks", "deletionAndEmptyChunkAreExplicitAndMalformedPayloadCannotSilentlyBecomeEmpty"); }
    @Test void barrelMirrorSupportsTwentySevenSlotsButNeverReordersMismatchedNativeSlotsOrRepairsUnknownTag() throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodEndpointSnapshotTestChecks", "barrelMirrorSupportsTwentySevenSlotsButNeverReordersMismatchedNativeSlotsOrRepairsUnknownTag"); }
    @Test void birthOnlyAndSameScopeDualTagAreProjectedWithOneNativeInventory() throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodEndpointSnapshotTestChecks", "birthOnlyAndSameScopeDualTagAreProjectedWithOneNativeInventory"); }
    @Test void birthIdentityJournalMalformedTagAndDuplicateEndpointsRejectEntireCapture() throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodEndpointSnapshotTestChecks", "birthIdentityJournalMalformedTagAndDuplicateEndpointsRejectEntireCapture"); }
    @Test void birthOnlyRestoreUsesExactBarrelSlotsAndResidentContentMultiset() throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodEndpointSnapshotTestChecks", "birthOnlyRestoreUsesExactBarrelSlotsAndResidentContentMultiset"); }
}

class FoodEndpointSnapshotTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();}
    private final UUID journal=UUID.randomUUID(),city=UUID.randomUUID();
    private FoodInventoryImage image(int size){var inventory=new SimpleInventory(size);inventory.setStack(2,new ItemStack(Items.CARROT,3));
        inventory.setStack(size-1,new ItemStack(Items.WHEAT_SEEDS,5));return FoodInventoryImage.capture(inventory,lookup);}
    private FoodEndpointReceipt receipt(FoodEndpointReceipt.Kind kind,UUID id,FoodInventoryImage image){return FoodEndpointReceipt.create(journal,
        new FoodEndpointReceipt.Identity(kind,city,"minecraft:overworld",id,UUID.randomUUID(),5,80,3),0,UUID.randomUUID(),null,
        FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,image.digest(),1);}
    private NbtCompound entity(String id,UUID uuid,double x){var n=new NbtCompound();n.putString("id",id);n.putUuid("UUID",uuid);
        var pos=new NbtList();pos.add(NbtDouble.of(x));pos.add(NbtDouble.of(80));pos.add(NbtDouble.of(3));n.put("Pos",pos);return n;}
    private NbtList nativeItems(FoodInventoryImage image,boolean slots){var result=new NbtList();
        var mirrors=FoodInventoryImage.readCanonical(image.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10);
        for(int i=0;i<image.size();i++)if(mirrors.getCompound(i).contains("stack")){
            var stack=mirrors.getCompound(i).getCompound("stack").copy();if(slots)stack.putByte("Slot",(byte)i);result.add(stack);
        }return result;}
    private NbtCompound resident(UUID uuid){var image=image(8);var n=entity("minecraft:villager",uuid,5);
        n.put(FoodEndpointReceipt.TAG,receipt(FoodEndpointReceipt.Kind.RESIDENT,uuid,image).toNbt());
        n.putByteArray(FoodEndpointState.INVENTORY_TAG,image.bytes());n.put("Inventory",nativeItems(image,false));return n;}
    private NbtCompound entityRoot(NbtCompound... entries){var root=new NbtCompound();root.putIntArray("Position",new int[]{0,0});
        var list=new NbtList();for(var entry:entries)list.add(entry);root.put("Entities",list);return root;}
    private NbtCompound barrel(){var image=image(27);var n=new NbtCompound();n.putString("id","minecraft:barrel");
        n.putInt("x",5);n.putInt("y",80);n.putInt("z",3);n.put(FoodEndpointReceipt.TAG,receipt(FoodEndpointReceipt.Kind.BARREL,UUID.randomUUID(),image).toNbt());
        n.putByteArray(FoodEndpointState.INVENTORY_TAG,image.bytes());n.put("Items",nativeItems(image,true));return n;}
    private NbtCompound chunkRoot(NbtCompound... entries){var root=new NbtCompound();root.putInt("xPos",0);root.putInt("zPos",0);
        var list=new NbtList();for(var entry:entries)list.add(entry);root.put("block_entities",list);return root;}
    private FoodEndpointSnapshot.Projection capture(String storage,NbtCompound n)throws IOException{
        return FoodEndpointSnapshot.capture("minecraft:overworld",storage,0,0,FoodSaveAdmissionBridge.encode(n),false);}

    void unrelatedDimensionsCanSaveButOverworldFinancialReceiptCannotCrossDimension()throws Exception{
        for(var dimension:List.of("minecraft:the_nether","minecraft:the_end","example:other_dimension")){
            assertTrue(FoodEndpointSnapshot.capture(dimension,"entities",0,0,FoodSaveAdmissionBridge.encode(entityRoot()),false).endpoints().isEmpty());
            assertTrue(FoodEndpointSnapshot.capture(dimension,"chunk",0,0,FoodSaveAdmissionBridge.encode(chunkRoot()),false).endpoints().isEmpty());
            var tagged=entityRoot(resident(UUID.randomUUID()));
            assertThrows(IllegalArgumentException.class,()->FoodEndpointSnapshot.capture(dimension,"entities",0,0,FoodSaveAdmissionBridge.encode(tagged),false));
        }
        assertThrows(IllegalArgumentException.class,()->FoodEndpointSnapshot.capture("INVALID DIMENSION","entities",0,0,new byte[0],true));
    }

    void sparseResidentNativeCompressionMatchesEveryPersistentStackInOriginalOrder()throws Exception{
        var uuid=UUID.randomUUID();var entity=resident(uuid);var result=capture("entities",entityRoot(entity));
        assertEquals(Set.of(uuid),result.entities());assertEquals(1,result.endpoints().size());assertEquals(8,result.endpoints().getFirst().image().size());
        assertEquals(5,result.positions().get(uuid).x());
        var swapped=entity.copy();var inventory=swapped.getList("Inventory",10);var first=inventory.get(0);inventory.set(0,inventory.get(1));inventory.set(1,first);
        assertThrows(IllegalArgumentException.class,()->capture("entities",entityRoot(swapped)));
    }
    void passengersAreProjectedByVehicleSaveRouteDespiteTheirOwnPositionInAnotherChunk()throws Exception{
        var passengerId=UUID.randomUUID();var passenger=resident(passengerId);passenger.getList("Pos",6).set(0,NbtDouble.of(40));
        var vehicleId=UUID.randomUUID();var vehicle=entity("minecraft:boat",vehicleId,15);var passengers=new NbtList();passengers.add(passenger);vehicle.put("Passengers",passengers);
        var result=capture("entities",entityRoot(vehicle));assertEquals(Set.of(passengerId,vehicleId),result.entities());
        assertEquals(40,result.positions().get(passengerId).x());assertEquals(passengerId,result.endpoints().getFirst().receipt().identity().endpointId());
        assertThrows(UnsupportedOperationException.class,()->result.entities().clear());
    }
    void duplicateUuidAndMalformedPassengersOrNonfinitePositionCannotBecomeNegativeEvidence(){
        var uuid=UUID.randomUUID();var e=resident(uuid);assertThrows(IllegalArgumentException.class,()->capture("entities",entityRoot(e,e.copy())));
        var passenger=resident(UUID.randomUUID());passenger.putString("Passengers","invalid");
        assertThrows(IllegalArgumentException.class,()->capture("entities",entityRoot(passenger)));
        var nan=resident(UUID.randomUUID());nan.getList("Pos",6).set(0,NbtDouble.of(Double.NaN));
        assertThrows(IllegalArgumentException.class,()->capture("entities",entityRoot(nan)));
    }
    void mismatchedNativeQuantityComponentsReceiptIdentityOrMirrorTypeRejectEntireCapture(){
        var original=resident(UUID.randomUUID());var quantity=original.copy();quantity.getList("Inventory",10).getCompound(0).putInt("count",2);
        var component=original.copy();var data=new NbtCompound();data.putString("minecraft:custom_name","different");component.getList("Inventory",10).getCompound(0).put("components",data);
        var wrongUuid=original.copy();wrongUuid.putUuid("UUID",UUID.randomUUID());var wrongMirror=original.copy();wrongMirror.putString(FoodEndpointState.INVENTORY_TAG,"future");
        var missingMirror=original.copy();missingMirror.remove(FoodEndpointState.INVENTORY_TAG);
        for(var malformed:List.of(quantity,component,wrongUuid,wrongMirror,missingMirror))
            assertThrows(IllegalArgumentException.class,()->capture("entities",entityRoot(malformed)));
    }
    void barrelSlotsAreExactAndDuplicateOutOfRangeLootOrWrongActualRouteAreRejected()throws Exception{
        var b=barrel();var projection=capture("chunk",chunkRoot(b));assertEquals(Set.of(new FoodEndpointSnapshot.Cell(5,80,3)),projection.blockEntities());
        assertEquals(27,projection.endpoints().getFirst().image().size());
        var duplicate=b.copy();duplicate.getList("Items",10).add(duplicate.getList("Items",10).getCompound(0).copy());
        var movedSlot=b.copy();movedSlot.getList("Items",10).getCompound(0).putByte("Slot",(byte)4);
        var out=b.copy();out.getList("Items",10).getCompound(0).putByte("Slot",(byte)255);
        var loot=b.copy();loot.putString("LootTable","minecraft:chests/village/village_weaponsmith");
        var wrongPosition=b.copy();wrongPosition.putInt("x",21);
        for(var malformed:List.of(duplicate,movedSlot,out,loot,wrongPosition))assertThrows(IllegalArgumentException.class,()->capture("chunk",chunkRoot(malformed)));
        var wrongRoot=chunkRoot(b);wrongRoot.putInt("zPos",1);assertThrows(IllegalArgumentException.class,()->capture("chunk",wrongRoot));
    }
    void deletionAndEmptyChunkAreExplicitAndMalformedPayloadCannotSilentlyBecomeEmpty()throws Exception{
        assertTrue(FoodEndpointSnapshot.capture("minecraft:overworld","entities",0,0,new byte[0],true).entities().isEmpty());
        assertTrue(capture("entities",entityRoot()).entities().isEmpty());
        assertThrows(IllegalArgumentException.class,()->FoodEndpointSnapshot.capture("minecraft:overworld","entities",0,0,new byte[]{0},true));
        assertThrows(IllegalArgumentException.class,()->capture("entities",new NbtCompound()));
        var route=entityRoot();route.putIntArray("Position",new int[]{1,0});assertThrows(IllegalArgumentException.class,()->capture("entities",route));
    }
    void barrelMirrorSupportsTwentySevenSlotsButNeverReordersMismatchedNativeSlotsOrRepairsUnknownTag(){
        var original=new SimpleInventory(27);original.setStack(26,new ItemStack(Items.CARROT,3));var image=FoodInventoryImage.capture(original,lookup);
        var state=FoodEndpointState.fromNbt(receipt(FoodEndpointReceipt.Kind.BARREL,UUID.randomUUID(),image).toNbt());state.readInventoryMirror(new NbtByteArray(image.bytes()));
        assertTrue(state.restoreLoadedInventory(original,lookup));
        var conflict=FoodEndpointState.fromNbt(receipt(FoodEndpointReceipt.Kind.BARREL,UUID.randomUUID(),image).toNbt());conflict.readInventoryMirror(new NbtByteArray(image.bytes()));
        var moved=new SimpleInventory(27);moved.setStack(0,new ItemStack(Items.CARROT,3));assertFalse(conflict.restoreLoadedInventory(moved,lookup));
        assertEquals(3,moved.getStack(0).getCount());assertTrue(moved.getStack(26).isEmpty());
        var malformed=FoodEndpointState.fromNbt(receipt(FoodEndpointReceipt.Kind.BARREL,UUID.randomUUID(),image).toNbt());var raw=NbtString.of("unrecognized");
        malformed.readInventoryMirror(raw);assertFalse(malformed.writable());assertEquals(raw,malformed.inventoryMirrorForSave(original,lookup));
    }
    private FoodEndpointBirth replaceWithBirth(NbtCompound n, boolean keepReceipt) {
        var head = FoodEndpointReceipt.fromNbt(n.get(FoodEndpointReceipt.TAG));
        var birth = FoodEndpointBirth.create(head.journalId(), head.identity(), UUID.randomUUID(), 1);
        n.put(FoodEndpointBirth.TAG, birth.toNbt()); if (!keepReceipt) n.remove(FoodEndpointReceipt.TAG);
        return birth;
    }
    void birthOnlyAndSameScopeDualTagAreProjectedWithOneNativeInventory() throws Exception {
        var id = UUID.randomUUID(); var resident = resident(id); var birth = replaceWithBirth(resident, false);
        var projected = capture("entities", entityRoot(resident));
        assertTrue(projected.endpoints().isEmpty()); assertEquals(1, projected.births().size());
        assertEquals(birth, projected.births().getFirst().birth()); assertEquals(Set.of(id), projected.entities());
        var dual = barrel(); var barrelBirth = replaceWithBirth(dual, true);
        var both = capture("chunk", chunkRoot(dual));
        assertEquals(1, both.endpoints().size()); assertEquals(barrelBirth, both.births().getFirst().birth());
        assertArrayEquals(both.endpoints().getFirst().image().bytes(), both.births().getFirst().image().bytes());
        var onlyBarrel = dual.copy(); onlyBarrel.remove(FoodEndpointReceipt.TAG);
        assertEquals(27, capture("chunk", chunkRoot(onlyBarrel)).births().getFirst().image().size());
    }
    void birthIdentityJournalMalformedTagAndDuplicateEndpointsRejectEntireCapture() throws Exception {
        var id = UUID.randomUUID(); var dual = resident(id); var birth = replaceWithBirth(dual, true);
        var wrongJournal = dual.copy(); wrongJournal.put(FoodEndpointBirth.TAG,
            FoodEndpointBirth.create(UUID.randomUUID(), birth.identity(), UUID.randomUUID(), 1).toNbt());
        assertThrows(IllegalArgumentException.class, () -> capture("entities", entityRoot(wrongJournal)));
        var malformed = dual.copy(); malformed.put(FoodEndpointBirth.TAG, NbtString.of("unknown"));
        assertThrows(IllegalArgumentException.class, () -> capture("entities", entityRoot(malformed)));
        var wrongActual = dual.copy(); wrongActual.remove(FoodEndpointReceipt.TAG); wrongActual.putUuid("UUID", UUID.randomUUID());
        assertThrows(IllegalArgumentException.class, () -> capture("entities", entityRoot(wrongActual)));
        var noMirror = dual.copy(); noMirror.remove(FoodEndpointState.INVENTORY_TAG);
        assertThrows(IllegalArgumentException.class, () -> capture("entities", entityRoot(noMirror)));
        var wrongImage = dual.copy(); wrongImage.getList("Inventory",10).getCompound(0).putInt("count",999);
        assertThrows(IllegalArgumentException.class, () -> capture("entities", entityRoot(wrongImage)));
        assertThrows(IllegalArgumentException.class, () -> capture("entities", entityRoot(dual,dual.copy())));
        var wrongBarrel = barrel(); replaceWithBirth(wrongBarrel,false); wrongBarrel.putInt("x",6);
        assertThrows(IllegalArgumentException.class, () -> capture("chunk",chunkRoot(wrongBarrel)));
    }
    void birthOnlyRestoreUsesExactBarrelSlotsAndResidentContentMultiset() throws Exception {
        var original = new SimpleInventory(8); original.setStack(2,new ItemStack(Items.CARROT,3));
        original.setStack(7,new ItemStack(Items.WHEAT_SEEDS,4)); var image = FoodInventoryImage.capture(original,lookup);
        var identity = receipt(FoodEndpointReceipt.Kind.RESIDENT,UUID.randomUUID(),image).identity();
        var birth = FoodEndpointBirth.create(journal,identity,UUID.randomUUID(),1);
        var state = new FoodEndpointState(); state.readBirth(birth.toNbt()); state.readInventoryMirror(new NbtByteArray(image.bytes()));
        var compact = new SimpleInventory(8); compact.setStack(0,new ItemStack(Items.CARROT,3)); compact.setStack(1,new ItemStack(Items.WHEAT_SEEDS,4));
        assertTrue(state.restoreLoadedInventory(compact,lookup)); assertTrue(image.matches(compact,lookup));
        var barrelImage = image(27); var barrelIdentity = receipt(FoodEndpointReceipt.Kind.BARREL,UUID.randomUUID(),barrelImage).identity();
        var barrelState = new FoodEndpointState(); barrelState.readBirth(FoodEndpointBirth.create(journal,barrelIdentity,UUID.randomUUID(),1).toNbt());
        barrelState.readInventoryMirror(new NbtByteArray(barrelImage.bytes()));
        var shifted = new SimpleInventory(27); shifted.setStack(0,new ItemStack(Items.CARROT,3)); shifted.setStack(1,new ItemStack(Items.WHEAT_SEEDS,5));
        assertFalse(barrelState.restoreLoadedInventory(shifted,lookup));
        assertFalse(barrelState.writable());
        assertArrayEquals(barrelImage.bytes(), ((NbtByteArray)barrelState.inventoryMirrorForSave(shifted,lookup)).getByteArray());
    }

}
