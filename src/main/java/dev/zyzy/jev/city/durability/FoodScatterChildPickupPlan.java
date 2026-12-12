package dev.zyzy.jev.city.durability;

import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryWrapper;

/** Immutable whole-item transfer intent. It never creates inventory or proves IO. */
public record FoodScatterChildPickupPlan(UUID transactionId, UUID operationId,
        FoodScatterItemOrigin originalOrigin, FoodEndpointReceipt sourceBefore,
        FoodInventoryImage sourceBeforeImage, FoodInventoryImage sourceAfterImage,
        FoodEndpointSaveWitness.Route sourceRoute, double sourceX, double sourceY, double sourceZ,
        FoodEndpointBirth targetBirth, FoodEndpointReceipt targetBefore,
        FoodInventoryImage targetBeforeImage, FoodInventoryImage targetAfterImage,
        FoodEndpointSaveWitness.Route targetRoute, double targetX, double targetY, double targetZ,
        BeforeCapture sourceBaseline, BeforeCapture targetBaseline,
        String provider, long controllerGeneration, long requiredWalSequence) {
    public static final int MAX_BYTES=FoodTransactionWal.MAX_PAYLOAD_BYTES;
    private static final Set<String> FIELDS=Set.of("schema","transaction","operation","origin","sourceBefore","sourceBeforeImage","sourceAfterImage","sourceRoute","sourceX","sourceY","sourceZ","targetBirth","targetBefore","targetBeforeImage","targetAfterImage","targetRoute","targetX","targetY","targetZ","sourceBaseline","targetBaseline","provider","generation","requiredWalSequence");
    public record BeforeCapture(FoodScatterSaveEvidence.PositiveCapture proof,
            FoodScatterSaveEvidence.FenceCut fence) {
        public BeforeCapture { Objects.requireNonNull(proof); Objects.requireNonNull(fence); fence.requireCoverage(proof.capture()); }
        NbtCompound toNbt(){var n=FoodScatterSaveEvidence.base();n.put("proof",proof.toNbt());n.put("fence",fence.toNbt());return n;}
        static BeforeCapture fromNbt(NbtElement raw){var n=FoodScatterSaveEvidence.compound(raw,Set.of("schema","proof","fence"));FoodScatterSaveEvidence.types(n,10,"proof","fence");return new BeforeCapture(FoodScatterSaveEvidence.PositiveCapture.fromNbt(n.get("proof")),FoodScatterSaveEvidence.FenceCut.fromNbt(n.get("fence")));}
    }
    public FoodScatterChildPickupPlan {
        if(transactionId==null||operationId==null||transactionId.equals(operationId)||originalOrigin==null||!originalOrigin.isFinal()
                ||transactionId.equals(originalOrigin.scatterOperation())||operationId.equals(originalOrigin.scatterOperation())
                ||sourceBefore==null||sourceBeforeImage==null||sourceAfterImage==null||targetBirth==null||targetBefore==null
                ||targetBeforeImage==null||targetAfterImage==null||sourceBaseline==null||targetBaseline==null
                ||sourceBeforeImage.size()!=1||sourceAfterImage.size()!=1||targetBeforeImage.size()!=8||targetAfterImage.size()!=8
                ||!originalOrigin.imageHash().equals(sourceBeforeImage.digest())||!sourceBefore.imageHash().equals(sourceBeforeImage.digest())
                ||!targetBirth.identity().equals(targetBefore.identity())||targetBefore.identity().kind()!=FoodEndpointReceipt.Kind.RESIDENT||!targetBefore.imageHash().equals(targetBeforeImage.digest())
                ||!sourceBefore.journalId().equals(targetBefore.journalId())||!targetBirth.journalId().equals(targetBefore.journalId())
                ||!sourceBefore.identity().cityId().equals(targetBefore.identity().cityId())||sourceBefore.identity().endpointId().equals(targetBefore.identity().endpointId())
                ||terminal(sourceBefore)||terminal(targetBefore)||sourceBefore.revision()==Long.MAX_VALUE||targetBefore.revision()==Long.MAX_VALUE
                ||!validPosition(sourceRoute,sourceX,sourceY,sourceZ)||!validPosition(targetRoute,targetX,targetY,targetZ)
                ||!sourceRoute.equals(originalOrigin.originalRoute())||!targetRoute.dimension().equals(sourceRoute.dimension())
                ||!sourceBaseline.proof().route().equals(sourceRoute)||!targetBaseline.proof().route().equals(targetRoute)
                ||sourceBaseline.proof().capture().kind()!=OrderedSaveAdmission.Kind.SNAPSHOT||targetBaseline.proof().capture().kind()!=OrderedSaveAdmission.Kind.SNAPSHOT
                ||!sourceBaseline.proof().ownerSession().equals(targetBaseline.proof().ownerSession())
                ||!sourceBaseline.proof().capture().admissionSession().equals(targetBaseline.proof().capture().admissionSession())
                ||!sourceBaseline.proof().capture().workerGeneration().equals(targetBaseline.proof().capture().workerGeneration())
                ||sourceBaseline.proof().capture().forcedJournalSequence()<sourceBefore.requiredWalSequence()
                ||targetBaseline.proof().capture().forcedJournalSequence()<targetBefore.requiredWalSequence()
                ||requiredWalSequence<=sourceBaseline.proof().capture().forcedJournalSequence()||requiredWalSequence<=targetBaseline.proof().capture().forcedJournalSequence()
                ||controllerGeneration<0||!Set.of("jev","jev-test").contains(provider))throw invalid();
        originalOrigin.requireReceipt(sourceBefore);
        if(sourceRoute.equals(targetRoute)&&(!sourceBaseline.proof().capture().equals(targetBaseline.proof().capture())||sourceBaseline.proof().writeEpoch()!=targetBaseline.proof().writeEpoch()))throw invalid();
        if(!FoodInventoryImage.readCanonical(sourceAfterImage.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10).getCompound(0).contains("empty"))throw invalid();
    }
    public UUID journalId(){return sourceBefore.journalId();}
    public UUID sourceUuid(){return originalOrigin.childUuid();}
    public UUID targetUuid(){return targetBefore.identity().endpointId();}
    public FoodScatterGroupProjection.Scope sourceScope(){return new FoodScatterGroupProjection.Scope(List.of(new FoodScatterGroupProjection.Member(originalOrigin.provisionalOrigin(),originalOrigin,sourceBefore,sourceBeforeImage)));}
    public void requireNativeLayout(RegistryWrapper.WrapperLookup lookup){
        var expected=FoodScatterWholePickup.targetAfter(sourceBeforeImage,targetBeforeImage,lookup).orElseThrow(FoodScatterChildPickupPlan::invalid);
        if(!Arrays.equals(expected.bytes(),targetAfterImage.bytes()))throw invalid();
    }
    /** Owner calls this on original capture payloads before force. Raw chunks stay
     * outside compact WAL claims and are not manufactured by replay. */
    public void validateActualBefore(byte[] sourceRaw,byte[] targetRaw,FoodScatterGroupProjection.Scope scope){
        var source=projection(sourceBaseline.proof().capture(),sourceRaw,scope);
        var item=source.scatterItems().items().get(sourceUuid());
        if(item==null||!item.isFinal()||!item.origin().equals(originalOrigin)||!item.receipt().equals(sourceBefore)||!Arrays.equals(item.image().bytes(),sourceBeforeImage.bytes())
                ||!position(source,sourceUuid(),sourceX,sourceY,sourceZ))throw invalid();
        requireTarget(projection(targetBaseline.proof().capture(),targetRaw,scope),targetBefore,targetBeforeImage);
    }
    public void requireTarget(FoodEndpointSnapshot.Projection raw,FoodEndpointReceipt receipt,FoodInventoryImage image){
        var endpoint=raw.endpoints().stream().filter(e->e.receipt().identity().endpointId().equals(targetUuid())).findFirst().orElseThrow(FoodScatterChildPickupPlan::invalid);
        if(!endpoint.receipt().equals(receipt)||!Arrays.equals(endpoint.image().bytes(),image.bytes())
                ||raw.births().stream().noneMatch(b->b.birth().equals(targetBirth))||raw.cancellations().stream().anyMatch(c->c.cancellation().identity().endpointId().equals(targetUuid()))
                ||!position(raw,targetUuid(),targetX,targetY,targetZ))throw invalid();
    }
    static FoodEndpointSnapshot.Projection projection(FoodScatterSaveEvidence.CaptureKey key,byte[] raw,FoodScatterGroupProjection.Scope scope){requireRaw(key,raw);return FoodEndpointSnapshot.capture(key.route().dimension(),key.route().storageType(),key.route().chunkX(),key.route().chunkZ(),raw,key.kind()==OrderedSaveAdmission.Kind.DELETION,scope);}
    static void requireRaw(FoodScatterSaveEvidence.CaptureKey key,byte[] raw){
        if(raw==null||raw.length!=key.byteLength()||!FoodEndpointSaveWitness.snapshotDigest(raw).equals(key.snapshotDigest())||raw.length>FoodSaveAdmissionBridge.MAX_SNAPSHOT_BYTES)throw invalid();
        try{var digest=java.security.MessageDigest.getInstance("SHA-256");digest.update((byte)key.kind().ordinal());digest.update(raw);if(!java.util.HexFormat.of().formatHex(digest.digest()).equals(key.admissionDigest()))throw invalid();}
        catch(java.security.NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
        if(key.kind()==OrderedSaveAdmission.Kind.EMPTY_ENTITY_CHUNK){
            try{var n=FoodSaveAdmissionBridge.decode(raw);if(!(n.get("Entities") instanceof NbtList entities)||!entities.isEmpty())throw invalid();}
            catch(java.io.IOException malformed){throw invalid();}
        }
    }
    private static boolean position(FoodEndpointSnapshot.Projection raw,UUID uuid,double x,double y,double z){var p=raw.positions().get(uuid);return p!=null&&Double.compare(p.x(),x)==0&&Double.compare(p.y(),y)==0&&Double.compare(p.z(),z)==0;}
    private static boolean validPosition(FoodEndpointSaveWitness.Route route,double x,double y,double z){return route!=null&&"entities".equals(route.storageType())&&Double.isFinite(x)&&Double.isFinite(y)&&Double.isFinite(z)&&x>=Integer.MIN_VALUE&&x<=Integer.MAX_VALUE&&z>=Integer.MIN_VALUE&&z<=Integer.MAX_VALUE&&((int)Math.floor(x)>>4)==route.chunkX()&&((int)Math.floor(z)>>4)==route.chunkZ();}
    private static boolean terminal(FoodEndpointReceipt receipt){return receipt.phase()==FoodEndpointReceipt.Phase.DESTROYED||receipt.phase()==FoodEndpointReceipt.Phase.SCATTERED||receipt.phase()==FoodEndpointReceipt.Phase.CANCELLED;}
    public FoodEndpointReceipt sourceAfter(long commitSequence){return after(sourceBefore,sourceAfterImage,commitSequence);}
    public FoodEndpointReceipt targetAfter(long commitSequence){return after(targetBefore,targetAfterImage,commitSequence);}
    private FoodEndpointReceipt after(FoodEndpointReceipt before,FoodInventoryImage image,long sequence){if(sequence<=requiredWalSequence)throw invalid();return FoodEndpointReceipt.create(journalId(),before.identity(),before.revision()+1,operationId,transactionId,FoodEndpointReceipt.Phase.APPLIED,before.headHash(),image.digest(),sequence);}
    public NbtCompound toNbt(){var n=FoodScatterSaveEvidence.base();n.putUuid("transaction",transactionId);n.putUuid("operation",operationId);n.put("origin",originalOrigin.toNbt());n.put("sourceBefore",sourceBefore.toNbt());n.putByteArray("sourceBeforeImage",sourceBeforeImage.bytes());n.putByteArray("sourceAfterImage",sourceAfterImage.bytes());n.put("sourceRoute",FoodScatterSaveEvidence.routeNbt(sourceRoute));n.putDouble("sourceX",sourceX);n.putDouble("sourceY",sourceY);n.putDouble("sourceZ",sourceZ);n.put("targetBirth",targetBirth.toNbt());n.put("targetBefore",targetBefore.toNbt());n.putByteArray("targetBeforeImage",targetBeforeImage.bytes());n.putByteArray("targetAfterImage",targetAfterImage.bytes());n.put("targetRoute",FoodScatterSaveEvidence.routeNbt(targetRoute));n.putDouble("targetX",targetX);n.putDouble("targetY",targetY);n.putDouble("targetZ",targetZ);n.put("sourceBaseline",sourceBaseline.toNbt());n.put("targetBaseline",targetBaseline.toNbt());n.putString("provider",provider);n.putLong("generation",controllerGeneration);n.putLong("requiredWalSequence",requiredWalSequence);return n;}
    public byte[] encode(){return FoodInventoryImage.canonicalBytes(toNbt(),MAX_BYTES);}
    public String headHash(){return FoodResidentMigrationPlan.digest(encode());}
    public static FoodScatterChildPickupPlan decode(byte[] bytes,RegistryWrapper.WrapperLookup lookup){var n=FoodScatterSaveEvidence.compound(FoodInventoryImage.readCanonical(bytes,MAX_BYTES),FIELDS);FoodScatterSaveEvidence.uuid(n,"transaction");FoodScatterSaveEvidence.uuid(n,"operation");FoodScatterSaveEvidence.types(n,10,"origin","sourceBefore","sourceRoute","targetBirth","targetBefore","targetRoute","sourceBaseline","targetBaseline");FoodScatterSaveEvidence.types(n,7,"sourceBeforeImage","sourceAfterImage","targetBeforeImage","targetAfterImage");FoodScatterSaveEvidence.types(n,6,"sourceX","sourceY","sourceZ","targetX","targetY","targetZ");FoodScatterSaveEvidence.types(n,8,"provider");FoodScatterSaveEvidence.types(n,4,"generation","requiredWalSequence");var p=new FoodScatterChildPickupPlan(n.getUuid("transaction"),n.getUuid("operation"),FoodScatterItemOrigin.fromNbt(n.get("origin")),FoodEndpointReceipt.fromNbt(n.get("sourceBefore")),FoodInventoryImage.fromBytes(n.getByteArray("sourceBeforeImage")),FoodInventoryImage.fromBytes(n.getByteArray("sourceAfterImage")),FoodScatterSaveEvidence.route(n.get("sourceRoute")),n.getDouble("sourceX"),n.getDouble("sourceY"),n.getDouble("sourceZ"),FoodEndpointBirth.fromNbt(n.get("targetBirth")),FoodEndpointReceipt.fromNbt(n.get("targetBefore")),FoodInventoryImage.fromBytes(n.getByteArray("targetBeforeImage")),FoodInventoryImage.fromBytes(n.getByteArray("targetAfterImage")),FoodScatterSaveEvidence.route(n.get("targetRoute")),n.getDouble("targetX"),n.getDouble("targetY"),n.getDouble("targetZ"),BeforeCapture.fromNbt(n.get("sourceBaseline")),BeforeCapture.fromNbt(n.get("targetBaseline")),n.getString("provider"),n.getLong("generation"),n.getLong("requiredWalSequence"));p.requireNativeLayout(lookup);if(!Arrays.equals(bytes,p.encode()))throw invalid();return p;}
    static IllegalArgumentException invalid(){return new IllegalArgumentException("food-child-pickup-plan-invalid");}
}
