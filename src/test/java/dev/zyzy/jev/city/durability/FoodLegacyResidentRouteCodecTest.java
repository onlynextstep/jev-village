package dev.zyzy.jev.city.durability;

import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodLegacyResidentRouteCodecTest {
    private void run(String method)throws Throwable{MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodLegacyResidentRouteCodecTestChecks",method);}
    @Test void explicitLegacyOriginRoundTripsAndOwnsBytes()throws Throwable{run("explicitLegacyOriginRoundTripsAndOwnsBytes");}
    @Test void legacyMigrationAndRetirementPreserveOriginalProvenance()throws Throwable{run("legacyMigrationAndRetirementPreserveOriginalProvenance");}
    @Test void newFinancialReceiptPreservesOriginWithoutInstallingBirth()throws Throwable{run("newFinancialReceiptPreservesOriginWithoutInstallingBirth");}
    @Test void originRejectsWrongRouteManifestCountsWatermarksAndTypes()throws Throwable{run("originRejectsWrongRouteManifestCountsWatermarksAndTypes");}
    @Test void mixedEvidenceAndNativeMirrorForgeryFailWithoutChangingInputs()throws Throwable{run("mixedEvidenceAndNativeMirrorForgeryFailWithoutChangingInputs");}
    @Test void freshSchemaOneWireFieldsAndBytesRemainUnchanged()throws Throwable{run("freshSchemaOneWireFieldsAndBytesRemainUnchanged");}
    @Test void chunkProjectionIgnoresOtherResidentsButRejectsTargetBirth()throws Throwable{run("chunkProjectionIgnoresOtherResidentsButRejectsTargetBirth");}
}

class FoodLegacyResidentRouteCodecTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();}
    private final UUID journal=UUID.randomUUID(),transaction=UUID.randomUUID(),binding=UUID.randomUUID();
    private final FoodEndpointReceipt.Identity identity=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,UUID.randomUUID(),"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),0,-60,1);
    private final FoodEndpointSaveWitness.Route from=new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",0,0),to=new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",1,0);
    private FoodInventoryImage image(int count){var inventory=new SimpleInventory(8);inventory.setStack(7,new ItemStack(Items.WHEAT_SEEDS,4));if(count>0)inventory.setStack(2,new ItemStack(Items.CARROT,count));return FoodInventoryImage.capture(inventory,lookup);}
    private FoodEndpointReceipt receipt(){return FoodEndpointReceipt.create(journal,identity,1,UUID.randomUUID(),transaction,FoodEndpointReceipt.Phase.APPLIED,"d".repeat(64),image(1).digest(),5);}
    private FoodLegacyResidentRouteOrigin origin(FoodEndpointReceipt receipt){return new FoodLegacyResidentRouteOrigin(receipt,from,image(1),7,"a".repeat(64),"b".repeat(64),"c".repeat(64),2,1,UUID.randomUUID(),binding,10);}
    private FoodEndpointRouteHead head(FoodLegacyResidentRouteOrigin origin){return new FoodEndpointRouteHead(null,origin.receipt(),origin.image(),identity.endpointId(),from,1,binding,10,origin);}
    private NbtCompound resident(FoodEndpointReceipt receipt,FoodInventoryImage image,FoodEndpointBirth birth){
        var n=new NbtCompound();n.putString("id","minecraft:villager");n.putUuid("UUID",identity.endpointId());
        var pos=new NbtList();pos.add(net.minecraft.nbt.NbtDouble.of(16.5));pos.add(net.minecraft.nbt.NbtDouble.of(-60));pos.add(net.minecraft.nbt.NbtDouble.of(1.5));n.put("Pos",pos);
        n.put(FoodEndpointReceipt.TAG,receipt.toNbt());if(birth!=null)n.put(FoodEndpointBirth.TAG,birth.toNbt());n.putByteArray(FoodEndpointState.INVENTORY_TAG,image.bytes());
        var inventory=new NbtList();for(var slot:FoodInventoryImage.readCanonical(image.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10)){
            var value=(NbtCompound)slot;if(value.contains("stack"))inventory.add(value.getCompound("stack").copy());}n.put("Inventory",inventory);return n;
    }
    private FoodResidentMigrationPlan migration(FoodEndpointRouteHead source,FoodEndpointReceipt receipt,FoodInventoryImage image,NbtCompound raw){
        return new FoodResidentMigrationPlan(source,source.birth(),receipt,image,identity.endpointId(),from,to,2,UUID.randomUUID(),11,FoodResidentMigrationPlan.canonicalResidentNbt(raw),source.legacyOrigin());
    }
    void explicitLegacyOriginRoundTripsAndOwnsBytes(){
        var original=origin(receipt());var bytes=original.encode();var copy=FoodLegacyResidentRouteOrigin.decode(bytes);assertEquals(original,copy);assertEquals(original.hashCode(),copy.hashCode());
        var h=head(original);var decoded=FoodEndpointRouteHead.decode(h.encode(),lookup);assertNull(decoded.birth());assertEquals(original,decoded.legacyOrigin());assertEquals(2,decoded.toNbt().getInt("schema"));assertFalse(decoded.toNbt().contains("birth"));
        Arrays.fill(bytes,(byte)0);var raw=original.toNbt();raw.getByteArray("image")[0]=0;assertEquals(copy,original);assertArrayEquals(h.encode(),decoded.encode());
        assertThrows(IllegalArgumentException.class,()->new FoodEndpointRouteHead(null,original.receipt(),image(0),identity.endpointId(),from,1,binding,10,original));
        assertThrows(IllegalArgumentException.class,()->new FoodEndpointRouteHead(null,original.receipt(),original.image(),identity.endpointId(),to,1,binding,10,original));
    }
    void legacyMigrationAndRetirementPreserveOriginalProvenance(){
        var origin=origin(receipt());var h=head(origin);var raw=resident(origin.receipt(),origin.image(),null);var before=raw.copy();var plan=migration(h,origin.receipt(),origin.image(),raw);
        var decoded=FoodResidentMigrationPlan.decode(plan.encode(),lookup);assertEquals(origin,decoded.legacyOrigin());assertNull(decoded.birth());assertEquals(before,raw);
        assertEquals(plan.marker(),FoodResidentMigrationMarker.fromNbt(plan.marker().toNbt()));assertFalse(plan.marker().toNbt().contains("birth"));
        var moved=new FoodEndpointRouteHead(null,origin.receipt(),origin.image(),identity.endpointId(),to,2,plan.operationId(),13,origin);
        var retirement=new FoodResidentMarkerRetirementPlan(moved,null,origin.receipt(),image(0),plan.marker(),UUID.randomUUID(),14,origin);
        var reloaded=FoodResidentMarkerRetirementPlan.decode(retirement.encode(),lookup);assertEquals(origin,reloaded.legacyOrigin());assertNull(reloaded.birth());assertEquals(plan.marker(),reloaded.marker());assertArrayEquals(retirement.encode(),reloaded.encode());
        var extra=FoodInventoryImage.readCanonical(plan.encode(),FoodTransactionWal.MAX_PAYLOAD_BYTES);extra.put("birth",FoodEndpointBirth.create(journal,identity,UUID.randomUUID(),2).toNbt());
        assertThrows(IllegalArgumentException.class,()->FoodResidentMigrationPlan.decode(FoodResidentMigrationPlan.canonicalResidentNbt(extra),lookup));
    }
    void newFinancialReceiptPreservesOriginWithoutInstallingBirth(){
        var origin=origin(receipt());var next=FoodEndpointReceipt.create(journal,identity,3,UUID.randomUUID(),UUID.randomUUID(),FoodEndpointReceipt.Phase.APPLIED,"e".repeat(64),image(3).digest(),27);
        var moved=new FoodEndpointRouteHead(null,next,image(3),identity.endpointId(),to,2,UUID.randomUUID(),29,origin);
        var roundTrip=FoodEndpointRouteHead.decode(moved.encode(),lookup);assertEquals(origin,roundTrip.legacyOrigin());assertEquals(next,roundTrip.receipt());assertNull(roundTrip.birth());
        var node=resident(next,image(3),null);FoodResidentRouteIdentity.requireNativeIdentity(null,origin,next,node);assertFalse(node.contains(FoodEndpointBirth.TAG));
        var foreign=FoodEndpointReceipt.create(UUID.randomUUID(),identity,3,next.operationId(),next.transactionId(),next.phase(),next.parentHash(),next.imageHash(),27);
        assertThrows(IllegalArgumentException.class,()->new FoodEndpointRouteHead(null,foreign,image(3),identity.endpointId(),to,2,UUID.randomUUID(),29,origin));
    }
    void originRejectsWrongRouteManifestCountsWatermarksAndTypes(){
        var valid=origin(receipt());for(String field:valid.toNbt().getKeys()){var tag=valid.toNbt();tag.remove(field);assertThrows(IllegalArgumentException.class,()->FoodLegacyResidentRouteOrigin.fromNbt(tag));}
        for(String field:Set.of("chunkReadDigest","residentNbtDigest","scanManifestDigest")){var tag=valid.toNbt();tag.putString(field,"f".repeat(64));assertThrows(IllegalArgumentException.class,()->FoodLegacyResidentRouteOrigin.fromNbt(tag));}
        var wrong=valid.toNbt();wrong.putLong("scannedChunks",2);assertThrows(IllegalArgumentException.class,()->FoodLegacyResidentRouteOrigin.fromNbt(wrong));
        for(int count:new int[]{0,4097})assertThrows(IllegalArgumentException.class,()->new FoodLegacyResidentRouteOrigin(valid.receipt(),from,valid.image(),7,valid.chunkReadDigest(),valid.residentNbtDigest(),valid.scanManifestDigest(),count,1,valid.readSession(),binding,10));
        assertThrows(IllegalArgumentException.class,()->new FoodLegacyResidentRouteOrigin(valid.receipt(),to,valid.image(),7,valid.chunkReadDigest(),valid.residentNbtDigest(),valid.scanManifestDigest(),2,1,valid.readSession(),binding,10));
        assertThrows(IllegalArgumentException.class,()->new FoodLegacyResidentRouteOrigin(valid.receipt(),from,valid.image(),5,valid.chunkReadDigest(),valid.residentNbtDigest(),valid.scanManifestDigest(),2,1,valid.readSession(),binding,10));
        assertThrows(IllegalArgumentException.class,()->new FoodLegacyResidentRouteOrigin(valid.receipt(),from,valid.image(),7,valid.chunkReadDigest(),valid.residentNbtDigest(),valid.scanManifestDigest(),2,2,valid.readSession(),binding,10));
    }
    void mixedEvidenceAndNativeMirrorForgeryFailWithoutChangingInputs(){
        var origin=origin(receipt());var born=FoodEndpointBirth.create(journal,identity,UUID.randomUUID(),2);
        assertThrows(IllegalArgumentException.class,()->new FoodEndpointRouteHead(born,origin.receipt(),origin.image(),identity.endpointId(),from,1,binding,10,origin));
        for(int mode=0;mode<3;mode++){var raw=resident(origin.receipt(),origin.image(),null);if(mode==0)raw.put(FoodEndpointBirth.TAG,born.toNbt());else if(mode==1)raw.putString(FoodEndpointBirth.TAG,"invalid-preserved");else raw.put("Inventory",new NbtList());var before=raw.copy();
            if(mode<2)assertThrows(IllegalArgumentException.class,()->migration(head(origin),origin.receipt(),origin.image(),raw));
            else {var plan=migration(head(origin),origin.receipt(),origin.image(),raw);assertThrows(IllegalArgumentException.class,()->FoodResidentMigrationPlan.decode(plan.encode(),lookup));}assertEquals(before,raw);}
        var another=origin(origin.receipt());var h=head(origin);assertThrows(IllegalArgumentException.class,()->new FoodResidentMigrationPlan(h,null,origin.receipt(),origin.image(),identity.endpointId(),from,to,2,UUID.randomUUID(),11,FoodResidentMigrationPlan.canonicalResidentNbt(resident(origin.receipt(),origin.image(),null)),another));
    }
    void freshSchemaOneWireFieldsAndBytesRemainUnchanged(){
        var receipt=receipt();var born=FoodEndpointBirth.create(journal,identity,UUID.randomUUID(),2);var h=new FoodEndpointRouteHead(born,receipt,image(1),identity.endpointId(),from,1,binding,10);
        var expected=new NbtCompound();expected.putInt("schema",1);expected.put("birth",born.toNbt());expected.put("receipt",receipt.toNbt());expected.putByteArray("image",h.image().bytes());expected.putUuid("root",identity.endpointId());expected.put("route",FoodResidentMigrationMarker.routeNbt(from));expected.putLong("epoch",1);expected.putUuid("operation",binding);expected.putLong("requiredWalSequence",10);
        expected.putString("headHash",FoodResidentMigrationPlan.digest(FoodResidentMigrationPlan.canonicalResidentNbt(expected)));assertArrayEquals(FoodResidentMigrationPlan.canonicalResidentNbt(expected),h.encode());
        var raw=resident(receipt,h.image(),born);var p=migration(h,receipt,h.image(),raw);assertEquals(1,FoodInventoryImage.readCanonical(p.encode(),FoodTransactionWal.MAX_PAYLOAD_BYTES).getInt("schema"));assertEquals(Set.of("schema","planHash","operation","birth","receipt","root","epoch"),p.marker().toNbt().getKeys());assertNull(p.legacyOrigin());assertArrayEquals(p.encode(),FoodResidentMigrationPlan.decode(p.encode(),lookup).encode());
        var moved=new FoodEndpointRouteHead(born,receipt,h.image(),identity.endpointId(),to,2,p.operationId(),13);var retirement=new FoodResidentMarkerRetirementPlan(moved,born,receipt,h.image(),p.marker(),UUID.randomUUID(),14);assertEquals(1,FoodInventoryImage.readCanonical(retirement.encode(),FoodTransactionWal.MAX_PAYLOAD_BYTES).getInt("schema"));assertArrayEquals(retirement.encode(),FoodResidentMarkerRetirementPlan.decode(retirement.encode(),lookup).encode());
    }
    void chunkProjectionIgnoresOtherResidentsButRejectsTargetBirth(){
        var origin=origin(receipt());var actual=resident(origin.receipt(),origin.image(),null);
        var otherId=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,identity.cityId(),identity.dimension(),UUID.randomUUID(),UUID.randomUUID(),0,-60,2);
        var otherBirth=FoodEndpointBirth.create(journal,otherId,UUID.randomUUID(),2);
        var otherReceipt=FoodEndpointReceipt.create(journal,otherId,1,UUID.randomUUID(),UUID.randomUUID(),FoodEndpointReceipt.Phase.APPLIED,"d".repeat(64),image(1).digest(),5);
        var other=resident(origin.receipt(),origin.image(),null);other.putUuid("UUID",otherId.endpointId());other.put(FoodEndpointReceipt.TAG,otherReceipt.toNbt());other.put(FoodEndpointBirth.TAG,otherBirth.toNbt());
        var chunk=new NbtCompound();chunk.putIntArray("Position",new int[]{1,0});var nodes=new NbtList();nodes.add(actual);nodes.add(other);chunk.put("Entities",nodes);
        var before=chunk.copy();var projection=FoodEndpointSnapshot.capture(to.dimension(),"entities",1,0,FoodResidentMigrationPlan.canonicalResidentNbt(chunk),false);
        FoodResidentRouteIdentity.requireProjection(null,origin,origin.receipt(),projection,origin.image());assertEquals(before,chunk);
        actual.put(FoodEndpointBirth.TAG,FoodEndpointBirth.create(journal,identity,UUID.randomUUID(),2).toNbt());
        var mixed=FoodEndpointSnapshot.capture(to.dimension(),"entities",1,0,FoodResidentMigrationPlan.canonicalResidentNbt(chunk),false);
        assertThrows(IllegalArgumentException.class,()->FoodResidentRouteIdentity.requireProjection(null,origin,origin.receipt(),mixed,origin.image()));
    }
}
