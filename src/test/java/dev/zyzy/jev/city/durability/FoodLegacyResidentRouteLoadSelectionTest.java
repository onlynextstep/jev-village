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

class FoodLegacyResidentRouteLoadSelectionTest {
    private void run(String name)throws Throwable{MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodLegacyResidentRouteLoadSelectionTestChecks",name);}
    @Test void originalLegacyBoundNativeLoadsWithoutBirthAndSuppressesKnownOtherRoute()throws Throwable{run("originalLegacyBoundNativeLoadsWithoutBirthAndSuppressesKnownOtherRoute");}
    @Test void preparedLegacyFallbackUsesOnlyActualSourceAndPreservesItsNativeComponents()throws Throwable{run("preparedLegacyFallbackUsesOnlyActualSourceAndPreservesItsNativeComponents");}
    @Test void legacyDestinationMustCarryExactInheritedOriginAndCurrentReceipt()throws Throwable{run("legacyDestinationMustCarryExactInheritedOriginAndCurrentReceipt");}
    @Test void legacyRawBirthAndInventoryMismatchFailWithoutMutatingEitherInput()throws Throwable{run("legacyRawBirthAndInventoryMismatchFailWithoutMutatingEitherInput");}
    @Test void legacyPassengerAndDuplicateOriginalRemainRejected()throws Throwable{run("legacyPassengerAndDuplicateOriginalRemainRejected");}
    @Test void savedLegacyMissingDestinationCannotReviveOriginalSource()throws Throwable{run("savedLegacyMissingDestinationCannotReviveOriginalSource");}
    @Test void legacyRetirementRequiresIntentAndThenRejectsOldMarkerWithoutInventingBirth()throws Throwable{run("legacyRetirementRequiresIntentAndThenRejectsOldMarkerWithoutInventingBirth");}
    @Test void originalLegacyCurrentReceiptMayAdvanceAfterRetirementAndKeepsImmutableOrigin()throws Throwable{run("originalLegacyCurrentReceiptMayAdvanceAfterRetirementAndKeepsImmutableOrigin");}
}

/** Real MC codecs and forced WAL/index replay; deliberately not game/disk evidence. */
class FoodLegacyResidentRouteLoadSelectionTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();}
    private final UUID journal=UUID.randomUUID(),city=UUID.randomUUID(),session=UUID.randomUUID();
    private final FoodEndpointReceipt.Identity sourceId=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.BARREL,city,"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),2,64,2);
    private final FoodEndpointReceipt.Identity residentId=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,city,"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),3,64,3);
    private final FoodEndpointSaveWitness.Route from=new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",0,0),to=new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",1,0);
    private FoodTransactionJournalIndex index=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal,List.of()),lookup);
    private FoodEndpointReceipt receipt;private FoodInventoryImage image;private FoodLegacyResidentRouteOrigin origin;
    private FoodEndpointRouteHead head;private FoodResidentMigrationPlan plan;private FoodResidentMigrationSaved saved;
    private void append(FoodTransactionWal.Kind kind,UUID operation,byte[] payload){var event=FoodTransactionWal.Event.capture(kind,operation,null,payload);long seq=index.sequence()+1;
        String body=seq+"|"+kind+"|"+operation+"|none|"+event.payload()+"|"+index.headHash();
        index=index.acceptForced(new FoodTransactionWal.Frame(seq,index.headHash(),FoodResidentMigrationPlan.digest(body.getBytes(StandardCharsets.US_ASCII)),event),lookup);}
    private void setup(){
        append(FoodTransactionWal.Kind.OWNER_OPEN,UUID.randomUUID(),new byte[0]);
        var source=new SimpleInventory(27);var carrot=new ItemStack(Items.CARROT,5);var component=new NbtCompound();component.putString("origin","legacy-original-component");carrot.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(component));source.setStack(5,carrot);
        var target=new SimpleInventory(8);var sourceImage=FoodInventoryImage.capture(source,lookup);var targetImage=FoodInventoryImage.capture(target,lookup);
        var sourceAnchor=FoodEndpointReceipt.create(journal,sourceId,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,sourceImage.digest(),2);
        append(FoodTransactionWal.Kind.ANCHOR,sourceAnchor.operationId(),new FoodEndpointAnchorRecord(sourceAnchor,sourceImage).encode());
        var targetAnchor=FoodEndpointReceipt.create(journal,residentId,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,targetImage.digest(),3);
        append(FoodTransactionWal.Kind.ANCHOR,targetAnchor.operationId(),new FoodEndpointAnchorRecord(targetAnchor,targetImage).encode());
        var pickup=FoodPickupRecord.plan(journal,UUID.randomUUID(),UUID.randomUUID(),sourceAnchor,targetAnchor,source,target,1,"jev-test",71,lookup).orElseThrow();
        append(FoodTransactionWal.Kind.PREPARE,pickup.transactionId(),pickup.encode());var transition=FoodTransactionJournalIndex.Transition.applied(pickup,5);
        append(FoodTransactionWal.Kind.COMMIT,pickup.transactionId(),transition.encode());append(FoodTransactionWal.Kind.APPLIED,pickup.transactionId(),transition.encode());append(FoodTransactionWal.Kind.SEALED,pickup.transactionId(),transition.encode());
        receipt=transition.target();image=pickup.targetAfterImage();assertEquals(7,index.sequence());assertNull(index.birth(residentId.endpointId()));
        append(FoodTransactionWal.Kind.OWNER_OPEN,UUID.randomUUID(),FoodTransactionJournalIndex.birthOwnerPayload());
        var original=resident(from);var raw=FoodResidentMigrationPlan.canonicalResidentNbt(original);
        origin=new FoodLegacyResidentRouteOrigin(receipt,from,image,7,"a".repeat(64),FoodResidentMigrationPlan.digest(raw),"b".repeat(64),2,1,UUID.randomUUID(),UUID.randomUUID(),9);
        head=new FoodEndpointRouteHead(null,receipt,image,residentId.endpointId(),from,1,origin.operationId(),9,origin);append(FoodTransactionWal.Kind.LEGACY_ROUTE_BOUND,head.operationId(),head.encode());
        plan=new FoodResidentMigrationPlan(head,null,receipt,image,residentId.endpointId(),from,to,2,UUID.randomUUID(),10,FoodResidentMigrationPlan.canonicalResidentNbt(resident(to)),origin);
    }
    private NbtCompound resident(FoodEndpointSaveWitness.Route route){var n=new NbtCompound();n.putString("id","minecraft:villager");n.putUuid("UUID",residentId.endpointId());
        var pos=new NbtList();pos.add(NbtDouble.of(route.chunkX()*16+3));pos.add(NbtDouble.of(64));pos.add(NbtDouble.of(route.chunkZ()*16+3));n.put("Pos",pos);
        n.put(FoodEndpointReceipt.TAG,receipt.toNbt());n.putByteArray(FoodEndpointState.INVENTORY_TAG,image.bytes());var items=new NbtList();var slots=FoodInventoryImage.readCanonical(image.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10);
        for(int i=0;i<8;i++)if(slots.getCompound(i).contains("stack"))items.add(slots.getCompound(i).getCompound("stack").copy());n.put("Inventory",items);n.putFloat("Health",9);n.putString("CustomName","legacy-native-state");return n;}
    private NbtCompound chunk(FoodEndpointSaveWitness.Route route,NbtCompound...nodes){var n=new NbtCompound();n.putIntArray("Position",new int[]{route.chunkX(),route.chunkZ()});var nodesList=new NbtList();for(var node:nodes)nodesList.add(node);n.put("Entities",nodesList);return n;}
    private NbtCompound destination(){var n=resident(to);n.put(FoodResidentMigrationMarker.TAG,plan.marker().toNbt());return n;}
    private Optional<NbtCompound> select(FoodEndpointSaveWitness.Route requested,Optional<NbtCompound> raw,Optional<NbtCompound> pair){
        return FoodResidentRouteLoadSelection.select(requested,raw,pair==null?Map.of():Map.of(requested.equals(from)?to:from,pair),index);}
    private void prepare(){append(FoodTransactionWal.Kind.MIGRATION_PREPARED,plan.operationId(),plan.encode());}
    private FoodResidentMigrationSaved.SaveProof proof(FoodEndpointSaveWitness.Route route,String digest){return new FoodResidentMigrationSaved.SaveProof(session,UUID.randomUUID(),route,digest,digest,3,4);}
    private void saved(){saved=new FoodResidentMigrationSaved(plan.headHash(),plan.operationId(),proof(to,"c".repeat(64)),new FoodResidentMigrationSaved.AbsenceManifest(from,18,OrderedSaveAdmission.Kind.DELETION,0,"d".repeat(64),"e".repeat(64),Set.of(residentId.endpointId())),index.sequence()+1);append(FoodTransactionWal.Kind.MIGRATION_DEST_SAVED,plan.operationId(),saved.encode());}
    private void seal(){long seq=index.sequence()+1;var current=new FoodEndpointRouteHead(null,receipt,image,residentId.endpointId(),to,2,plan.operationId(),seq,origin);
        var seal=new FoodResidentMigrationSeal(saved.headHash(),plan.operationId(),saved.destination(),proof(from,saved.absence().snapshotDigest()),new FoodResidentMigrationSeal.FenceProof(UUID.randomUUID(),UUID.randomUUID(),from,2,18),current,seq);
        append(FoodTransactionWal.Kind.MIGRATION_SEALED,plan.operationId(),seal.encode());}
    private void reject(FoodEndpointSaveWitness.Route route,NbtCompound raw,Optional<NbtCompound> pair){var untouched=raw.copy();var pairedCopy=pair==null?null:pair.map(NbtCompound::copy);
        assertThrows(IllegalArgumentException.class,()->select(route,Optional.of(raw),pair));assertEquals(untouched,raw);assertEquals(pairedCopy,pair);}
    void originalLegacyBoundNativeLoadsWithoutBirthAndSuppressesKnownOtherRoute(){setup();var input=chunk(from,resident(from));var before=input.copy();
        var selected=select(from,Optional.of(input),null).orElseThrow();assertEquals(input,selected);assertEquals(before,input);assertFalse(selected.getList("Entities",10).getCompound(0).contains(FoodEndpointBirth.TAG));assertNull(index.birth(residentId.endpointId()));
        var obsolete=chunk(to,resident(to));assertTrue(select(to,Optional.of(obsolete),null).orElseThrow().getList("Entities",10).isEmpty());assertEquals(1,obsolete.getList("Entities",10).size());}
    void preparedLegacyFallbackUsesOnlyActualSourceAndPreservesItsNativeComponents(){setup();prepare();var source=chunk(from,resident(from));var unchanged=source.copy();
        var selected=select(to,Optional.empty(),Optional.of(source)).orElseThrow();var n=selected.getList("Entities",10).getCompound(0);assertEquals(unchanged,source);assertEquals(9,n.getFloat("Health"));assertEquals("legacy-native-state",n.getString("CustomName"));
        assertFalse(n.contains(FoodEndpointBirth.TAG));assertEquals(plan.marker(),FoodResidentMigrationMarker.fromNbt(n.get(FoodResidentMigrationMarker.TAG)));assertEquals(origin,FoodResidentMigrationMarker.fromNbt(n.get(FoodResidentMigrationMarker.TAG)).legacyOrigin());assertArrayEquals(image.bytes(),n.getByteArray(FoodEndpointState.INVENTORY_TAG));
        assertTrue(select(from,Optional.of(source),Optional.empty()).orElseThrow().getList("Entities",10).isEmpty());assertThrows(IllegalArgumentException.class,()->select(to,Optional.empty(),Optional.empty()));}
    void legacyDestinationMustCarryExactInheritedOriginAndCurrentReceipt(){setup();prepare();var source=chunk(from,resident(from));var valid=chunk(to,destination());assertEquals(valid,select(to,Optional.of(valid),Optional.of(source)).orElseThrow());
        var different=new FoodLegacyResidentRouteOrigin(origin.receipt(),origin.route(),origin.image(),origin.sealedWalSequence(),"f".repeat(64),origin.residentNbtDigest(),origin.scanManifestDigest(),origin.scannedChunks(),origin.matchingResidents(),origin.readSession(),origin.operationId(),origin.requiredWalSequence());
        var bad=valid.copy();bad.getList("Entities",10).getCompound(0).put(FoodResidentMigrationMarker.TAG,new FoodResidentMigrationMarker(null,receipt,residentId.endpointId(),plan.operationId(),plan.epoch(),plan.headHash(),different).toNbt());reject(to,bad,Optional.of(source));
        var changed=valid.copy();var other=FoodEndpointReceipt.create(journal,residentId,receipt.revision()+1,UUID.randomUUID(),UUID.randomUUID(),FoodEndpointReceipt.Phase.APPLIED,receipt.headHash(),image.digest(),20);changed.getList("Entities",10).getCompound(0).put(FoodEndpointReceipt.TAG,other.toNbt());reject(to,changed,Optional.of(source));}
    void legacyRawBirthAndInventoryMismatchFailWithoutMutatingEitherInput(){setup();prepare();var source=chunk(from,resident(from));var bad=chunk(to,destination());bad.getList("Entities",10).getCompound(0).put(FoodEndpointBirth.TAG,FoodEndpointBirth.create(journal,residentId,UUID.randomUUID(),1).toNbt());reject(to,bad,Optional.of(source));
        var badNative=source.copy();badNative.getList("Entities",10).getCompound(0).getList("Inventory",10).getCompound(0).putInt("count",2);reject(to,chunk(to),Optional.of(badNative));
        var badMirror=source.copy();badMirror.getList("Entities",10).getCompound(0).putByteArray(FoodEndpointState.INVENTORY_TAG,FoodInventoryImage.capture(new SimpleInventory(8),lookup).bytes());reject(to,chunk(to),Optional.of(badMirror));}
    void legacyPassengerAndDuplicateOriginalRemainRejected(){setup();prepare();var raw=chunk(from,resident(from),resident(from));reject(from,raw,Optional.empty());
        var boat=new NbtCompound();boat.putString("id","minecraft:boat");boat.putUuid("UUID",UUID.randomUUID());var passengers=new NbtList();passengers.add(resident(from));boat.put("Passengers",passengers);reject(from,chunk(from,boat),Optional.empty());}
    void savedLegacyMissingDestinationCannotReviveOriginalSource(){setup();prepare();saved();var source=chunk(from,resident(from));reject(to,chunk(to),Optional.of(source));}
    private FoodResidentMarkerRetirementPlan retirement(){return new FoodResidentMarkerRetirementPlan(index.routeHead(residentId.endpointId()),null,receipt,image,plan.marker(),UUID.randomUUID(),index.sequence()+1,origin);}
    private void retirementSeal(FoodResidentMarkerRetirementPlan retirement){var proof=proof(to,"f".repeat(64));var fence=new FoodResidentMigrationSeal.FenceProof(UUID.randomUUID(),UUID.randomUUID(),to,3,19);
        var seal=new FoodResidentMarkerRetirementSeal(retirement.headHash(),retirement.operationId(),proof,fence,index.sequence()+1);append(FoodTransactionWal.Kind.MIGRATION_MARKER_RETIRED,retirement.operationId(),seal.encode());}
    void legacyRetirementRequiresIntentAndThenRejectsOldMarkerWithoutInventingBirth(){setup();prepare();saved();seal();var original=chunk(to,destination());assertEquals(original,select(to,Optional.of(original),null).orElseThrow());
        var clean=chunk(to,resident(to));reject(to,clean,null);var retirement=retirement();append(FoodTransactionWal.Kind.MIGRATION_MARKER_RETIRE_PREPARED,retirement.operationId(),retirement.encode());assertEquals(clean,select(to,Optional.of(clean),null).orElseThrow());
        retirementSeal(retirement);reject(to,original,null);var selected=select(to,Optional.of(clean),null).orElseThrow();assertFalse(selected.getList("Entities",10).getCompound(0).contains(FoodEndpointBirth.TAG));assertNull(index.birth(residentId.endpointId()));assertEquals(receipt,index.endpoint(residentId.endpointId()).receipt());}
    void originalLegacyCurrentReceiptMayAdvanceAfterRetirementAndKeepsImmutableOrigin(){setup();prepare();saved();seal();var retirement=retirement();append(FoodTransactionWal.Kind.MIGRATION_MARKER_RETIRE_PREPARED,retirement.operationId(),retirement.encode());retirementSeal(retirement);
        var baseline=FoodEndpointReceipt.create(journal,residentId,receipt.revision()+1,UUID.randomUUID(),UUID.randomUUID(),FoodEndpointReceipt.Phase.BASELINE,receipt.headHash(),image.digest(),index.sequence()+1);
        append(FoodTransactionWal.Kind.ANCHOR,baseline.operationId(),new FoodEndpointAnchorRecord(baseline,image).encode());append(FoodTransactionWal.Kind.ANCHOR_RETIRED,UUID.randomUUID(),new FoodEndpointAnchorRecord(baseline,image).encode());receipt=baseline;
        var current=chunk(to,resident(to));assertEquals(current,select(to,Optional.of(current),null).orElseThrow());assertEquals(origin,index.routeHead(residentId.endpointId()).legacyOrigin());assertNotEquals(origin.receipt(),receipt);assertNull(index.birth(residentId.endpointId()));}
}
