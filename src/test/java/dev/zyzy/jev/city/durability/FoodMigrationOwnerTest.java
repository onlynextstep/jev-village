package dev.zyzy.jev.city.durability;

import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.*;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.registry.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodMigrationOwnerTest {
    private void run(String name)throws Throwable{MinecraftCodecTestRuntime.run("dev.zyzy.jev.city.durability.FoodMigrationOwnerTestChecks",name);}
    @Test void exactPreMarkerCaptureIsAdmissibleButHasNoPositiveMarker()throws Throwable{run("exactPreMarkerCaptureIsAdmissibleButHasNoPositiveMarker");}
    @Test void actualSlotOrPositionCorruptionCannotUsePlanInventory()throws Throwable{run("actualSlotOrPositionCorruptionCannotUsePlanInventory");}
    @Test void foreignMarkerAndPassengerTreeAreRejected()throws Throwable{run("foreignMarkerAndPassengerTreeAreRejected");}
    @Test void emptyDestinationStillRequiresMigrationAdmission()throws Throwable{run("emptyDestinationStillRequiresMigrationAdmission");}
    @Test void finishedSourcePermitDoesNotNeedAnotherOwnerTick()throws Throwable{run("finishedSourcePermitDoesNotNeedAnotherOwnerTick");}
    @Test void nativeEncodingRoundTripPreservesSemanticsAndExposesByteDrift()throws Throwable{run("nativeEncodingRoundTripPreservesSemanticsAndExposesByteDrift");}
    @Test void proofMappingRequiresActualOriginalBytesNotForgedDigestKey()throws Throwable{run("proofMappingRequiresActualOriginalBytesNotForgedDigestKey");}
    @Test void fastPermitAfterEmptyTickPollIsEnrolledBeforeProofLookup()throws Throwable{run("fastPermitAfterEmptyTickPollIsEnrolledBeforeProofLookup");}
    @Test void rejectedOriginalCaptureRoundTripMatchesActualNativeBytes()throws Throwable{run("rejectedOriginalCaptureRoundTripMatchesActualNativeBytes");}
    @Test void normalizedCaptureSurvivesNativeDecodeEncodeWithExpandedAndCollisionMaps()throws Throwable{run("normalizedCaptureSurvivesNativeDecodeEncodeWithExpandedAndCollisionMaps");}
    @Test void opaqueNonFiniteAndSignedZeroScalarsPreserveNativeBytes()throws Throwable{run("opaqueNonFiniteAndSignedZeroScalarsPreserveNativeBytes");}
    @Test void shutdownAbortRejectsQueuedAndDequeuedSourcePermits()throws Throwable{run("shutdownAbortRejectsQueuedAndDequeuedSourcePermits");}
    @Test void shutdownAbortRejectsPrePreparedDestinationAndLateCaptures()throws Throwable{run("shutdownAbortRejectsPrePreparedDestinationAndLateCaptures");}
}
class FoodMigrationOwnerTestChecks {
    private static RegistryWrapper.WrapperLookup lookup;
    private static Class<?> ownerClass;
    static void initializeRegistries()throws Exception{
        SharedConstants.createGameVersion();Bootstrap.initialize();lookup=BuiltinRegistries.createWrapperLookup();
        var loader=new ClassLoader(FoodMigrationOwnerTestChecks.class.getClassLoader()){
            @Override protected synchronized Class<?> loadClass(String name,boolean resolve)throws ClassNotFoundException{
                if(!name.equals("dev.zyzy.jev.city.CityFoodTransactionService")&&!name.startsWith("dev.zyzy.jev.city.CityFoodTransactionService$"))return super.loadClass(name,resolve);
                var found=findLoadedClass(name);
                if(found==null)try(var in=getParent().getResourceAsStream(name.replace('.','/')+".class")){
                    if(in==null)throw new ClassNotFoundException(name);var bytes=in.readAllBytes();found=defineClass(name,bytes,0,bytes.length);
                }catch(java.io.IOException e){throw new ClassNotFoundException(name,e);}
                if(resolve)resolveClass(found);return found;
            }
        };
        ownerClass=loader.loadClass("dev.zyzy.jev.city.CityFoodTransactionService");
    }
    private final UUID journal=UUID.randomUUID();
    private final FoodEndpointReceipt.Identity id=new FoodEndpointReceipt.Identity(FoodEndpointReceipt.Kind.RESIDENT,UUID.randomUUID(),"minecraft:overworld",UUID.randomUUID(),UUID.randomUUID(),0,-60,1);
    private final FoodEndpointSaveWitness.Route from=new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",0,0),to=new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",1,0);
    private FoodInventoryImage image(){var i=new SimpleInventory(8);i.setStack(7,new ItemStack(Items.WHEAT_SEEDS,4));var carrot=new ItemStack(Items.CARROT,1);var data=new NbtCompound();data.putString("origin","migration-fixed-point-component");carrot.set(net.minecraft.component.DataComponentTypes.CUSTOM_DATA,net.minecraft.component.type.NbtComponent.of(data));i.setStack(2,carrot);return FoodInventoryImage.capture(i,lookup);}
    private final FoodEndpointBirth birth=FoodEndpointBirth.create(journal,id,UUID.randomUUID(),2);
    private FoodEndpointReceipt receipt(){return FoodEndpointReceipt.create(journal,id,1,UUID.randomUUID(),UUID.randomUUID(),FoodEndpointReceipt.Phase.APPLIED,FoodEndpointReceipt.ZERO_HASH,image().digest(),7);}
    private NbtCompound resident(FoodEndpointReceipt r){var n=new NbtCompound();n.putString("id","minecraft:villager");n.putUuid("UUID",id.endpointId());var pos=new NbtList();pos.add(NbtDouble.of(19));pos.add(NbtDouble.of(-60));pos.add(NbtDouble.of(1));n.put("Pos",pos);n.put(FoodEndpointBirth.TAG,birth.toNbt());n.put(FoodEndpointReceipt.TAG,r.toNbt());n.putByteArray(FoodEndpointState.INVENTORY_TAG,image().bytes());var slots=FoodInventoryImage.readCanonical(image().bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10);var inv=new NbtList();for(int i=0;i<8;i++)if(slots.getCompound(i).contains("stack"))inv.add(slots.getCompound(i).getCompound("stack").copy());n.put("Inventory",inv);return n;}
    private FoodResidentMigrationPlan plan(FoodEndpointReceipt r,NbtCompound n){var head=new FoodEndpointRouteHead(birth,r,image(),id.endpointId(),from,1,UUID.randomUUID(),10);return new FoodResidentMigrationPlan(head,birth,r,image(),id.endpointId(),from,to,2,UUID.randomUUID(),11,FoodResidentMigrationPlan.canonicalResidentNbt(n));}
    private OrderedSaveAdmission.Capture capture(NbtCompound node){var n=new NbtCompound();var entities=new NbtList();entities.add(node);n.put("Entities",entities);n.putIntArray("Position",new int[]{1,0});var gate=new OrderedSaveAdmission(new OrderedSaveAdmission.Owner(UUID.randomUUID(),"minecraft:overworld","entities"),4,4*1024*1024,Runnable::run);return gate.submit(new OrderedSaveAdmission.Chunk(1,0),UUID.randomUUID(),OrderedSaveAdmission.Kind.SNAPSHOT,FoodResidentMigrationPlan.canonicalResidentNbt(n),c->new CompletableFuture<>(),c->CompletableFuture.completedFuture(null)).capture();}
    private void validate(OrderedSaveAdmission.Capture c,FoodResidentMigrationPlan p)throws Exception{var m=ownerClass.getDeclaredMethod("validateMigrationDestination",OrderedSaveAdmission.Capture.class,FoodResidentMigrationPlan.class);m.setAccessible(true);try{m.invoke(null,c,p);}catch(InvocationTargetException e){if(e.getCause() instanceof RuntimeException r)throw r;throw e;}}
    void exactPreMarkerCaptureIsAdmissibleButHasNoPositiveMarker()throws Exception{var r=receipt();var n=resident(r);var p=plan(r,n);validate(capture(n),p);assertNull(n.get(FoodResidentMigrationMarker.TAG));n.put(FoodResidentMigrationMarker.TAG,p.marker().toNbt());validate(capture(n),p);}
    void actualSlotOrPositionCorruptionCannotUsePlanInventory()throws Exception{var r=receipt();var n=resident(r);var p=plan(r,n);validate(capture(n),p);var changed=n.copy();changed.getList("Inventory",10).getCompound(0).putInt("count",9);assertThrows(RuntimeException.class,()->validate(capture(changed),p));var wrong=n.copy();wrong.getList("Pos",6).set(0,NbtDouble.of(35));assertThrows(RuntimeException.class,()->validate(capture(wrong),p));}
    void foreignMarkerAndPassengerTreeAreRejected()throws Exception{var r=receipt();var n=resident(r);var p=plan(r,n);validate(capture(n),p);var foreign=n.copy();var tag=p.marker().toNbt();tag.putUuid("operation",UUID.randomUUID());assertNotEquals(p.marker().operationId(),FoodResidentMigrationMarker.fromNbt(tag).operationId());foreign.put(FoodResidentMigrationMarker.TAG,tag);assertThrows(RuntimeException.class,()->validate(capture(foreign),p));var passenger=n.copy();passenger.put("Passengers",new NbtList());assertThrows(RuntimeException.class,()->validate(capture(passenger),p));}
    private Class<?> owner()throws Exception{return ownerClass;}
    private static byte[] rawNativeEncoding(NbtCompound nbt)throws java.io.IOException{
        var bytes=new java.io.ByteArrayOutputStream();try(var output=new java.io.DataOutputStream(bytes)){NbtIo.writeUnsafe(nbt,output);}return bytes.toByteArray();
    }
    void opaqueNonFiniteAndSignedZeroScalarsPreserveNativeBytes()throws Exception{
        var opaque=new NbtCompound();String[] names={"nan","positiveZero","negativeZero","positiveInfinity","negativeInfinity"};
        double[] values={Double.NaN,0.0d,-0.0d,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY};
        for(int i=0;i<names.length;i++){opaque.putDouble(names[i],values[i]);opaque.putFloat("float-"+names[i],(float)values[i]);}
        var stack=new ItemStack(Items.CARROT,1);stack.set(net.minecraft.component.DataComponentTypes.CUSTOM_DATA,net.minecraft.component.type.NbtComponent.of(opaque));
        var inventory=new SimpleInventory(8);inventory.setStack(2,stack);var mirror=FoodInventoryImage.capture(inventory,lookup);
        var document=new NbtCompound();document.put("opaque",opaque);document.putByteArray(FoodEndpointState.INVENTORY_TAG,mirror.bytes());
        var slots=FoodInventoryImage.readCanonical(mirror.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10);var nativeStack=slots.getCompound(2).getCompound("stack").copy();document.put("actual-stack-with-custom-data",nativeStack);
        byte[] capture=FoodSaveAdmissionBridge.encode(document);var decoded=FoodSaveAdmissionBridge.decode(capture);
        assertArrayEquals(capture,rawNativeEncoding(decoded));assertArrayEquals(capture,FoodSaveAdmissionBridge.encode(decoded));
        var actual=decoded.getCompound("opaque");assertTrue(Double.isNaN(actual.getDouble("nan")));assertTrue(Float.isNaN(actual.getFloat("float-nan")));
        assertTrue(Double.isInfinite(actual.getDouble("positiveInfinity")));assertTrue(Double.isInfinite(actual.getDouble("negativeInfinity")));
        // Compare independently serialized native scalar bits. NaN's value equality is deliberately not used.
        for(String name:names){for(String key:List.of(name,"float-"+name)){
            var before=new NbtCompound();before.put(key,opaque.get(key));var after=new NbtCompound();after.put(key,actual.get(key));
            assertArrayEquals(rawNativeEncoding(before),rawNativeEncoding(after),"native scalar bits unchanged: "+key);
        }}
        // 1.21.1/Yarn NbtDouble.of and NbtFloat.of intern either signed zero as ZERO.
        // Compare the actual original native tag, never a sign that vanilla already discarded.
        assertSame(NbtDouble.ZERO,opaque.get("negativeZero"));assertSame(NbtFloat.ZERO,opaque.get("float-negativeZero"));
        assertEquals(Double.doubleToRawLongBits(opaque.getDouble("negativeZero")),Double.doubleToRawLongBits(actual.getDouble("negativeZero")));
        assertEquals(Float.floatToRawIntBits(opaque.getFloat("float-negativeZero")),Float.floatToRawIntBits(actual.getFloat("float-negativeZero")));
        var expectedComponent=new NbtCompound();expectedComponent.put("actual-stack-with-custom-data",nativeStack);
        var actualComponent=new NbtCompound();actualComponent.put("actual-stack-with-custom-data",decoded.get("actual-stack-with-custom-data"));
        assertArrayEquals(FoodSaveAdmissionBridge.encode(expectedComponent),rawNativeEncoding(FoodSaveAdmissionBridge.decode(FoodSaveAdmissionBridge.encode(actualComponent))));
        assertArrayEquals(mirror.bytes(),decoded.getByteArray(FoodEndpointState.INVENTORY_TAG));
    }
    void normalizedCaptureSurvivesNativeDecodeEncodeWithExpandedAndCollisionMaps()throws Exception{
        var r=receipt();var entity=resident(r);var p=plan(r,entity);entity.put(FoodResidentMigrationMarker.TAG,p.marker().toNbt());
        // Preserve a legitimately expanded backing HashMap: copy() would compact it and hide the old defect.
        for(int i=0;i<200;i++)entity.putInt("removed-"+i,i);for(int i=0;i<200;i++)entity.remove("removed-"+i);
        // These pairs have actual Java String hash collisions and retain distinct typed values.
        entity.putInt("Aa",17);entity.putString("BB","distinct");var nested=new NbtCompound();
        nested.putInt("AaAa",1);nested.putInt("BBBB",2);nested.putInt("AaBB",3);nested.putInt("BBAa",4);entity.put("collision-map",nested);
        var document=new NbtCompound();document.putIntArray("Position",new int[]{1,0});var entities=new NbtList();entities.add(entity);document.put("Entities",entities);
        byte[] raw=rawNativeEncoding(document);var rawDecoded=FoodSaveAdmissionBridge.decode(raw);
        assertEquals(document,rawDecoded);byte[] rawOnce=rawNativeEncoding(rawDecoded);
        assertFalse(Arrays.equals(raw,rawOnce),"independent native input must expose the pre-normalization drift");
        // This assertion fails with the old Bridge.encode and passes only when capture definition is fixed.
        byte[] capture=FoodSaveAdmissionBridge.encode(document);var handedToNative=FoodSaveAdmissionBridge.decode(capture);
        byte[] actualNative=rawNativeEncoding(handedToNative);assertArrayEquals(capture,actualNative);
        assertArrayEquals(actualNative,rawNativeEncoding(FoodSaveAdmissionBridge.decode(actualNative)));
        assertEquals(document,handedToNative);var saved=handedToNative.getList("Entities",10).getCompound(0);
        assertEquals(entity.get("Inventory"),saved.get("Inventory"));assertArrayEquals(entity.getByteArray(FoodEndpointState.INVENTORY_TAG),saved.getByteArray(FoodEndpointState.INVENTORY_TAG));
        assertEquals(entity.get(FoodEndpointBirth.TAG),saved.get(FoodEndpointBirth.TAG));assertEquals(entity.get(FoodEndpointReceipt.TAG),saved.get(FoodEndpointReceipt.TAG));
        assertEquals(p.marker(),FoodResidentMigrationMarker.fromNbt(saved.get(FoodResidentMigrationMarker.TAG)));
        assertEquals(entity.get("collision-map"),saved.get("collision-map"));
    }
    void rejectedOriginalCaptureRoundTripMatchesActualNativeBytes()throws Exception{
        String path=System.getenv("JEV_MIGRATION_REJECT_JSON");
        org.junit.jupiter.api.Assumptions.assumeTrue(path!=null&&!path.isBlank(),"requires explicit original reject diagnostic artifact");
        var file=java.nio.file.Path.of(path);assertTrue(file.isAbsolute());assertTrue(java.nio.file.Files.size(file)<=12L*1024*1024);
        var json=com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(file,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
        // Input is the lastProofRejected object itself, not a synthesized NBT or a guessed MCA surrogate.
        assertEquals("ORIGINAL_CAPTURE_DIGEST_NOT_MAPPED",json.get("reason").getAsString());
        var original=json.getAsJsonObject("latestOriginalCapture");assertNotNull(original);
        byte[] captured=Base64.getDecoder().decode(original.get("bytesBase64").getAsString());
        byte[] actual=Base64.getDecoder().decode(json.get("actualBytesBase64").getAsString());
        assertTrue(captured.length<=2*1024*1024&&actual.length<=2*1024*1024);
        assertEquals(captured.length,original.get("byteLength").getAsInt());assertEquals(actual.length,json.get("byteLength").getAsInt());
        assertEquals(FoodResidentMigrationPlan.digest(captured),original.get("snapshotDigest").getAsString());
        assertEquals(FoodResidentMigrationPlan.digest(actual),json.get("actualDigest").getAsString());
        assertEquals(json.get("actualDigest").getAsString(),json.get("submittedDigest").getAsString());
        String kind=original.get("kind").getAsString();var typed=OrderedSaveAdmission.Kind.valueOf(kind);
        var gate=new OrderedSaveAdmission(new OrderedSaveAdmission.Owner(UUID.randomUUID(),"minecraft:overworld","entities"),1,2*1024*1024,Runnable::run);
        var issued=gate.submit(new OrderedSaveAdmission.Chunk(1,0),UUID.randomUUID(),typed,captured,c->new CompletableFuture<>(),c->CompletableFuture.completedFuture(null)).capture();
        assertEquals(issued.digest(),original.get("admissionDigest").getAsString());
        var decoded=FoodSaveAdmissionBridge.decode(captured);var actualDecoded=FoodSaveAdmissionBridge.decode(actual);
        assertEquals(decoded,actualDecoded,"capture and actual native NBT must be semantically identical");
        assertArrayEquals(actual,rawNativeEncoding(decoded),"independent native encoder must reproduce the real rejected witness");
        byte[] once=FoodSaveAdmissionBridge.encode(decoded);assertArrayEquals(actual,once,"original capture decode/encode must reproduce actual native bytes exactly");
        byte[] twice=FoodSaveAdmissionBridge.encode(FoodSaveAdmissionBridge.decode(once));assertArrayEquals(once,twice,"native encoding must reach a fixed point");
        var parsedActual=FoodSaveAdmissionBridge.decode(once);assertEquals(actualDecoded,parsedActual);
        for(String field:List.of("Inventory",FoodEndpointState.INVENTORY_TAG,FoodEndpointBirth.TAG,FoodEndpointReceipt.TAG,FoodResidentMigrationMarker.TAG)){
            var before=actualDecoded.getList("Entities",10);var after=parsedActual.getList("Entities",10);assertEquals(before.size(),after.size());
            for(int i=0;i<before.size();i++)assertEquals(before.getCompound(i).get(field),after.getCompound(i).get(field),"native field unchanged: "+field);
        }
        System.out.println("MIGRATION_REJECT_RAW_ROUNDTRIP original="+FoodResidentMigrationPlan.digest(captured)
                +" actual="+FoodResidentMigrationPlan.digest(actual)+" stable="+FoodResidentMigrationPlan.digest(twice)
                +" byteDrift="+!Arrays.equals(captured,actual)+" semanticEqual=true exactActual=true");
    }
    @SuppressWarnings("unchecked") void fastPermitAfterEmptyTickPollIsEnrolledBeforeProofLookup()throws Exception{
        // Reuse the real forced migration chain fixture, never create a mocked authorization index.
        var setupType=FoodResidentMigrationTestChecks.class;var registry=setupType.getDeclaredField("lookup");registry.setAccessible(true);registry.set(null,lookup);
        var constructor=setupType.getDeclaredConstructor();constructor.setAccessible(true);var fixture=constructor.newInstance();
        for(String name:List.of("setup","prepare")){var method=setupType.getDeclaredMethod(name);method.setAccessible(true);method.invoke(fixture);}
        var pf=setupType.getDeclaredField("plan");pf.setAccessible(true);var plan=(FoodResidentMigrationPlan)pf.get(fixture);
        var ix=setupType.getDeclaredField("index");ix.setAccessible(true);var index=(FoodTransactionJournalIndex)ix.get(fixture);
        var scopeType=ownerClass.getClassLoader().loadClass(ownerClass.getName()+"$MigrationScope");
        var sc=scopeType.getDeclaredConstructor(UUID.class,FoodEndpointSaveWitness.Route.class,FoodEndpointSaveWitness.Route.class,FoodScatterGroupProjection.Scope.class);sc.setAccessible(true);
        var scope=sc.newInstance(plan.rootUuid(),plan.from(),plan.to(),FoodScatterGroupProjection.Scope.EMPTY);
        var runType=ownerClass.getClassLoader().loadClass(ownerClass.getName()+"$MigrationRun");var rc=runType.getDeclaredConstructor(UUID.class,UUID.class,scopeType);rc.setAccessible(true);var run=rc.newInstance(plan.rootUuid(),plan.operationId(),scope);
        var planField=runType.getDeclaredField("plan");planField.setAccessible(true);planField.set(run,plan);
        var viewType=ownerClass.getClassLoader().loadClass(ownerClass.getName()+"$AuthorizationView");var vc=viewType.getDeclaredConstructor(FoodTransactionJournalIndex.class,Map.class,String.class,scopeType);vc.setAccessible(true);
        var authorityType=ownerClass.getClassLoader().loadClass(ownerClass.getName()+"$MigrationAuthority");var ac=authorityType.getDeclaredConstructor(viewType,FoodResidentMigrationPlan.class);ac.setAccessible(true);
        var prepared=scopeType.getDeclaredField("prepared");prepared.setAccessible(true);
        ((CompletableFuture<Object>)prepared.get(scope)).complete(ac.newInstance(vc.newInstance(index,Map.of(plan.rootUuid(),plan.from()),"none",null),plan));
        var raw=FoodInventoryImage.readCanonical(plan.residentNbt(),FoodTransactionWal.MAX_PAYLOAD_BYTES);raw.put(FoodResidentMigrationMarker.TAG,plan.marker().toNbt());var captured=capture(raw);
        var enrollment=ownerClass.getDeclaredMethod("enrollMigrationDestCaptures",runType,java.util.function.Consumer.class);enrollment.setAccessible(true);
        var mappedField=runType.getDeclaredField("destinationCaptures");mappedField.setAccessible(true);var mappings=(Map<String,OrderedSaveAdmission.Capture>)mappedField.get(run);
        var lookupCapture=ownerClass.getDeclaredMethod("originalMigrationCapture",Map.class,byte[].class);lookupCapture.setAccessible(true);
        var initialPoll=new CountDownLatch(1);var permitDone=new CountDownLatch(1);var failure=new java.util.concurrent.atomic.AtomicReference<Throwable>();
        var authorize=scopeType.getDeclaredMethod("authorize",OrderedSaveAdmission.Capture.class);authorize.setAccessible(true);
        var worker=new Thread(()->{try{
            assertTrue(initialPoll.await(5,TimeUnit.SECONDS));
            var permitted=(CompletionStage<OrderedSaveAdmission.Permit>)authorize.invoke(scope,captured);
            var permit=permitted.toCompletableFuture().get(5,TimeUnit.SECONDS);assertEquals(index.sequence(),permit.forcedJournalSequence());
        }catch(Throwable error){failure.set(error);}finally{permitDone.countDown();}},"migration-fast-permit-test");
        worker.start();try{
            enrollment.invoke(null,run,(java.util.function.Consumer<OrderedSaveAdmission.Capture>)c->fail("initial queue must be empty"));
            initialPoll.countDown();assertTrue(permitDone.await(5,TimeUnit.SECONDS));if(failure.get()!=null)throw new AssertionError(failure.get());
            // Candidate is a bounded immutable handoff for this ordering test, not a claim
            // that a RegionFile force occurred in JUnit. Runtime proof still needs the game.
            var imageConstructor=FoodEndpointSaveWitness.Image.class.getDeclaredConstructor(byte[].class);imageConstructor.setAccessible(true);
            var actual=(FoodEndpointSaveWitness.Image)imageConstructor.newInstance((Object)captured.payload());
            var endpoint=(FoodEndpointSaveWitness.Image)imageConstructor.newInstance((Object)FoodResidentMigrationPlan.canonicalResidentNbt(raw));
            var target=new FoodEndpointSaveWitness.MigrationPositive(plan.birth(),plan.receipt(),plan.to(),plan.rootUuid(),plan.operationId(),plan.epoch(),plan.headHash());
            var candidate=new FoodEndpointSaveWitness.Candidate(UUID.randomUUID(),UUID.randomUUID(),target,
                    new FoodEndpointSaveWitness.EndpointHead(plan.receipt(),plan.birth(),null,plan.marker(),endpoint),actual,
                    new FoodEndpointSaveWitness.Submitted(plan.to(),List.of(plan.receipt()),List.of(plan.birth()),List.of(),List.of(plan.marker()),actual.digest(),false,1,1),1,2);
            // The old once-per-Tick path rejects here: permit/native handoff already happened,
            // while the owner's first poll was empty. The verifier's second enrollment fixes it.
            assertNull(lookupCapture.invoke(null,mappings,candidate.actualSnapshot().bytes()));
            var callbacks=new java.util.concurrent.atomic.AtomicInteger();
            enrollment.invoke(null,run,(java.util.function.Consumer<OrderedSaveAdmission.Capture>)c->{
                assertSame(captured,mappings.get(FoodResidentMigrationPlan.digest(c.payload())));callbacks.incrementAndGet();});
            assertSame(captured,lookupCapture.invoke(null,mappings,candidate.actualSnapshot().bytes()));assertEquals(1,callbacks.get());
            enrollment.invoke(null,run,(java.util.function.Consumer<OrderedSaveAdmission.Capture>)c->fail("capture cannot enroll twice"));
        }finally{initialPoll.countDown();worker.join(5000);assertFalse(worker.isAlive());}
    }
    void proofMappingRequiresActualOriginalBytesNotForgedDigestKey()throws Exception{
        var r=receipt();var captured=capture(resident(r));var actual=captured.payload();
        var method=ownerClass.getDeclaredMethod("originalMigrationCapture",Map.class,byte[].class);method.setAccessible(true);
        var digest=FoodResidentMigrationPlan.digest(actual);assertSame(captured,method.invoke(null,Map.of(digest,captured),actual));
        var changed=actual.clone();changed[changed.length-1]^=1;
        var forgedKey=FoodResidentMigrationPlan.digest(changed);assertNull(method.invoke(null,Map.of(forgedKey,captured),changed));
        assertNull(method.invoke(null,Map.of(digest,captured),changed));assertNull(method.invoke(null,Map.of(),actual));
    }
    void nativeEncodingRoundTripPreservesSemanticsAndExposesByteDrift()throws Exception{
        String artifact=System.getenv("JEV_MIGRATION_ROUNDTRIP_MCA");final byte[] raw;
        if(artifact!=null&&!artifact.isBlank()){
            // Opt-in stopped original MCA, only read. Chunk (1,0), with bounded header/entry/inflate.
            try(var file=new java.io.RandomAccessFile(artifact,"r")){
                assertTrue(file.length()>=8192);file.seek(4);int entry=file.readInt();int offset=entry>>>8,sectors=entry&255;
                assertTrue(offset>=2&&sectors>0);file.seek((long)offset*4096);int length=file.readInt();int compression=file.readUnsignedByte();
                assertEquals(2,compression);assertTrue(length>1&&length<=sectors*4096-4&&(long)offset*4096+4+length<=file.length());
                byte[] compressed=new byte[length-1];file.readFully(compressed);
                try(var inflater=new java.util.zip.InflaterInputStream(new java.io.ByteArrayInputStream(compressed))){raw=inflater.readNBytes(2*1024*1024+1);assertTrue(raw.length<=2*1024*1024);assertEquals(-1,inflater.read());}
            }
        }else{
            var expanded=new NbtCompound();for(int i=0;i<200;i++)expanded.putInt("removed-"+i,i);
            for(int i=0;i<200;i++)expanded.remove("removed-"+i);
            expanded.putString("route","actual");expanded.putIntArray("Position",new int[]{1,0});expanded.putString("receipt","unchanged");
            raw=rawNativeEncoding(expanded);
        }
        var original=FoodSaveAdmissionBridge.decode(raw);byte[] once=FoodSaveAdmissionBridge.encode(original);
        var decoded=FoodSaveAdmissionBridge.decode(once);assertEquals(original,decoded);
        byte[] twice=FoodSaveAdmissionBridge.encode(decoded);assertEquals(decoded,FoodSaveAdmissionBridge.decode(twice));assertArrayEquals(once,twice);
        System.out.println("MIGRATION_NATIVE_NBT_ROUNDTRIP source="+(artifact==null?"synthetic-capacity":"stopped-mca")
                +" original="+FoodResidentMigrationPlan.digest(raw)+" decoded="+FoodResidentMigrationPlan.digest(once)
                +" stable="+FoodResidentMigrationPlan.digest(twice)+" byteDrift="+!Arrays.equals(raw,once)+" semanticEqual=true");
    }
    private FoodTransactionJournalIndex openedIndex(){
        var index=FoodTransactionJournalIndex.replay(new FoodTransactionWal.Loaded(journal,List.of()),lookup);
        var operation=UUID.randomUUID();var event=FoodTransactionWal.Event.capture(FoodTransactionWal.Kind.OWNER_OPEN,operation,null,FoodTransactionJournalIndex.birthOwnerPayload());
        String text="1|OWNER_OPEN|"+operation+"|none|"+event.payload()+"|"+index.headHash();
        var frame=new FoodTransactionWal.Frame(1,index.headHash(),FoodResidentMigrationPlan.digest(text.getBytes(java.nio.charset.StandardCharsets.US_ASCII)),event);
        return index.acceptForced(frame,lookup);
    }
    private Object scope()throws Exception{var t=ownerClass.getClassLoader().loadClass(owner().getName()+"$MigrationScope");var c=t.getDeclaredConstructor(UUID.class,FoodEndpointSaveWitness.Route.class,FoodEndpointSaveWitness.Route.class,FoodScatterGroupProjection.Scope.class);c.setAccessible(true);return c.newInstance(id.endpointId(),from,to,FoodScatterGroupProjection.Scope.EMPTY);}
    private Object migrationRun(Object scope)throws Exception{
        var type=ownerClass.getClassLoader().loadClass(ownerClass.getName()+"$MigrationRun");
        var constructor=type.getDeclaredConstructor(UUID.class,UUID.class,scope.getClass());constructor.setAccessible(true);
        return constructor.newInstance(id.endpointId(),UUID.randomUUID(),scope);
    }
    private static Object field(Object object,String name)throws Exception{var field=object.getClass().getDeclaredField(name);field.setAccessible(true);return field.get(object);}
    private CompletionStage<OrderedSaveAdmission.Permit> migrationAuthorize(Object scope,OrderedSaveAdmission.Capture capture)throws Exception{
        var method=scope.getClass().getDeclaredMethod("authorize",OrderedSaveAdmission.Capture.class);method.setAccessible(true);
        @SuppressWarnings("unchecked") var result=(CompletionStage<OrderedSaveAdmission.Permit>)method.invoke(scope,capture);return result;
    }
    private void abort(Object run)throws Exception{
        var method=ownerClass.getDeclaredMethod("abortPendingMigration",run.getClass(),RuntimeException.class);method.setAccessible(true);
        method.invoke(null,run,new IllegalStateException("shutdown-test-rejected-no-save-authority"));
    }
    private OrderedSaveAdmission.Capture emptySourceCapture()throws Exception{
        var nbt=new NbtCompound();nbt.put("Entities",new NbtList());nbt.putIntArray("Position",new int[]{0,0});
        var gate=new OrderedSaveAdmission(new OrderedSaveAdmission.Owner(UUID.randomUUID(),"minecraft:overworld","entities"),2,4096,Runnable::run);
        return gate.submit(new OrderedSaveAdmission.Chunk(0,0),UUID.randomUUID(),OrderedSaveAdmission.Kind.SNAPSHOT,
                FoodSaveAdmissionBridge.encode(nbt),capture->new CompletableFuture<>(),capture->CompletableFuture.completedFuture(null)).capture();
    }
    @SuppressWarnings("unchecked") void shutdownAbortRejectsQueuedAndDequeuedSourcePermits()throws Exception{
        var scope=scope();var run=migrationRun(scope);var first=migrationAuthorize(scope,emptySourceCapture());var second=migrationAuthorize(scope,emptySourceCapture());
        var queue=(java.util.Queue<Object>)field(scope,"source");var dequeued=queue.remove();
        var current=run.getClass().getDeclaredField("currentCapture");current.setAccessible(true);current.set(run,dequeued);
        assertFalse(first.toCompletableFuture().isDone());assertFalse(second.toCompletableFuture().isDone());
        abort(run);
        assertThrows(ExecutionException.class,()->first.toCompletableFuture().get(5,TimeUnit.SECONDS));
        assertThrows(ExecutionException.class,()->second.toCompletableFuture().get(5,TimeUnit.SECONDS));
        assertTrue(queue.isEmpty());assertEquals(0,((java.util.concurrent.atomic.AtomicInteger)field(scope,"retained")).get());
        assertTrue(((CompletableFuture<?>)field(scope,"finished")).isCompletedExceptionally());
    }
    void shutdownAbortRejectsPrePreparedDestinationAndLateCaptures()throws Exception{
        var scope=scope();var run=migrationRun(scope);var destination=capture(resident(receipt()));
        var blocked=migrationAuthorize(scope,destination);assertFalse(blocked.toCompletableFuture().isDone());abort(run);
        assertThrows(ExecutionException.class,()->blocked.toCompletableFuture().get(5,TimeUnit.SECONDS));
        assertThrows(ExecutionException.class,()->migrationAuthorize(scope,emptySourceCapture()).toCompletableFuture().get(5,TimeUnit.SECONDS));
        assertThrows(ExecutionException.class,()->migrationAuthorize(scope,destination).toCompletableFuture().get(5,TimeUnit.SECONDS));
        assertEquals(0,((java.util.concurrent.atomic.AtomicInteger)field(scope,"retained")).get());
        assertTrue(((CompletableFuture<?>)field(scope,"prepared")).isCompletedExceptionally());
    }
    private Object view(Object scope)throws Exception{var t=ownerClass.getClassLoader().loadClass(owner().getName()+"$AuthorizationView");var c=t.getDeclaredConstructor(FoodTransactionJournalIndex.class,Map.class,String.class,ownerClass.getClassLoader().loadClass(owner().getName()+"$MigrationScope"));c.setAccessible(true);return c.newInstance(openedIndex(),Map.of(),"none",scope);}
    void emptyDestinationStillRequiresMigrationAdmission()throws Exception{var v=view(scope());var m=owner().getDeclaredMethod("requiresFinancialCapture",v.getClass(),String.class,String.class,int.class,int.class,NbtCompound.class);m.setAccessible(true);assertEquals(true,m.invoke(null,v,"minecraft:overworld","entities",1,0,null));assertEquals(false,m.invoke(null,v,"minecraft:overworld","entities",2,0,null));}
    @SuppressWarnings("unchecked") void finishedSourcePermitDoesNotNeedAnotherOwnerTick()throws Exception{var s=scope();var gate=new OrderedSaveAdmission(new OrderedSaveAdmission.Owner(UUID.randomUUID(),"minecraft:overworld","entities"),2,1024,Runnable::run);var authorize=s.getClass().getDeclaredMethod("authorize",OrderedSaveAdmission.Capture.class);authorize.setAccessible(true);var sub=gate.submit(new OrderedSaveAdmission.Chunk(0,0),UUID.randomUUID(),OrderedSaveAdmission.Kind.DELETION,new byte[0],c->{try{return (CompletionStage<OrderedSaveAdmission.Permit>)authorize.invoke(s,c);}catch(Exception e){throw new IllegalStateException(e);}},c->CompletableFuture.completedFuture(null));assertFalse(sub.completion().toCompletableFuture().isDone());var f=s.getClass().getDeclaredField("finished");f.setAccessible(true);((CompletableFuture<Object>)f.get(s)).complete(view(null));sub.completion().toCompletableFuture().get(5,TimeUnit.SECONDS);assertFalse(gate.status().ownerPoisoned());assertEquals(0,gate.status().retainedCaptures());}
}
