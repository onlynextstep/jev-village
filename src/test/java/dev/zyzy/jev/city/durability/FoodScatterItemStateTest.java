package dev.zyzy.jev.city.durability;

import java.util.Collections;
import java.util.List;
import java.util.UUID;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtByteArray;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtInt;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodScatterItemStateTest {
    private void run(String name)throws Throwable{MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodScatterItemStateTestChecks",name);}
    @Test void realCodecRoundTripHasSeparateProvisionalAndFinalAuthority()throws Throwable{run("realCodecRoundTripHasSeparateProvisionalAndFinalAuthority");}
    @Test void originTypesFieldsRolesAndSequenceAreStrict()throws Throwable{run("originTypesFieldsRolesAndSequenceAreStrict");}
    @Test void badEvidenceIsHeldAndPreservedWithoutAdoption()throws Throwable{run("badEvidenceIsHeldAndPreservedWithoutAdoption");}
    @Test void provisionalCannotCarryReceiptMirrorOrResidentMetadata()throws Throwable{run("provisionalCannotCarryReceiptMirrorOrResidentMetadata");}
    @Test void finalInstallationRequiresExactActualStackComponents()throws Throwable{run("finalInstallationRequiresExactActualStackComponents");}
    @Test void passiveFinalReadDoesNotReleaseOrRestoreItem()throws Throwable{run("passiveFinalReadDoesNotReleaseOrRestoreItem");}
    @Test void borrowedOriginalStackNeedsExactOwnerScopeAndCopiesStayOrdinary()throws Throwable{run("borrowedOriginalStackNeedsExactOwnerScopeAndCopiesStayOrdinary");}
    @Test void itemMirrorRequiresOneSlotAndNeverBackfillsActualInventory()throws Throwable{run("itemMirrorRequiresOneSlotAndNeverBackfillsActualInventory");}
}

class FoodScatterItemStateTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();}
    private static ItemStack marked(int count,String value){var s=new ItemStack(Items.EMERALD,count);var n=new NbtCompound();n.putString("custody",value);s.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(n));return s;}
    private static FoodInventoryImage image(ItemStack stack){return FoodInventoryImage.fromStacks(List.of(stack),lookup);}
    private record Sample(ItemStack actual,FoodInventoryImage image,FoodScatterItemOrigin provisional,FoodScatterItemOrigin fin,FoodEndpointReceipt receipt){}
    private static Sample sample(){
        var stack=marked(13,"actual-component");var img=image(stack);var source=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,UUID.randomUUID(),"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),8,1,8);
        var p=FoodScatterItemOrigin.provisional(UUID.randomUUID(),UUID.randomUUID(),source,"a".repeat(64),FoodScatterItemOrigin.Role.INVENTORY_SPLIT,1,UUID.randomUUID(),UUID.randomUUID(),new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",0,0),img.digest());
        var f=p.finalized("b".repeat(64),12);var receipt=FoodEndpointReceipt.create(f.journalId(),f.itemIdentity(8,1,8),0,f.scatterOperation(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,img.digest(),12);return new Sample(stack,img,p,f,receipt);
    }
    private static FoodScatterItemState finalState(Sample s){return FoodScatterItemState.read(s.fin.toNbt(),s.receipt.toNbt(),new NbtByteArray(s.image.bytes()));}
    void realCodecRoundTripHasSeparateProvisionalAndFinalAuthority(){
        var s=sample();assertEquals(s.provisional,FoodScatterItemOrigin.decode(s.provisional.encode()));assertEquals(s.fin,FoodScatterItemOrigin.decode(s.fin.encode()));
        assertFalse(s.provisional.toNbt().contains("planHash"));assertFalse(s.provisional.toNbt().contains("requiredWalSequence"));assertEquals(12,s.fin.toNbt().getLong("requiredWalSequence"));
        assertEquals(s.provisional,s.fin.provisionalOrigin());assertThrows(IllegalArgumentException.class,()->s.provisional.requireReceipt(s.receipt));assertDoesNotThrow(()->s.fin.requireReceipt(s.receipt));
        byte[] original=s.fin.encode();var owned=original.clone();owned[0]^=1;assertArrayEquals(original,s.fin.encode());var raw=s.fin.toNbt();raw.putInt("ordinal",2);assertEquals(1,s.fin.ordinal());
    }
    void originTypesFieldsRolesAndSequenceAreStrict(){
        var s=sample();var n=s.provisional.toNbt();n.putLong("ordinal",1);assertThrows(IllegalArgumentException.class,()->FoodScatterItemOrigin.fromNbt(n));
        var extra=s.provisional.toNbt();extra.putInt("unknown",0);assertThrows(IllegalArgumentException.class,()->FoodScatterItemOrigin.fromNbt(extra));
        var partial=s.provisional.toNbt();partial.putString("planHash","b".repeat(64));assertThrows(IllegalArgumentException.class,()->FoodScatterItemOrigin.fromNbt(partial));
        var zero=s.fin.toNbt();zero.putLong("requiredWalSequence",0);assertThrows(IllegalArgumentException.class,()->FoodScatterItemOrigin.fromNbt(zero));
        var inventory=s.provisional.toNbt();inventory.putInt("ordinal",271);assertThrows(IllegalArgumentException.class,()->FoodScatterItemOrigin.fromNbt(inventory));
        var loot=s.provisional.toNbt();loot.putString("role","BLOCK_LOOT");assertThrows(IllegalArgumentException.class,()->FoodScatterItemOrigin.fromNbt(loot));loot.putInt("ordinal",271);assertEquals(271,FoodScatterItemOrigin.fromNbt(loot).ordinal());loot.putInt("ordinal",302);assertEquals(302,FoodScatterItemOrigin.fromNbt(loot).ordinal());loot.putInt("ordinal",303);assertThrows(IllegalArgumentException.class,()->FoodScatterItemOrigin.fromNbt(loot));
        var route=s.provisional.toNbt();route.getCompound("route").putString("storageType","chunk");assertThrows(IllegalArgumentException.class,()->FoodScatterItemOrigin.fromNbt(route));
        assertThrows(IllegalArgumentException.class,()->s.fin.itemIdentity(32,1,8));
    }
    void badEvidenceIsHeldAndPreservedWithoutAdoption(){
        var s=sample();var bad=s.provisional.toNbt();bad.putInt("schema",2);var original=bad.copy();var state=FoodScatterItemState.read(bad,null,null);bad.putInt("schema",1);
        assertTrue(state.hasEvidence());assertTrue(state.held());assertFalse(state.writable());assertEquals(original,state.originRaw());((NbtCompound)state.originRaw()).putInt("schema",3);assertEquals(original,state.originRaw());
        assertThrows(IllegalStateException.class,()->state.installProvisional(s.provisional));assertThrows(IllegalStateException.class,()->state.releaseVerified(s.provisional.scatterOperation()));
        var receiptOnly=FoodScatterItemState.read(null,s.receipt.toNbt(),new NbtByteArray(s.image.bytes()));assertTrue(receiptOnly.held());assertFalse(receiptOnly.writable());assertEquals(s.receipt,receiptOnly.endpoint().receipt());
        var invalidMirror=NbtInt.of(99);var mirrorOnly=FoodScatterItemState.read(null,null,invalidMirror);assertFalse(mirrorOnly.writable());assertEquals(invalidMirror,mirrorOnly.mirrorForSave(s.actual,lookup));
    }
    void provisionalCannotCarryReceiptMirrorOrResidentMetadata(){
        var s=sample();var p=FoodScatterItemState.read(s.provisional.toNbt(),null,null);assertTrue(p.writable());assertTrue(p.held());assertFalse(p.endpoint().present());assertNull(p.mirrorForSave(s.actual,lookup));
        assertFalse(FoodScatterItemState.read(s.provisional.toNbt(),s.receipt.toNbt(),null).writable());assertFalse(FoodScatterItemState.read(s.provisional.toNbt(),null,new NbtByteArray(s.image.bytes())).writable());
        var badBirth=NbtInt.of(5);var birth=FoodScatterItemState.read(s.provisional.toNbt(),null,null,badBirth,null);assertFalse(birth.writable());assertEquals(badBirth,birth.endpoint().birthNbtForSave());
        var cancel=FoodScatterItemState.read(s.provisional.toNbt(),null,null,null,badBirth);assertFalse(cancel.writable());assertEquals(badBirth,cancel.endpoint().cancellationNbtForSave());
        var migration=FoodScatterItemState.read(s.provisional.toNbt(),null,null,null,null,badBirth);assertTrue(migration.held());assertFalse(migration.writable());assertEquals(badBirth,migration.migrationRaw());
    }
    void finalInstallationRequiresExactActualStackComponents(){
        var s=sample();var state=new FoodScatterItemState();state.installProvisional(s.provisional);
        var wrong=image(marked(13,"other-component"));assertThrows(IllegalStateException.class,()->state.installFinal(s.provisional,s.fin,s.receipt,s.image,wrong));assertEquals(s.provisional,state.origin());assertFalse(state.endpoint().present());
        state.installFinal(s.provisional,s.fin,s.receipt,s.image,image(s.actual));assertEquals(s.fin,state.origin());assertEquals(s.receipt,state.endpoint().receipt());assertTrue(state.matchesActual(s.actual,lookup));assertTrue(state.held());
        assertDoesNotThrow(()->state.installFinal(s.provisional,s.fin,s.receipt,s.image,image(s.actual)));assertThrows(IllegalStateException.class,()->state.releaseVerified(UUID.randomUUID()));state.releaseVerified(s.fin.scatterOperation());assertFalse(state.held());assertEquals(s.fin,state.origin());
        var foreign=FoodEndpointReceipt.create(UUID.randomUUID(),s.receipt.identity(),0,s.receipt.operationId(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,s.image.digest(),12);assertThrows(IllegalArgumentException.class,()->s.fin.requireReceipt(foreign));
    }
    void passiveFinalReadDoesNotReleaseOrRestoreItem(){
        var s=sample();var state=finalState(s);assertTrue(state.writable());assertTrue(state.held());assertTrue(state.matchesActual(s.actual,lookup));assertEquals(s.receipt,state.endpoint().receipt());
        byte[] original=image(s.actual).bytes();var changed=marked(13,"altered-component");assertFalse(state.matchesActual(changed,lookup));assertThrows(IllegalStateException.class,()->state.mirrorForSave(changed,lookup));assertArrayEquals(original,image(s.actual).bytes());assertEquals(13,changed.getCount());
        var mismatched=FoodScatterItemState.read(s.fin.toNbt(),s.receipt.toNbt(),new NbtByteArray(image(changed).bytes()));assertTrue(mismatched.held());assertFalse(mismatched.writable());assertEquals(new NbtByteArray(image(changed).bytes()),mismatched.mirrorForSave(s.actual,lookup));
    }
    void borrowedOriginalStackNeedsExactOwnerScopeAndCopiesStayOrdinary(){
        var s=sample();var state=finalState(s);state.bindStack(s.actual);assertThrows(IllegalStateException.class,()->FoodScatterItemState.requireStackMutation(s.actual));
        var copy=s.actual.copy();assertDoesNotThrow(()->FoodScatterItemState.requireStackMutation(copy));copy.decrement(1);assertEquals(13,s.actual.getCount());assertEquals(12,copy.getCount());
        assertThrows(IllegalStateException.class,()->state.withMutation(UUID.randomUUID(),()->fail("foreign scope")));
        state.withMutation(s.fin.scatterOperation(),()->{assertDoesNotThrow(()->FoodScatterItemState.requireStackMutation(s.actual));assertThrows(IllegalStateException.class,()->state.withMutation(s.fin.scatterOperation(),()->{}));});
        assertThrows(IllegalStateException.class,()->state.withMutation(s.fin.scatterOperation(),()->{throw new IllegalStateException("owner failure");}));assertThrows(IllegalStateException.class,()->FoodScatterItemState.requireStackMutation(s.actual));
        var other=sample();var otherState=finalState(other);otherState.bindStack(other.actual);state.withMutation(s.fin.scatterOperation(),()->assertThrows(IllegalStateException.class,()->FoodScatterItemState.requireStackMutation(other.actual)));
        assertThrows(IllegalStateException.class,()->otherState.bindStack(s.actual));
        var missingTag=new FoodScatterItemState();missingTag.hold(UUID.randomUUID());var unidentified=marked(1,"known-uuid-with-missing-tag");missingTag.bindStack(unidentified);assertThrows(IllegalStateException.class,()->FoodScatterItemState.requireStackMutation(unidentified));assertNull(missingTag.originRaw());
    }
    void itemMirrorRequiresOneSlotAndNeverBackfillsActualInventory(){
        var s=sample();var endpoint=FoodEndpointState.fromNbt(s.receipt.toNbt());endpoint.readInventoryMirror(new NbtByteArray(s.image.bytes()));var actual=new SimpleInventory(s.actual.copy());assertTrue(endpoint.restoreLoadedInventory(actual,lookup));assertArrayEquals(s.image.bytes(),FoodInventoryImage.capture(actual,lookup).bytes());
        var conflict=FoodEndpointState.fromNbt(s.receipt.toNbt());conflict.readInventoryMirror(new NbtByteArray(s.image.bytes()));var inventory=new SimpleInventory(marked(2,"other-component"));byte[] before=FoodInventoryImage.capture(inventory,lookup).bytes();assertFalse(conflict.restoreLoadedInventory(inventory,lookup));assertFalse(conflict.writable());assertArrayEquals(before,FoodInventoryImage.capture(inventory,lookup).bytes());
        var eight=FoodInventoryImage.fromStacks(Collections.nCopies(8,ItemStack.EMPTY),lookup);var wrong=FoodEndpointState.fromNbt(s.receipt.toNbt());wrong.readInventoryMirror(new NbtByteArray(eight.bytes()));assertFalse(wrong.writable());assertEquals(new NbtByteArray(eight.bytes()),wrong.inventoryMirrorForSave(actual,lookup));
        for(var kind:List.of(FoodEndpointReceipt.Kind.RESIDENT,FoodEndpointReceipt.Kind.BARREL)){var id=new FoodEndpointReceipt.Identity(kind,s.receipt.identity().cityId(),"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),8,1,8);var receipt=FoodEndpointReceipt.create(s.fin.journalId(),id,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,s.image.digest(),12);var old=FoodEndpointState.fromNbt(receipt.toNbt());old.readInventoryMirror(new NbtByteArray(s.image.bytes()));assertFalse(old.writable());}
        assertEquals(302,FoodScatterItemOrigin.MAX_ITEMS_PER_OPERATION);assertEquals(19328,FoodScatterItemOrigin.MAX_HELD_ITEMS);
    }
}
