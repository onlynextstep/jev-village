package dev.zyzy.jev.city.durability;

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;
import java.lang.reflect.InvocationTargetException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import static org.junit.jupiter.api.Assertions.*;

class FoodBirthSaveAdmissionTest {
    private void run(String name)throws Throwable{MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodBirthSaveAdmissionTestChecks",name);}
    @Test void birthForceDoesNotGrantFinancialRightsAndOnlyUnpinnedOldNativeCaptureMayPass()throws Throwable{run("birthForceDoesNotGrantFinancialRightsAndOnlyUnpinnedOldNativeCaptureMayPass");}
    @Test void pinnedBirthOnlyRequiresExactFullSlotsComponentsAndNativeMirrorAgreement()throws Throwable{run("pinnedBirthOnlyRequiresExactFullSlotsComponentsAndNativeMirrorAgreement");}
    @Test void missingFirstAnchorReceiptExceptionIsExactAndNeverExtendsToBaseline()throws Throwable{run("missingFirstAnchorReceiptExceptionIsExactAndNeverExtendsToBaseline");}
    @Test void appliedHeadCannotUseBirthOnlyAndFinancialHeadCannotOmitBirth()throws Throwable{run("appliedHeadCannotUseBirthOnlyAndFinancialHeadCannotOmitBirth");}
    @Test void retiredBirthAllowsCurrentNativeImageButFirstAnchorRequiresItsNewFrozenImage()throws Throwable{run("retiredBirthAllowsCurrentNativeImageButFirstAnchorRequiresItsNewFrozenImage");}
    @Test void registrationChecksEveryUnfinishedBirthByNativeAddressIncludingDifferentCities()throws Throwable{run("registrationChecksEveryUnfinishedBirthByNativeAddressIncludingDifferentCities");}
    @Test void registrationDistinguishesHistoricalBirthAndFinancialAnchorFromPendingRegistration()throws Throwable{run("registrationDistinguishesHistoricalBirthAndFinancialAnchorFromPendingRegistration");}
    @Test void activeTransferBlocksEvenUnrelatedRegistrationsUntilDurableAbort()throws Throwable{run("activeTransferBlocksEvenUnrelatedRegistrationsUntilDurableAbort");}
    @Test void candidatePagingIsBoundedUniqueAndVisitsAllPendingWithoutSingletonKnowledge()throws Throwable{run("candidatePagingIsBoundedUniqueAndVisitsAllPendingWithoutSingletonKnowledge");}
    @Test void candidateCursorWrapsStrictlyAfterCursorAndIncludesOldestAgain()throws Throwable{run("candidateCursorWrapsStrictlyAfterCursorAndIncludesOldestAgain");}
    @Test void candidateCategoriesExcludeHistoricalAndActiveFinancialEndpointsIndependently()throws Throwable{run("candidateCategoriesExcludeHistoricalAndActiveFinancialEndpointsIndependently");}
    @Test void abandonedPhysicalTagCanPersistWithoutFinancialOrIdentityAuthority()throws Throwable{run("abandonedPhysicalTagCanPersistWithoutFinancialOrIdentityAuthority");}
    @Test void abandonedEvidenceCannotChangeSlotsOrAcquireFinancialReceipt()throws Throwable{run("abandonedEvidenceCannotChangeSlotsOrAcquireFinancialReceipt");}
    @Test void abandonedAddressStaysBlockedWhileUnrelatedCandidateRemainsRecoverable()throws Throwable{run("abandonedAddressStaysBlockedWhileUnrelatedCandidateRemainsRecoverable");}
    @Test void cleanupAdmissionRequiresForcedMarkerAndExactCurrentImageWithoutAdoptingOriginalBirth()throws Throwable{run("cleanupAdmissionRequiresForcedMarkerAndExactCurrentImageWithoutAdoptingOriginalBirth");}
    @Test void cleanupProjectionRejectsOldBirthReceiptMissingMarkerAndNativeMirrorMismatch()throws Throwable{run("cleanupProjectionRejectsOldBirthReceiptMissingMarkerAndNativeMirrorMismatch");}
    @Test void cleanupCannotBorrowOtherOperationRouteOrTurnAddressIntoAvailableRegistration()throws Throwable{run("cleanupCannotBorrowOtherOperationRouteOrTurnAddressIntoAvailableRegistration");}
    @Test void releasedCancellationAllowsCurrentNativeImageButNotMirrorMismatchOrRouteChange()throws Throwable{run("releasedCancellationAllowsCurrentNativeImageButNotMirrorMismatchOrRouteChange");}
    @Test void releasedAddressIsAvailableOnlyUntilItsNewBirthRegistration()throws Throwable{run("releasedAddressIsAvailableOnlyUntilItsNewBirthRegistration");}
    @Test void newBarrelBirthRejectsOldCancellationAfterInstallPinAndOldBirthAlways()throws Throwable{run("newBarrelBirthRejectsOldCancellationAfterInstallPinAndOldBirthAlways");}
    @Test void newResidentIncarnationRejectsOldCancellationAndOldBirthForSameNativeUuid()throws Throwable{run("newResidentIncarnationRejectsOldCancellationAndOldBirthForSameNativeUuid");}
    @Test void currentUntypedPreinstallSaveDoesNotAcquireNewBirthFinancialAuthority()throws Throwable{run("currentUntypedPreinstallSaveDoesNotAcquireNewBirthFinancialAuthority");}
    @Test void forcedReplacementIntentCanSaveExactOldCancellationUntilInstallPinWithoutBirthProof()throws Throwable{run("forcedReplacementIntentCanSaveExactOldCancellationUntilInstallPinWithoutBirthProof");}
}

/** Invokes the actual immutable owner admission method; no server, entity, filesystem or API.
 * Owner and its nested types share the existing isolated real-MC codec universe. */
class FoodBirthSaveAdmissionTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    private static Class<?> ownerClass,viewClass;
    static void initializeRegistries()throws Exception{
        SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();
        var loader=new ClassLoader(FoodBirthSaveAdmissionTestChecks.class.getClassLoader()) {
            @Override protected synchronized Class<?> loadClass(String name,boolean resolve)throws ClassNotFoundException {
                if(!name.equals("dev.zyzy.jev.city.CityFoodTransactionService")&&!name.startsWith("dev.zyzy.jev.city.CityFoodTransactionService$"))return super.loadClass(name,resolve);
                var found=findLoadedClass(name);
                if(found==null)try(var in=getParent().getResourceAsStream(name.replace('.','/')+".class")){
                    if(in==null)throw new ClassNotFoundException(name);byte[] bytes=in.readAllBytes();found=defineClass(name,bytes,0,bytes.length);
                }catch(java.io.IOException e){throw new ClassNotFoundException(name,e);}
                if(resolve)resolveClass(found);return found;
            }
        };
        ownerClass=loader.loadClass("dev.zyzy.jev.city.CityFoodTransactionService");
        viewClass=loader.loadClass("dev.zyzy.jev.city.CityFoodTransactionService$AuthorizationView");
    }
    private final UUID journal=UUID.randomUUID(),city=UUID.randomUUID();
    private final FoodEndpointReceipt.Identity identity=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,city,"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),5,181,3);
    private final FoodEndpointSaveWitness.Route route=new FoodEndpointSaveWitness.Route("minecraft:overworld","chunk",0,0);
    private FoodTransactionJournalIndex index=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal,List.of()),lookup);
    private FoodEndpointBirthRecord born;
    private final Map<UUID,FoodEndpointSaveWitness.Route> routes=new HashMap<>();
    private FoodInventoryImage image(int slot,int count,String origin){var inv=new SimpleInventory(27);if(count>0){var carrot=new ItemStack(Items.CARROT,count);
        var data=new NbtCompound();data.putString("origin",origin);carrot.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(data));inv.setStack(slot,carrot);}return FoodInventoryImage.capture(inv,lookup);}
    private void append(FoodTransactionWal.Kind kind,UUID operation,byte[] payload)throws Exception{
        var e=FoodTransactionWal.Event.capture(kind,operation,null,payload);long seq=index.sequence()+1;
        String text=seq+"|"+kind+"|"+operation+"|none|"+e.payload()+"|"+index.headHash();
        String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.US_ASCII)));
        index=index.acceptForced(new FoodTransactionWal.Frame(seq,index.headHash(),hash,e),lookup);
    }
    private void setup()throws Exception{
        append(FoodTransactionWal.Kind.OWNER_OPEN,UUID.randomUUID(),FoodTransactionJournalIndex.birthOwnerPayload());
        born=new FoodEndpointBirthRecord(FoodEndpointBirth.create(journal,identity,UUID.randomUUID(),index.sequence()+1),image(5,4,"real"));
        append(FoodTransactionWal.Kind.BIRTH,born.birth().operationId(),born.encode());
    }
    private FoodEndpointReceipt anchor(FoodInventoryImage image)throws Exception{
        var r=FoodEndpointReceipt.create(journal,identity,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,image.digest(),index.sequence()+1);
        append(FoodTransactionWal.Kind.ANCHOR,r.operationId(),new FoodEndpointAnchorRecord(r,image,born.birth()).encode());return r;
    }
    private FoodBirthCleanupPlan cleanup(FoodInventoryImage currentImage)throws Exception {
        UUID cancelled=UUID.randomUUID();append(FoodTransactionWal.Kind.BIRTH_ABANDONED,cancelled,born.encode());
        var marker=FoodBirthCancellation.create(born.birth(),cancelled,UUID.randomUUID(),index.sequence()+1);
        var plan=new FoodBirthCleanupPlan(marker,currentImage,route);
        append(FoodTransactionWal.Kind.BIRTH_CLEANUP_PREPARED,marker.operationId(),plan.encode());return plan;
    }
    private NbtCompound nativeCancelled(FoodBirthCleanupPlan plan) {
        var n=nativeBarrel(plan.image(),null,null,true);n.put(FoodBirthCancellation.TAG,plan.marker().toNbt());return n;
    }
    void cleanupAdmissionRequiresForcedMarkerAndExactCurrentImageWithoutAdoptingOriginalBirth()throws Exception {
        setup();var currentImage=image(8,2,"current-physical");var plan=cleanup(currentImage);routes.put(identity.endpointId(),route);
        accepted(nativeCancelled(plan));assertNull(index.endpoint(identity.endpointId()));assertTrue(index.transactions().isEmpty());
        assertArrayEquals(born.image().bytes(),index.birth(identity.endpointId()).image().bytes());
        var oldImage=nativeBarrel(born.image(),null,null,true);oldImage.put(FoodBirthCancellation.TAG,plan.marker().toNbt());
        rejected(oldImage,"HEAD_OR_IMAGE_CONFLICT");
        assertTrue(index.birthAbandoned(identity.endpointId()));
    }
    void cleanupProjectionRejectsOldBirthReceiptMissingMarkerAndNativeMirrorMismatch()throws Exception {
        setup();var plan=cleanup(born.image());routes.put(identity.endpointId(),route);
        var oldTag=nativeCancelled(plan);oldTag.put(FoodEndpointBirth.TAG,born.birth().toNbt());rejected(oldTag,"SNAPSHOT_INVALID");
        var financial=nativeCancelled(plan);var fake=FoodEndpointReceipt.create(journal,identity,0,UUID.randomUUID(),null,
                FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,born.image().digest(),index.sequence()+1);
        financial.put(FoodEndpointReceipt.TAG,fake.toNbt());rejected(financial,"SNAPSHOT_INVALID");
        rejected(nativeBarrel(born.image(),null,null,false),"MANAGED_RECEIPT_MISSING");
        var mirror=nativeCancelled(plan);mirror.putByteArray(FoodEndpointState.INVENTORY_TAG,image(6,4,"native-wrong").bytes());rejected(mirror,"SNAPSHOT_INVALID");
    }
    void cleanupCannotBorrowOtherOperationRouteOrTurnAddressIntoAvailableRegistration()throws Exception {
        setup();var plan=cleanup(born.image());routes.put(identity.endpointId(),route);
        var wrong=nativeCancelled(plan);wrong.put(FoodBirthCancellation.TAG,FoodBirthCancellation.create(born.birth(),
                plan.marker().cancellationOperation(),UUID.randomUUID(),plan.marker().requiredWalSequence()).toNbt());
        rejected(wrong,"HEAD_OR_IMAGE_CONFLICT");
        routes.put(identity.endpointId(),new FoodEndpointSaveWitness.Route("minecraft:overworld","chunk",1,0));
        rejected(nativeCancelled(plan),"ROUTE_CHANGE_REQUIRES_MIGRATION");
        assertFalse(available("minecraft:overworld",UUID.randomUUID(),position(identity)));
        assertArrayEquals(plan.encode(),index.cleanupPlan(identity.endpointId()).encode());assertTrue(index.birthAbandoned(identity.endpointId()));
    }
    private NbtCompound nativeBarrel(FoodInventoryImage image,FoodEndpointBirth birth,FoodEndpointReceipt receipt,boolean mirror){
        var n=new NbtCompound();n.putString("id","minecraft:barrel");n.putInt("x",5);n.putInt("y",181);n.putInt("z",3);
        var slots=FoodInventoryImage.readCanonical(image.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10);var items=new NbtList();
        for(int slot=0;slot<27;slot++)if(slots.getCompound(slot).contains("stack")){var stack=slots.getCompound(slot).getCompound("stack").copy();stack.putByte("Slot",(byte)slot);items.add(stack);}
        n.put("Items",items);if(mirror)n.putByteArray(FoodEndpointState.INVENTORY_TAG,image.bytes());
        if(birth!=null)n.put(FoodEndpointBirth.TAG,birth.toNbt());if(receipt!=null)n.put(FoodEndpointReceipt.TAG,receipt.toNbt());return n;
    }
    private OrderedSaveAdmission.Permit authorize(NbtCompound barrel)throws Exception{
        var root=new NbtCompound();root.putInt("xPos",0);root.putInt("zPos",0);var blocks=new NbtList();blocks.add(barrel);root.put("block_entities",blocks);
        return authorizeRoot(root,"chunk");
    }
    private OrderedSaveAdmission.Permit authorizeRoot(NbtCompound root,String storageType)throws Exception{
        var gate=new OrderedSaveAdmission(new OrderedSaveAdmission.Owner(UUID.randomUUID(),"minecraft:overworld",storageType),2,100000,Runnable::run);
        var submission=gate.submit(new OrderedSaveAdmission.Chunk(0,0),UUID.randomUUID(),OrderedSaveAdmission.Kind.SNAPSHOT,FoodSaveAdmissionBridge.encode(root),
                c->new CompletableFuture<>(),c->CompletableFuture.completedFuture(null));
        var ctor=viewClass.getDeclaredConstructor(FoodTransactionJournalIndex.class,Map.class,String.class);ctor.setAccessible(true);
        var view=ctor.newInstance(index,Map.copyOf(routes),"none");
        var method=ownerClass.getDeclaredMethod("authorizeFrozenCapture",OrderedSaveAdmission.Capture.class,viewClass);method.setAccessible(true);
        try {return (OrderedSaveAdmission.Permit)method.invoke(null,submission.capture(),view);}
        catch(InvocationTargetException e){if(e.getCause() instanceof RuntimeException runtime)throw runtime;throw e;}
    }
    private void accepted(NbtCompound n)throws Exception{var permit=authorize(n);assertEquals(index.sequence(),permit.forcedJournalSequence());assertEquals(route.chunkX(),permit.chunk().x());assertEquals(route.chunkZ(),permit.chunk().z());}
    private void rejected(NbtCompound n,String code){var error=assertThrows(IllegalStateException.class,()->authorize(n));assertEquals(code,error.getMessage());}
    private FoodBirthAddressRelease release(FoodBirthCleanupPlan plan)throws Exception{
        var released=new FoodBirthAddressRelease(plan,UUID.randomUUID(),index.sequence()+1);
        append(FoodTransactionWal.Kind.BIRTH_ADDRESS_RELEASED,released.releaseOperation(),released.encode());routes.remove(plan.marker().identity().endpointId());return released;
    }
    private NbtCompound cancelledImage(FoodBirthCleanupPlan plan,FoodInventoryImage current){var n=nativeBarrel(current,null,null,true);n.put(FoodBirthCancellation.TAG,plan.marker().toNbt());return n;}
    void releasedCancellationAllowsCurrentNativeImageButNotMirrorMismatchOrRouteChange()throws Exception{
        setup();var old=born;var plan=cleanup(born.image());release(plan);var current=image(9,1,"after-release-native");
        accepted(cancelledImage(plan,current));assertArrayEquals(old.encode(),index.birthExact(old.birth()).encode());assertArrayEquals(plan.encode(),index.cleanupPlan(old.birth()).encode());
        var mismatch=cancelledImage(plan,current);mismatch.putByteArray(FoodEndpointState.INVENTORY_TAG,plan.image().bytes());rejected(mismatch,"SNAPSHOT_INVALID");
        routes.put(identity.endpointId(),new FoodEndpointSaveWitness.Route("minecraft:overworld","chunk",1,0));
        rejected(cancelledImage(plan,current),"ROUTE_CHANGE_REQUIRES_MIGRATION");assertNull(index.endpoint(identity.endpointId()));
    }
    void releasedAddressIsAvailableOnlyUntilItsNewBirthRegistration()throws Exception{
        setup();var plan=cleanup(born.image());assertFalse(available("minecraft:overworld",UUID.randomUUID(),position(identity)));release(plan);
        assertTrue(available("minecraft:overworld",UUID.randomUUID(),position(identity)));
        var newId=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,city,"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),5,181,3);
        var next=register(newId,image(1,3,"next"));assertFalse(available("minecraft:overworld",UUID.randomUUID(),position(identity)));
        assertTrue(index.birthReleased(born.birth()));assertFalse(index.birthReleased(next.birth()));assertEquals(2,index.birthHistory().size());
    }
    void newBarrelBirthRejectsOldCancellationAfterInstallPinAndOldBirthAlways()throws Exception{
        setup();var old=born;var plan=cleanup(born.image());release(plan);
        var next=register(new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,city,"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),5,181,3),plan.image());
        assertTrue(routes.isEmpty());accepted(nativeCancelled(plan));
        rejected(nativeBarrel(old.image(),old.birth(),null,true),"HEAD_OR_IMAGE_CONFLICT");
        routes.put(next.birth().identity().endpointId(),route);rejected(nativeCancelled(plan),"HEAD_OR_IMAGE_CONFLICT");
        accepted(nativeBarrel(next.image(),next.birth(),null,true));assertArrayEquals(old.encode(),index.birthExact(old.birth()).encode());
        assertEquals(plan.marker().cancellationOperation(),index.birthAbandonmentOperation(old.birth()));assertNotNull(index.releaseFor(plan.marker()));
    }
    private NbtCompound nativeResident(FoodInventoryImage image,FoodEndpointBirth birth,FoodBirthCancellation marker,boolean mirror,UUID id){
        var n=new NbtCompound();n.putString("id","minecraft:villager");n.putUuid("UUID",id);var pos=new NbtList();
        pos.add(net.minecraft.nbt.NbtDouble.of(5));pos.add(net.minecraft.nbt.NbtDouble.of(181));pos.add(net.minecraft.nbt.NbtDouble.of(3));n.put("Pos",pos);
        var slots=FoodInventoryImage.readCanonical(image.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10);var items=new NbtList();
        for(int slot=0;slot<8;slot++)if(slots.getCompound(slot).contains("stack"))items.add(slots.getCompound(slot).getCompound("stack").copy());n.put("Inventory",items);
        if(mirror)n.putByteArray(FoodEndpointState.INVENTORY_TAG,image.bytes());if(birth!=null)n.put(FoodEndpointBirth.TAG,birth.toNbt());if(marker!=null)n.put(FoodBirthCancellation.TAG,marker.toNbt());return n;
    }
    private OrderedSaveAdmission.Permit authorizeResident(NbtCompound resident)throws Exception{
        var root=new NbtCompound();root.putIntArray("Position",new int[]{0,0});var entities=new NbtList();entities.add(resident);root.put("Entities",entities);return authorizeRoot(root,"entities");
    }
    void newResidentIncarnationRejectsOldCancellationAndOldBirthForSameNativeUuid()throws Exception{
        setup();UUID id=UUID.randomUUID();var oldId=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,city,"minecraft:overworld",id,UUID.randomUUID(),5,181,3);
        var image=FoodInventoryImage.capture(new SimpleInventory(8),lookup);var old=register(oldId,image);UUID cancel=UUID.randomUUID();append(FoodTransactionWal.Kind.BIRTH_ABANDONED,cancel,old.encode());
        var plan=new FoodBirthCleanupPlan(FoodBirthCancellation.create(old.birth(),cancel,UUID.randomUUID(),index.sequence()+1),image,new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",0,0));
        append(FoodTransactionWal.Kind.BIRTH_CLEANUP_PREPARED,plan.marker().operationId(),plan.encode());release(plan);
        assertTrue(available("minecraft:overworld",id,new net.minecraft.util.math.BlockPos(70,181,3)));
        var next=register(new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,city,"minecraft:overworld",id,UUID.randomUUID(),5,181,3),image);
        assertFalse(available("minecraft:overworld",id,new net.minecraft.util.math.BlockPos(70,181,3)));assertTrue(routes.isEmpty());
        assertEquals(index.sequence(),authorizeResident(nativeResident(image,null,plan.marker(),true,id)).forcedJournalSequence());
        routes.put(id,plan.route());
        var oldCancel=assertThrows(IllegalStateException.class,()->authorizeResident(nativeResident(image,null,plan.marker(),true,id)));assertEquals("HEAD_OR_IMAGE_CONFLICT",oldCancel.getMessage());
        var oldBirth=assertThrows(IllegalStateException.class,()->authorizeResident(nativeResident(image,old.birth(),null,true,id)));assertEquals("HEAD_OR_IMAGE_CONFLICT",oldBirth.getMessage());
        assertEquals(index.sequence(),authorizeResident(nativeResident(image,next.birth(),null,true,id)).forcedJournalSequence());
        assertEquals(next.birth(),index.birth(id).birth());assertArrayEquals(old.encode(),index.birthExact(old.birth()).encode());assertNotNull(index.releaseFor(plan.marker()));
    }
    void currentUntypedPreinstallSaveDoesNotAcquireNewBirthFinancialAuthority()throws Exception{
        setup();var plan=cleanup(born.image());release(plan);var fresh=image(7,3,"current-untyped");
        var next=register(new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,city,"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),5,181,3),fresh);
        accepted(nativeBarrel(fresh,null,null,false));accepted(nativeBarrel(fresh,next.birth(),null,true));
        var fake=FoodEndpointReceipt.create(journal,next.birth().identity(),0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,fresh.digest(),index.sequence()+1);
        rejected(nativeBarrel(fresh,next.birth(),fake,true),"HEAD_OR_IMAGE_CONFLICT");assertNull(index.endpoint(next.birth().identity().endpointId()));
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.UNKNOWN,index.validateSnapshot(fake,fresh));rejected(nativeCancelled(plan),"HEAD_OR_IMAGE_CONFLICT");
    }
    void forcedReplacementIntentCanSaveExactOldCancellationUntilInstallPinWithoutBirthProof()throws Exception{
        setup();var old=born;var plan=cleanup(born.image());release(plan);
        var next=register(new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,city,"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),5,181,3),plan.image());
        var oldPhysical=nativeCancelled(plan);accepted(oldPhysical);assertTrue(routes.isEmpty());assertNull(index.endpoint(next.birth().identity().endpointId()));
        var root=new NbtCompound();root.putInt("xPos",0);root.putInt("zPos",0);var list=new NbtList();list.add(oldPhysical);root.put("block_entities",list);
        var projected=FoodEndpointSnapshot.capture("minecraft:overworld","chunk",0,0,FoodSaveAdmissionBridge.encode(root),false);
        assertTrue(projected.births().isEmpty());assertTrue(projected.endpoints().isEmpty());assertEquals(1,projected.cancellations().size());
        assertEquals(plan.marker(),projected.cancellations().getFirst().cancellation());
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,index.validateBirthSnapshot(old.birth(),plan.image()));
        var different=cancelledImage(plan,image(7,3,"foreign-preinstall"));rejected(different,"HEAD_OR_IMAGE_CONFLICT");
        routes.put(next.birth().identity().endpointId(),route);rejected(oldPhysical,"HEAD_OR_IMAGE_CONFLICT");accepted(nativeBarrel(next.image(),next.birth(),null,true));
        assertArrayEquals(old.encode(),index.birthExact(old.birth()).encode());assertNotNull(index.releaseFor(plan.marker()));
    }
    void birthForceDoesNotGrantFinancialRightsAndOnlyUnpinnedOldNativeCaptureMayPass()throws Exception{
        setup();accepted(nativeBarrel(image(5,3,"native-old"),null,null,false));assertNull(index.endpoint(identity.endpointId()));assertTrue(index.transactions().isEmpty());
        routes.put(identity.endpointId(),route);rejected(nativeBarrel(born.image(),null,null,false),"MANAGED_RECEIPT_MISSING");
        assertFalse(index.birthHistorical(identity.endpointId()));assertEquals(born.birth(),index.birth(identity.endpointId()).birth());
    }
    void pinnedBirthOnlyRequiresExactFullSlotsComponentsAndNativeMirrorAgreement()throws Exception{
        setup();routes.put(identity.endpointId(),route);accepted(nativeBarrel(born.image(),born.birth(),null,true));
        rejected(nativeBarrel(image(6,4,"real"),born.birth(),null,true),"HEAD_OR_IMAGE_CONFLICT");
        rejected(nativeBarrel(image(5,4,"foreign"),born.birth(),null,true),"HEAD_OR_IMAGE_CONFLICT");
        var mismatch=nativeBarrel(born.image(),born.birth(),null,true);mismatch.putByteArray(FoodEndpointState.INVENTORY_TAG,image(6,4,"real").bytes());rejected(mismatch,"SNAPSHOT_INVALID");
        assertNull(index.endpoint(identity.endpointId()));
    }
    void missingFirstAnchorReceiptExceptionIsExactAndNeverExtendsToBaseline()throws Exception{
        setup();routes.put(identity.endpointId(),route);var a=anchor(born.image());accepted(nativeBarrel(born.image(),born.birth(),null,true));
        rejected(nativeBarrel(image(5,3,"real"),born.birth(),null,true),"MANAGED_RECEIPT_MISSING");
        append(FoodTransactionWal.Kind.ANCHOR_RETIRED,UUID.randomUUID(),new FoodEndpointAnchorRecord(a,born.image(),born.birth()).encode());
        rejected(nativeBarrel(born.image(),born.birth(),null,true),"MANAGED_RECEIPT_MISSING");
        var nextImage=image(5,3,"real");var baseline=FoodEndpointReceipt.create(journal,identity,1,UUID.randomUUID(),UUID.randomUUID(),FoodEndpointReceipt.Phase.BASELINE,a.headHash(),nextImage.digest(),index.sequence()+1);
        append(FoodTransactionWal.Kind.ANCHOR,baseline.operationId(),new FoodEndpointAnchorRecord(baseline,nextImage,born.birth()).encode());
        rejected(nativeBarrel(nextImage,born.birth(),null,true),"MANAGED_RECEIPT_MISSING");accepted(nativeBarrel(nextImage,born.birth(),baseline,true));
    }
    void appliedHeadCannotUseBirthOnlyAndFinancialHeadCannotOmitBirth()throws Exception{
        setup();routes.put(identity.endpointId(),route);var sourceReceipt=anchor(born.image());
        rejected(nativeBarrel(born.image(),null,sourceReceipt,true),"MANAGED_RECEIPT_MISSING");
        var target=new SimpleInventory(8);var targetImage=FoodInventoryImage.capture(target,lookup);var targetId=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,city,"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),4,181,3);
        var targetBirth=FoodEndpointBirth.create(journal,targetId,UUID.randomUUID(),index.sequence()+1);append(FoodTransactionWal.Kind.BIRTH,targetBirth.operationId(),new FoodEndpointBirthRecord(targetBirth,targetImage).encode());
        var targetReceipt=FoodEndpointReceipt.create(journal,targetId,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,targetImage.digest(),index.sequence()+1);
        append(FoodTransactionWal.Kind.ANCHOR,targetReceipt.operationId(),new FoodEndpointAnchorRecord(targetReceipt,targetImage,targetBirth).encode());
        var source=new SimpleInventory(27);born.image().restoreExact(source,lookup);
        var pickup=FoodPickupRecord.plan(journal,UUID.randomUUID(),UUID.randomUUID(),sourceReceipt,targetReceipt,source,target,2,"jev-test",11,lookup).orElseThrow();
        append(FoodTransactionWal.Kind.PREPARE,pickup.transactionId(),pickup.encode());var marker=FoodTransactionJournalIndex.Transition.applied(pickup,index.sequence()+1);
        append(FoodTransactionWal.Kind.COMMIT,pickup.transactionId(),marker.encode());
        rejected(nativeBarrel(born.image(),born.birth(),null,true),"MANAGED_RECEIPT_MISSING");
        append(FoodTransactionWal.Kind.APPLIED,pickup.transactionId(),marker.encode());
        rejected(nativeBarrel(pickup.sourceAfterImage(),born.birth(),null,true),"MANAGED_RECEIPT_MISSING");
        accepted(nativeBarrel(pickup.sourceAfterImage(),born.birth(),marker.source(),true));
        rejected(nativeBarrel(pickup.sourceAfterImage(),null,marker.source(),true),"MANAGED_RECEIPT_MISSING");
    }
    void retiredBirthAllowsCurrentNativeImageButFirstAnchorRequiresItsNewFrozenImage()throws Exception{
        setup();routes.put(identity.endpointId(),route);append(FoodTransactionWal.Kind.BIRTH_RETIRED,UUID.randomUUID(),born.encode());
        var fresh=image(6,2,"current-native");accepted(nativeBarrel(fresh,born.birth(),null,true));assertNull(index.endpoint(identity.endpointId()));
        var a=anchor(fresh);accepted(nativeBarrel(fresh,born.birth(),null,true));
        rejected(nativeBarrel(born.image(),born.birth(),null,true),"MANAGED_RECEIPT_MISSING");
        accepted(nativeBarrel(fresh,born.birth(),a,true));assertArrayEquals(born.image().bytes(),index.birth(identity.endpointId()).image().bytes());
    }
    private boolean available(String dimension,UUID resident,net.minecraft.util.math.BlockPos barrel)throws Exception {
        var method=ownerClass.getDeclaredMethod("registrationAvailable",FoodTransactionJournalIndex.class,String.class,UUID.class,net.minecraft.util.math.BlockPos.class);
        method.setAccessible(true);
        try{return (boolean)method.invoke(null,index,dimension,resident,barrel);}
        catch(InvocationTargetException e){if(e.getCause() instanceof RuntimeException runtime)throw runtime;throw e;}
    }
    private net.minecraft.util.math.BlockPos position(FoodEndpointReceipt.Identity id){return new net.minecraft.util.math.BlockPos(id.x(),id.y(),id.z());}
    private FoodEndpointBirthRecord register(FoodEndpointReceipt.Identity id,FoodInventoryImage image)throws Exception {
        var result=new FoodEndpointBirthRecord(FoodEndpointBirth.create(journal,id,UUID.randomUUID(),index.sequence()+1),image);
        append(FoodTransactionWal.Kind.BIRTH,result.birth().operationId(),result.encode());return result;
    }
    void registrationChecksEveryUnfinishedBirthByNativeAddressIncludingDifferentCities()throws Exception {
        setup();UUID unrelated=UUID.randomUUID();var elsewhere=new net.minecraft.util.math.BlockPos(70,181,3);
        // No singleton recovery or loaded object is supplied: the complete forced index is authoritative.
        assertFalse(available("minecraft:overworld",unrelated,position(identity)));
        assertTrue(available("minecraft:the_nether",unrelated,position(identity)));
        assertTrue(available("minecraft:overworld",unrelated,elsewhere));
        var neighbor=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,UUID.randomUUID(),"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),6,181,3);
        register(neighbor,image(0,1,"neighbor"));
        assertFalse(available("minecraft:overworld",unrelated,position(neighbor)));
        assertFalse(available("minecraft:overworld",unrelated,position(identity)));
        var resident=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,UUID.randomUUID(),"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),99,181,99);
        register(resident,FoodInventoryImage.capture(new SimpleInventory(8),lookup));
        assertFalse(available("minecraft:overworld",resident.endpointId(),elsewhere));
        assertTrue(available("minecraft:the_end",resident.endpointId(),elsewhere));
        assertTrue(available("minecraft:overworld",unrelated,elsewhere));
    }
    void registrationDistinguishesHistoricalBirthAndFinancialAnchorFromPendingRegistration()throws Exception {
        setup();UUID unrelated=UUID.randomUUID();var elsewhere=new net.minecraft.util.math.BlockPos(70,181,3);
        assertFalse(available("minecraft:overworld",unrelated,position(identity)));
        append(FoodTransactionWal.Kind.BIRTH_RETIRED,UUID.randomUUID(),born.encode());
        assertTrue(available("minecraft:overworld",unrelated,position(identity)));
        var currentImage=image(2,3,"new-native");var receipt=anchor(currentImage);
        assertFalse(available("minecraft:overworld",unrelated,position(identity)));
        assertTrue(available("minecraft:overworld",unrelated,elsewhere));
        append(FoodTransactionWal.Kind.ANCHOR_RETIRED,UUID.randomUUID(),new FoodEndpointAnchorRecord(receipt,currentImage,born.birth()).encode());
        assertTrue(available("minecraft:overworld",unrelated,position(identity)));
        // A new nonhistorical BASELINE becomes excluded again, independently of the retired birth.
        var next=FoodEndpointReceipt.create(journal,identity,1,UUID.randomUUID(),UUID.randomUUID(),FoodEndpointReceipt.Phase.BASELINE,
                receipt.headHash(),currentImage.digest(),index.sequence()+1);
        append(FoodTransactionWal.Kind.ANCHOR,next.operationId(),new FoodEndpointAnchorRecord(next,currentImage,born.birth()).encode());
        assertFalse(available("minecraft:overworld",unrelated,position(identity)));
        assertTrue(available("minecraft:overworld",unrelated,elsewhere));
    }
    void activeTransferBlocksEvenUnrelatedRegistrationsUntilDurableAbort()throws Exception {
        setup();var sourceReceipt=anchor(born.image());
        var targetId=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,city,"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),4,181,3);
        var targetInventory=new SimpleInventory(8);var targetImage=FoodInventoryImage.capture(targetInventory,lookup);
        var targetBorn=register(targetId,targetImage);
        var targetReceipt=FoodEndpointReceipt.create(journal,targetId,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,
                FoodEndpointReceipt.ZERO_HASH,targetImage.digest(),index.sequence()+1);
        append(FoodTransactionWal.Kind.ANCHOR,targetReceipt.operationId(),new FoodEndpointAnchorRecord(targetReceipt,targetImage,targetBorn.birth()).encode());
        UUID unrelated=UUID.randomUUID();var elsewhere=new net.minecraft.util.math.BlockPos(70,181,3);
        assertTrue(available("minecraft:overworld",unrelated,elsewhere));
        assertFalse(available("minecraft:overworld",targetId.endpointId(),elsewhere));
        var sourceInventory=new SimpleInventory(27);born.image().restoreExact(sourceInventory,lookup);
        var record=FoodPickupRecord.plan(journal,UUID.randomUUID(),UUID.randomUUID(),sourceReceipt,targetReceipt,
                sourceInventory,targetInventory,1,"jev-test",3,lookup).orElseThrow();
        append(FoodTransactionWal.Kind.PREPARE,record.transactionId(),record.encode());
        assertEquals(1,index.activeCount());assertFalse(available("minecraft:overworld",unrelated,elsewhere));
        assertFalse(available("minecraft:the_nether",unrelated,elsewhere));
        append(FoodTransactionWal.Kind.ABORT,record.transactionId(),FoodTransactionJournalIndex.Transition.abort(record).encode());
        assertEquals(0,index.activeCount());assertTrue(available("minecraft:overworld",unrelated,elsewhere));
        assertTrue(available("minecraft:overworld",targetId.endpointId(),position(identity)));
    }
    private record Candidate(UUID endpoint,long sequence) {}
    private List<Candidate> candidates(boolean birth,long cursor)throws Exception {
        var method=ownerClass.getDeclaredMethod("registrationCandidates",FoodTransactionJournalIndex.class,boolean.class,long.class);method.setAccessible(true);
        final List<?> raw;
        try{raw=(List<?>)method.invoke(null,index,birth,cursor);}catch(InvocationTargetException e){throw new AssertionError(e.getCause());}
        var out=new ArrayList<Candidate>();
        for(var value:raw){var endpoint=value.getClass().getDeclaredMethod("endpoint");var sequence=value.getClass().getDeclaredMethod("sequence");
            endpoint.setAccessible(true);sequence.setAccessible(true);out.add(new Candidate((UUID)endpoint.invoke(value),(long)sequence.invoke(value)));}
        return out;
    }
    private FoodEndpointReceipt.Identity anotherBarrel(int x) {
        return new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,UUID.randomUUID(),"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),x,181,3);
    }
    void candidatePagingIsBoundedUniqueAndVisitsAllPendingWithoutSingletonKnowledge()throws Exception {
        setup();var expected=new LinkedHashMap<UUID,Long>();expected.put(identity.endpointId(),born.birth().requiredWalSequence());
        for(int i=0;i<17;i++){var record=register(anotherBarrel(20+i),image(0,1,"queued"));expected.put(record.birth().identity().endpointId(),record.birth().requiredWalSequence());}
        var seen=new HashSet<UUID>();long cursor=0;
        for(int turn=0;turn<3;turn++) {
            var page=candidates(true,cursor);assertEquals(8,page.size());assertEquals(8,page.stream().map(Candidate::endpoint).distinct().count());
            for(var c:page){assertEquals(expected.get(c.endpoint()).longValue(),c.sequence());seen.add(c.endpoint());}
            cursor=page.getLast().sequence();
        }
        assertEquals(expected.keySet(),seen);assertTrue(candidates(false,0).isEmpty());
    }
    void candidateCursorWrapsStrictlyAfterCursorAndIncludesOldestAgain()throws Exception {
        setup();var second=register(anotherBarrel(20),image(0,1,"second"));var third=register(anotherBarrel(21),image(0,1,"third"));
        var a=new Candidate(identity.endpointId(),born.birth().requiredWalSequence());
        var b=new Candidate(second.birth().identity().endpointId(),second.birth().requiredWalSequence());
        var c=new Candidate(third.birth().identity().endpointId(),third.birth().requiredWalSequence());
        assertEquals(List.of(a,b,c),candidates(true,0));
        assertEquals(List.of(b,c,a),candidates(true,a.sequence()));
        assertEquals(List.of(c,a,b),candidates(true,b.sequence()));
        assertEquals(List.of(a,b,c),candidates(true,c.sequence()));
        assertEquals(List.of(a,b,c),candidates(true,Long.MAX_VALUE));
    }
    void candidateCategoriesExcludeHistoricalAndActiveFinancialEndpointsIndependently()throws Exception {
        setup();var pending=register(anotherBarrel(20),image(0,1,"pending"));
        var retired=register(anotherBarrel(21),image(0,1,"retired"));append(FoodTransactionWal.Kind.BIRTH_RETIRED,UUID.randomUUID(),retired.encode());
        var sourceReceipt=anchor(born.image());
        assertEquals(List.of(new Candidate(pending.birth().identity().endpointId(),pending.birth().requiredWalSequence())),candidates(true,0));
        assertEquals(List.of(new Candidate(identity.endpointId(),sourceReceipt.requiredWalSequence())),candidates(false,0));
        var targetId=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,city,"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),4,181,3);
        var targetInventory=new SimpleInventory(8);var targetImage=FoodInventoryImage.capture(targetInventory,lookup);var targetBorn=register(targetId,targetImage);
        var targetReceipt=FoodEndpointReceipt.create(journal,targetId,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,targetImage.digest(),index.sequence()+1);
        append(FoodTransactionWal.Kind.ANCHOR,targetReceipt.operationId(),new FoodEndpointAnchorRecord(targetReceipt,targetImage,targetBorn.birth()).encode());
        assertEquals(List.of(new Candidate(identity.endpointId(),sourceReceipt.requiredWalSequence()),new Candidate(targetId.endpointId(),targetReceipt.requiredWalSequence())),candidates(false,0));
        var sourceInventory=new SimpleInventory(27);born.image().restoreExact(sourceInventory,lookup);
        var record=FoodPickupRecord.plan(journal,UUID.randomUUID(),UUID.randomUUID(),sourceReceipt,targetReceipt,sourceInventory,targetInventory,1,"jev-test",3,lookup).orElseThrow();
        append(FoodTransactionWal.Kind.PREPARE,record.transactionId(),record.encode());
        assertTrue(candidates(false,0).isEmpty());assertEquals(List.of(new Candidate(pending.birth().identity().endpointId(),pending.birth().requiredWalSequence())),candidates(true,0));
        append(FoodTransactionWal.Kind.ABORT,record.transactionId(),FoodTransactionJournalIndex.Transition.abort(record).encode());
        assertTrue(candidates(false,0).isEmpty());
    }
    void abandonedPhysicalTagCanPersistWithoutFinancialOrIdentityAuthority()throws Exception {
        setup();routes.put(identity.endpointId(),route);
        append(FoodTransactionWal.Kind.BIRTH_ABANDONED,UUID.randomUUID(),born.encode());
        accepted(nativeBarrel(born.image(),born.birth(),null,true));
        assertEquals(FoodTransactionJournalIndex.SnapshotMatch.CONFLICT,index.validateBirthSnapshot(born.birth(),born.image()));
        assertNull(index.endpoint(identity.endpointId()));assertTrue(index.transactions().isEmpty());
        assertFalse(index.birthHistorical(identity.endpointId()));assertTrue(index.birthAbandoned(identity.endpointId()));
        // Explicit proof remains necessary before removing a pinned identity, even after revocation.
        rejected(nativeBarrel(born.image(),null,null,false),"MANAGED_RECEIPT_MISSING");
    }
    void abandonedEvidenceCannotChangeSlotsOrAcquireFinancialReceipt()throws Exception {
        setup();append(FoodTransactionWal.Kind.BIRTH_ABANDONED,UUID.randomUUID(),born.encode());
        accepted(nativeBarrel(image(0,2,"current-untagged"),null,null,false));
        rejected(nativeBarrel(image(6,4,"real"),born.birth(),null,true),"HEAD_OR_IMAGE_CONFLICT");
        var r=FoodEndpointReceipt.create(journal,identity,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,
                FoodEndpointReceipt.ZERO_HASH,born.image().digest(),index.sequence()+1);
        rejected(nativeBarrel(born.image(),born.birth(),r,true),"HEAD_OR_IMAGE_CONFLICT");
        assertNull(index.endpoint(identity.endpointId()));
    }
    void abandonedAddressStaysBlockedWhileUnrelatedCandidateRemainsRecoverable()throws Exception {
        setup();append(FoodTransactionWal.Kind.BIRTH_ABANDONED,UUID.randomUUID(),born.encode());
        var next=register(anotherBarrel(20),image(0,1,"other"));
        assertEquals(List.of(new Candidate(next.birth().identity().endpointId(),next.birth().requiredWalSequence())),candidates(true,0));
        assertFalse(available("minecraft:overworld",UUID.randomUUID(),position(identity)));
        assertTrue(available("minecraft:overworld",UUID.randomUUID(),new net.minecraft.util.math.BlockPos(70,181,3)));
        assertTrue(index.birthAbandoned(identity.endpointId()));
    }
}
