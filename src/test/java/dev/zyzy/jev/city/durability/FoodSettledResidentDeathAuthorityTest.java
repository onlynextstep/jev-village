package dev.zyzy.jev.city.durability;

import java.util.*;
import java.security.MessageDigest;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.registry.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodSettledResidentDeathAuthorityTest {
    private void run(String method)throws Throwable { MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodSettledResidentDeathAuthorityChecks",method); }
    @Test void sealedAppliedKeepsActualConsumedInventory()throws Throwable { run("sealedAppliedKeepsActualConsumedInventory"); }
    @Test void forcedBaselineUsesExactCurrentImageAndSealedAncestor()throws Throwable { run("forcedBaselineUsesExactCurrentImageAndSealedAncestor"); }
    @Test void baselineAfterConsumptionDiesWithoutRevertingOrRefilling()throws Throwable { run("baselineAfterConsumptionDiesWithoutRevertingOrRefilling"); }
    @Test void originalAnchorAndUnforcedBaselineCannotBeDeathAuthority()throws Throwable { run("originalAnchorAndUnforcedBaselineCannotBeDeathAuthority"); }
    @Test void activeOrdinaryOwnerAndObsoleteAppliedAreRejected()throws Throwable { run("activeOrdinaryOwnerAndObsoleteAppliedAreRejected"); }
    @Test void wrongJournalIdentityComponentsAndSlotCountAreRejected()throws Throwable { run("wrongJournalIdentityComponentsAndSlotCountAreRejected"); }
    @Test void repeatedMetadataBaselinesRetainDirectSealedAncestry()throws Throwable { run("repeatedMetadataBaselinesRetainDirectSealedAncestry"); }
}

/** Real registry codecs and forced-frame replay. No native IO or death execution. */
class FoodSettledResidentDeathAuthorityChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    static void initializeRegistries(){FoodSourceScatterTestChecks.initializeRegistries();lookup=BuiltinRegistries.createWrapperLookup();}
    private static FoodInventoryImage empty(int size){return FoodInventoryImage.fromStacks(Collections.nCopies(size,ItemStack.EMPTY),lookup);}
    private static FoodInventoryImage carrots(int count){var s=new ArrayList<ItemStack>(Collections.nCopies(8,ItemStack.EMPTY));if(count>0)s.set(0,new ItemStack(Items.CARROT,count));return FoodInventoryImage.fromStacks(s,lookup);}
    private static final class F {
        final FoodSourceScatterTestChecks.F f=new FoodSourceScatterTestChecks.F();
        final FoodEndpointReceipt.Identity id=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,f.city,f.id.dimension(),UUID.randomUUID(),UUID.randomUUID(),8,64,8);
        final FoodEndpointBirth birth; final FoodEndpointReceipt anchor;
        final FoodEndpointSaveWitness.Route route=new FoodEndpointSaveWitness.Route(f.id.dimension(),"entities",0,0);
        final FoodPickupRecord pickup; final FoodTransactionJournalIndex.Transition commit;
        F(){
            birth=FoodEndpointBirth.create(f.journal,id,UUID.randomUUID(),f.next());
            f.append(FoodTransactionWal.Kind.BIRTH,birth.operationId(),null,new FoodEndpointBirthRecord(birth,empty(8)).encode());
            anchor=FoodEndpointReceipt.create(f.journal,id,0,UUID.randomUUID(),null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,empty(8).digest(),f.next());
            f.append(FoodTransactionWal.Kind.ANCHOR,anchor.operationId(),null,new FoodEndpointAnchorRecord(anchor,empty(8),birth).encode());
            // The shared scatter fixture has retired its original source anchor.
            // Ordinary PREPARE needs a real fresh baseline, not historical cargo.
            var sourceOp=UUID.randomUUID();
            var sourceBefore=FoodEndpointReceipt.create(f.journal,f.id,f.before.revision()+1,sourceOp,sourceOp,FoodEndpointReceipt.Phase.BASELINE,f.before.headHash(),f.source.digest(),f.next());
            f.append(FoodTransactionWal.Kind.ANCHOR,sourceOp,null,new FoodEndpointAnchorRecord(sourceBefore,f.source,f.birth).encode());
            var after=new ArrayList<>(f.source.decodeStacks(lookup));after.set(0,new ItemStack(Items.CARROT,4));
            pickup=FoodPickupRecord.create(f.journal,UUID.randomUUID(),UUID.randomUUID(),sourceBefore,anchor,f.source,FoodInventoryImage.fromStacks(after,lookup),empty(8),carrots(1),0,0,1,"jev-test",0,lookup);
            f.append(FoodTransactionWal.Kind.PREPARE,pickup.transactionId(),null,pickup.encode());
            commit=FoodTransactionJournalIndex.Transition.applied(pickup,f.next());
            f.append(FoodTransactionWal.Kind.COMMIT,pickup.transactionId(),null,commit.encode());
            f.append(FoodTransactionWal.Kind.APPLIED,pickup.transactionId(),null,commit.encode());
            f.append(FoodTransactionWal.Kind.SEALED,pickup.transactionId(),null,commit.encode());
            var head=new FoodEndpointRouteHead(birth,commit.target(),carrots(1),id.endpointId(),route,1,UUID.randomUUID(),f.next());
            f.append(FoodTransactionWal.Kind.ROUTE_BOUND,head.operationId(),null,head.encode());
        }
        FoodEndpointReceipt baseline(FoodInventoryImage actual){
            var before=f.index.endpoint(id.endpointId()).receipt();UUID op=UUID.randomUUID();
            var r=FoodEndpointReceipt.create(f.journal,id,before.revision()+1,op,op,FoodEndpointReceipt.Phase.BASELINE,before.headHash(),actual.digest(),f.next());
            f.append(FoodTransactionWal.Kind.ANCHOR,op,null,new FoodEndpointAnchorRecord(r,actual,birth).encode());return r;
        }
        FoodResidentDeathPlan death(FoodEndpointReceipt before,FoodInventoryImage current){
            var n=new NbtCompound();n.putString("id","minecraft:villager");n.putUuid("UUID",id.endpointId());n.putFloat("Health",0);n.putShort("DeathTime",(short)20);
            var p=new NbtList();p.add(NbtDouble.of(8.5));p.add(NbtDouble.of(64));p.add(NbtDouble.of(8.5));n.put("Pos",p);
            n.put(FoodEndpointBirth.TAG,birth.toNbt());n.put(FoodEndpointReceipt.TAG,before.toNbt());n.putByteArray(FoodEndpointState.INVENTORY_TAG,current.bytes());
            var inventory=new NbtList();for(var v:FoodInventoryImage.readCanonical(current.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10)){var slot=(NbtCompound)v;if(slot.contains("stack",10))inventory.add(slot.getCompound("stack").copy());}n.put("Inventory",inventory);
            UUID op=UUID.randomUUID();var destroyed=FoodEndpointReceipt.create(f.journal,id,before.revision()+1,op,before.transactionId(),FoodEndpointReceipt.Phase.DESTROYED,before.headHash(),current.digest(),f.next());
            return new FoodResidentDeathPlan(f.index.routeHead(id.endpointId()),before,destroyed,current,op,20,f.next(),FoodResidentDeathPlan.canonicalResidentNbt(n));
        }
        void sealDeath(FoodResidentDeathPlan p){
            f.append(FoodTransactionWal.Kind.RESIDENT_DEATH_PREPARED,p.operationId(),p.parentTransactionId(),p.encode());
            var chunk=new NbtCompound();chunk.putIntArray("Position",new int[]{0,0});chunk.put("Entities",new NbtList());
            byte[] raw;try{raw=FoodSaveAdmissionBridge.encodeNative(chunk);}catch(java.io.IOException e){throw new IllegalArgumentException(e);}
            String sha=FoodEndpointSaveWitness.snapshotDigest(raw);String digest;try{var d=MessageDigest.getInstance("SHA-256");d.update((byte)OrderedSaveAdmission.Kind.EMPTY_ENTITY_CHUNK.ordinal());digest=HexFormat.of().formatHex(d.digest(raw));}catch(Exception e){throw new IllegalStateException(e);}
            var m=new FoodResidentMigrationSaved.AbsenceManifest(route,500,OrderedSaveAdmission.Kind.EMPTY_ENTITY_CHUNK,raw.length,digest,sha,Set.of(id.endpointId()));
            var a=new FoodResidentDeathAbsence(p.headHash(),p.operationId(),m,p.headHash(),f.next());f.append(FoodTransactionWal.Kind.RESIDENT_DEATH_ABSENCE,p.operationId(),p.parentTransactionId(),a.encode());
            var proof=new FoodResidentMigrationSaved.SaveProof(UUID.randomUUID(),UUID.randomUUID(),route,sha,sha,1,1);
            var fence=new FoodResidentMigrationSeal.FenceProof(UUID.randomUUID(),UUID.randomUUID(),route,1,500);
            var seal=new FoodResidentDeathSeal(p.headHash(),p.operationId(),a.headHash(),proof,fence,f.next(),500);
            f.append(FoodTransactionWal.Kind.RESIDENT_DEATH_SEALED,p.operationId(),p.parentTransactionId(),seal.encode());
        }
    }
    void sealedAppliedKeepsActualConsumedInventory(){var f=new F();var c=FoodSettledResidentDeathAuthority.require(f.f.index,f.commit.target(),empty(8));assertArrayEquals(empty(8).bytes(),c.image().bytes());assertEquals(f.commit.target(),c.sealedAncestor().targetReceipt());}
    void forcedBaselineUsesExactCurrentImageAndSealedAncestor(){var f=new F();var r=f.baseline(carrots(1));var a=FoodSettledResidentDeathAuthority.require(f.f.index,r,carrots(1));assertEquals(r,a.receipt());assertEquals(f.commit.target(),a.sealedAncestor().targetReceipt());assertEquals(f.pickup.transactionId(),a.sealedAncestor().transactionId());assertTrue(FoodSettledResidentDeathAuthority.resolve(f.f.index,r,empty(8)).isEmpty());assertEquals(r,f.f.index.endpoint(f.id.endpointId()).receipt());}
    void baselineAfterConsumptionDiesWithoutRevertingOrRefilling(){var f=new F();var r=f.baseline(empty(8));var p=f.death(r,empty(8));f.sealDeath(p);var replay=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(f.f.journal,f.f.frames),lookup);assertEquals(r,replay.death(f.id.endpointId()).plan().before());assertEquals(r.transactionId(),replay.death(f.id.endpointId()).plan().parentTransactionId());assertEquals(p.destroyed(),replay.endpoint(f.id.endpointId()).receipt());assertArrayEquals(empty(8).bytes(),replay.death(f.id.endpointId()).plan().currentImage().bytes());assertEquals(FoodTransactionJournalIndex.Stage.SEALED,replay.transaction(f.pickup.transactionId()).stage());}
    void originalAnchorAndUnforcedBaselineCannotBeDeathAuthority(){var f=new F();assertTrue(FoodSettledResidentDeathAuthority.resolve(f.f.index,f.anchor,empty(8)).isEmpty());UUID op=UUID.randomUUID();var claim=FoodEndpointReceipt.create(f.f.journal,f.id,f.commit.target().revision()+1,op,op,FoodEndpointReceipt.Phase.BASELINE,f.commit.target().headHash(),carrots(1).digest(),f.f.next());assertTrue(FoodSettledResidentDeathAuthority.resolve(f.f.index,claim,carrots(1)).isEmpty());var n=f.f.index;assertThrows(IllegalArgumentException.class,()->FoodSettledResidentDeathAuthority.require(n,claim,carrots(1)));}
    void activeOrdinaryOwnerAndObsoleteAppliedAreRejected(){var f=new F();var r=f.baseline(carrots(1));assertTrue(FoodSettledResidentDeathAuthority.resolve(f.f.index,f.commit.target(),carrots(1)).isEmpty());var source=f.f.index.endpoint(f.f.id.endpointId());var sourceOp=UUID.randomUUID();var sb=FoodEndpointReceipt.create(f.f.journal,f.f.id,source.receipt().revision()+1,sourceOp,sourceOp,FoodEndpointReceipt.Phase.BASELINE,source.receipt().headHash(),source.image().digest(),f.f.next());f.f.append(FoodTransactionWal.Kind.ANCHOR,sourceOp,null,new FoodEndpointAnchorRecord(sb,source.image(),f.f.birth).encode());var ss=new ArrayList<>(source.image().decodeStacks(lookup));ss.set(0,new ItemStack(Items.CARROT,3));var next=FoodPickupRecord.create(f.f.journal,UUID.randomUUID(),UUID.randomUUID(),sb,r,source.image(),FoodInventoryImage.fromStacks(ss,lookup),carrots(1),carrots(2),0,0,1,"jev-test",0,lookup);f.f.append(FoodTransactionWal.Kind.PREPARE,next.transactionId(),null,next.encode());assertTrue(FoodSettledResidentDeathAuthority.resolve(f.f.index,r,carrots(1)).isEmpty());}
    void wrongJournalIdentityComponentsAndSlotCountAreRejected(){var f=new F();var r=f.baseline(carrots(1));assertTrue(FoodSettledResidentDeathAuthority.resolve(f.f.index,r,empty(7)).isEmpty());var s=new ItemStack(Items.POTATO);var slots=new ArrayList<ItemStack>(Collections.nCopies(8,ItemStack.EMPTY));slots.set(0,s);assertTrue(FoodSettledResidentDeathAuthority.resolve(f.f.index,r,FoodInventoryImage.fromStacks(slots,lookup)).isEmpty());var claim=FoodEndpointReceipt.create(UUID.randomUUID(),r.identity(),r.revision(),r.operationId(),r.transactionId(),r.phase(),r.parentHash(),r.imageHash(),r.requiredWalSequence());assertTrue(FoodSettledResidentDeathAuthority.resolve(f.f.index,claim,carrots(1)).isEmpty());}
    void repeatedMetadataBaselinesRetainDirectSealedAncestry(){var f=new F();var one=f.baseline(empty(8));f.f.append(FoodTransactionWal.Kind.ANCHOR_RETIRED,UUID.randomUUID(),null,new FoodEndpointAnchorRecord(one,empty(8),f.birth).encode());var two=f.baseline(empty(8));assertTrue(two.isSuccessorOf(one));var a=FoodSettledResidentDeathAuthority.require(f.f.index,two,empty(8));assertEquals(f.commit.target(),a.sealedAncestor().targetReceipt());assertTrue(FoodSettledResidentDeathAuthority.resolve(f.f.index,one,empty(8)).isEmpty());}
}
