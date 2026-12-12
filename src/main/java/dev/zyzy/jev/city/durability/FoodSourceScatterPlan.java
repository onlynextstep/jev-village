package dev.zyzy.jev.city.durability;

import java.io.*;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryWrapper;

/** Full immutable actual whole-break facts. It never recreates an entity, grants
 * a permit, proves a save or replaces native Item bytes. Final tags are derived
 * after hashing this plan; no self-referential tag enters the canonical plan. */
public final class FoodSourceScatterPlan {
    public static final int MAX_BYTES=128*1024,PART_BYTES=16*1024,MAX_PARTS=8,MAX_BLOCK_LOOT=32,MAX_CHILDREN=302;
    public record BlockLoot(int ordinal,UUID childUuid,UUID incarnation,FoodInventoryImage image,
            double x,double y,double z,FoodEndpointSaveWitness.Route route,boolean spawnAttempted,boolean spawned) {
        public BlockLoot {if(ordinal<271||ordinal>302||childUuid==null||incarnation==null||image==null||image.size()!=1||count(image)<1||!spawnAttempted||!validPosition(x,y,z,route))throw invalid();}
    }
    /** Stable ordinals: native inventory split 1..270; native block loot 271..302.
     * This is not an invented cross-role execution order. */
    public record Child(int ledgerOrdinal,int sourceSlot,UUID childUuid,UUID incarnation,double x,double y,double z,
            FoodEndpointSaveWitness.Route route,FoodInventoryImage image,boolean spawned,
            FoodScatterItemOrigin provisionalOrigin,FoodScatterItemOrigin finalOrigin,FoodEndpointReceipt finalReceipt) {
        public FoodScatterItemOrigin.Role role(){return provisionalOrigin.role();}
        public int ordinal(){return provisionalOrigin.ordinal();}
    }
    private final UUID operationId;
    private final long requiredWalSequence;
    private final FoodEndpointBirth sourceBirth;
    private final FoodEndpointReceipt sourceBefore;
    private final FoodEndpointSaveWitness.Route sourceRoute;
    private final FoodScatterSaveEvidence.PositiveCapture sourceBaseline;
    private final FoodScatterSaveEvidence.FenceCut sourceBaselineFence;
    private final List<FoodScatterSaveEvidence.FenceCut> initialCuts;
    private final FoodScatterObservation observation;
    private final List<UUID> splitIncarnations;
    private final List<BlockLoot> blockLoot;
    private final byte[] encoded;
    private final String hash;
    public FoodSourceScatterPlan(UUID operationId,long requiredWalSequence,FoodEndpointBirth sourceBirth,
            FoodEndpointReceipt sourceBefore,FoodEndpointSaveWitness.Route sourceRoute,
            FoodScatterSaveEvidence.PositiveCapture sourceBaseline,FoodScatterSaveEvidence.FenceCut sourceBaselineFence,
            List<FoodScatterSaveEvidence.FenceCut> initialCuts,FoodScatterObservation observation,
            List<UUID> splitIncarnations,List<BlockLoot> blockLoot) {
        if(operationId==null||requiredWalSequence<1||sourceBirth==null||sourceBefore==null||sourceRoute==null||sourceBaseline==null
                ||sourceBaselineFence==null||initialCuts==null||initialCuts.isEmpty()||initialCuts.size()>16||initialCuts.stream().anyMatch(Objects::isNull)
                ||observation==null||splitIncarnations==null||blockLoot==null||blockLoot.size()>MAX_BLOCK_LOOT
                ||splitIncarnations.size()!=observation.splits().size()||splitIncarnations.stream().anyMatch(Objects::isNull)||blockLoot.stream().anyMatch(Objects::isNull))throw invalid();
        var identity=sourceBefore.identity();
        if(identity.kind()!=FoodEndpointReceipt.Kind.BARREL||!identity.equals(sourceBirth.identity())||!sourceBefore.journalId().equals(sourceBirth.journalId())
                ||!sourceBefore.equals(observation.sourceReceipt())||!operationId.equals(observation.observationId())
                ||!sourceRoute.equals(new FoodEndpointSaveWitness.Route(identity.dimension(),"chunk",identity.x()>>4,identity.z()>>4))
                ||!sourceBaseline.route().equals(sourceRoute)||sourceBaseline.capture().kind()!=OrderedSaveAdmission.Kind.SNAPSHOT
                ||sourceBaseline.capture().forcedJournalSequence()<sourceBefore.requiredWalSequence()
                ||sourceBirth.requiredWalSequence()>=sourceBefore.requiredWalSequence()||requiredWalSequence<=sourceBaseline.capture().forcedJournalSequence()
                ||sourceBefore.revision()==Long.MAX_VALUE||!Set.of(FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.Phase.BASELINE).contains(sourceBefore.phase())
                ||!sourceBefore.imageHash().equals(observation.sourceBefore().digest()))throw invalid();
        sourceBaselineFence.requireCoverage(sourceBaseline.capture());
        var routes=new HashSet<FoodEndpointSaveWitness.Route>();for(var c:initialCuts)if(!c.route().dimension().equals(identity.dimension())||!c.admissionSession().equals(sourceBaselineFence.admissionSession())||!routes.add(c.route()))throw invalid();
        if(!routes.contains(sourceRoute))throw invalid();
        var ids=new HashSet<UUID>();var incarnations=new HashSet<UUID>();
        for(int i=0;i<observation.splits().size();i++){var s=observation.splits().get(i);if(!ids.add(s.childUuid())||!incarnations.add(splitIncarnations.get(i))||splitIncarnations.get(i).equals(identity.incarnation())||!routes.contains(s.childRoute())||s.childUuid().equals(identity.endpointId()))throw invalid();}
        for(int i=0;i<blockLoot.size();i++){var b=blockLoot.get(i);if(b.ordinal()!=271+i||!ids.add(b.childUuid())||!incarnations.add(b.incarnation())||b.incarnation().equals(identity.incarnation())||!routes.contains(b.route())||b.childUuid().equals(identity.endpointId())||!b.route().dimension().equals(identity.dimension()))throw invalid();}
        this.operationId=operationId;this.requiredWalSequence=requiredWalSequence;this.sourceBirth=sourceBirth;this.sourceBefore=sourceBefore;this.sourceRoute=sourceRoute;
        this.sourceBaseline=sourceBaseline;this.sourceBaselineFence=sourceBaselineFence;this.initialCuts=List.copyOf(initialCuts);this.observation=observation;
        this.splitIncarnations=List.copyOf(splitIncarnations);this.blockLoot=List.copyOf(blockLoot);
        encoded=FoodInventoryImage.canonicalBytes(toNbt(),MAX_BYTES);hash=FoodResidentMigrationPlan.digest(encoded);
    }
    public UUID operationId(){return operationId;} public long requiredWalSequence(){return requiredWalSequence;}
    public FoodEndpointBirth sourceBirth(){return sourceBirth;} public FoodEndpointReceipt sourceBefore(){return sourceBefore;}
    public FoodEndpointSaveWitness.Route sourceRoute(){return sourceRoute;} public FoodScatterSaveEvidence.PositiveCapture sourceBaseline(){return sourceBaseline;}
    public FoodScatterSaveEvidence.FenceCut sourceBaselineFence(){return sourceBaselineFence;} public List<FoodScatterSaveEvidence.FenceCut> initialCuts(){return initialCuts;}
    public FoodScatterObservation observation(){return observation;} public List<UUID> splitIncarnations(){return splitIncarnations;} public List<BlockLoot> blockLoot(){return blockLoot;}
    public FoodInventoryImage sourceBeforeImage(){return observation.sourceBefore();} public FoodInventoryImage sourceEmptyImage(){return observation.sourceAfter();}
    public int childCount(){return splitIncarnations.size()+blockLoot.size();} public String headHash(){return hash;} public byte[] encode(){return encoded.clone();}
    public Set<Integer> ordinals(){var set=new TreeSet<Integer>();for(int i=1;i<=splitIncarnations.size();i++)set.add(i);for(var b:blockLoot)set.add(b.ordinal());return Collections.unmodifiableSet(set);}
    public List<Child> children(){return ordinals().stream().map(this::child).toList();}
    public Child childByOrdinal(int ordinal){return child(ordinal);}
    public Child child(int ledgerOrdinal){
        if(!ordinals().contains(ledgerOrdinal))throw invalid();int ordinal,slot;UUID id,incarnation;double x,y,z;FoodInventoryImage image;FoodEndpointSaveWitness.Route route;boolean spawned;FoodScatterItemOrigin.Role role;
        if(ledgerOrdinal<=splitIncarnations.size()){var s=observation.splits().get(ledgerOrdinal-1);ordinal=s.ordinal();slot=s.slot();id=s.childUuid();incarnation=splitIncarnations.get(ledgerOrdinal-1);x=s.childX();y=s.childY();z=s.childZ();image=s.stack();route=s.childRoute();spawned=s.spawned();role=FoodScatterItemOrigin.Role.INVENTORY_SPLIT;}
        else {var b=blockLoot.get(ledgerOrdinal-271);ordinal=b.ordinal();slot=-1;id=b.childUuid();incarnation=b.incarnation();x=b.x();y=b.y();z=b.z();image=b.image();route=b.route();spawned=b.spawned();role=FoodScatterItemOrigin.Role.BLOCK_LOOT;}
        var provisional=FoodScatterItemOrigin.provisional(sourceBefore.journalId(),operationId,sourceBefore.identity(),sourceBefore.headHash(),role,ordinal,id,incarnation,route,image.digest());
        var origin=provisional.finalized(hash,requiredWalSequence);
        var receipt=FoodEndpointReceipt.create(sourceBefore.journalId(),origin.itemIdentity(floor(x),floor(y),floor(z)),0,operationId,null,FoodEndpointReceipt.Phase.ANCHOR,FoodEndpointReceipt.ZERO_HASH,image.digest(),requiredWalSequence);
        return new Child(ledgerOrdinal,slot,id,incarnation,x,y,z,route,image,spawned,provisional,origin,receipt);
    }
    public Child child(FoodScatterItemOrigin.Role role,int ordinal){var c=child(ordinal);if(c.role()!=role)throw invalid();return c;}
    public NbtCompound toNbt(){var n=FoodScatterSaveEvidence.base();n.putUuid("operation",operationId);n.putLong("requiredWalSequence",requiredWalSequence);n.put("sourceBirth",sourceBirth.toNbt());n.put("sourceBefore",sourceBefore.toNbt());n.put("sourceRoute",FoodScatterSaveEvidence.routeNbt(sourceRoute));
        n.put("baseline",sourceBaseline.toNbt());n.put("baselineFence",sourceBaselineFence.toNbt());var cuts=new NbtList();initialCuts.forEach(c->cuts.add(c.toNbt()));n.put("initialCuts",cuts);n.putByteArray("observation",observation.encode());
        var incarnations=new NbtList();splitIncarnations.forEach(u->incarnations.add(uuidArray(u)));n.put("incarnations",incarnations);var loot=new NbtList();for(var b:blockLoot){var s=FoodScatterSaveEvidence.base();s.putInt("ordinal",b.ordinal());s.putUuid("uuid",b.childUuid());s.putUuid("incarnation",b.incarnation());s.putByteArray("image",b.image().bytes());s.putDouble("x",b.x());s.putDouble("y",b.y());s.putDouble("z",b.z());s.put("route",FoodScatterSaveEvidence.routeNbt(b.route()));s.putBoolean("attempted",b.spawnAttempted());s.putBoolean("spawned",b.spawned());loot.add(s);}n.put("blockLoot",loot);return n;}
    public static FoodSourceScatterPlan fromNbt(NbtElement raw){var n=FoodScatterSaveEvidence.compound(raw,Set.of("schema","operation","requiredWalSequence","sourceBirth","sourceBefore","sourceRoute","baseline","baselineFence","initialCuts","observation","incarnations","blockLoot"));FoodScatterSaveEvidence.uuid(n,"operation");FoodScatterSaveEvidence.types(n,4,"requiredWalSequence");FoodScatterSaveEvidence.types(n,10,"sourceBirth","sourceBefore","sourceRoute","baseline","baselineFence");FoodScatterSaveEvidence.types(n,7,"observation");FoodScatterSaveEvidence.types(n,9,"initialCuts","incarnations","blockLoot");
        var cuts=new ArrayList<FoodScatterSaveEvidence.FenceCut>();var cl=n.getList("initialCuts",10);if(cl.size()<1||cl.size()>16)throw invalid();for(int i=0;i<cl.size();i++)cuts.add(FoodScatterSaveEvidence.FenceCut.fromNbt(cl.getCompound(i)));
        var ids=new ArrayList<UUID>();var il=(NbtList)n.get("incarnations");if(il.size()>270||!il.isEmpty()&&il.getHeldType()!=11)throw invalid();for(var v:il){var a=((NbtIntArray)v).getIntArray();if(a.length!=4)throw invalid();ids.add(new UUID((long)a[0]<<32|(a[1]&0xffffffffL),(long)a[2]<<32|(a[3]&0xffffffffL)));}
        var loot=new ArrayList<BlockLoot>();var actualLoot=(NbtList)n.get("blockLoot");if(!actualLoot.isEmpty()&&actualLoot.getHeldType()!=10)throw invalid();var bl=n.getList("blockLoot",10);if(bl.size()>MAX_BLOCK_LOOT)throw invalid();for(int i=0;i<bl.size();i++){var b=FoodScatterSaveEvidence.compound(bl.getCompound(i),Set.of("schema","ordinal","uuid","incarnation","image","x","y","z","route","attempted","spawned"));FoodScatterSaveEvidence.uuid(b,"uuid");FoodScatterSaveEvidence.uuid(b,"incarnation");FoodScatterSaveEvidence.types(b,3,"ordinal");FoodScatterSaveEvidence.types(b,7,"image");FoodScatterSaveEvidence.types(b,6,"x","y","z");FoodScatterSaveEvidence.types(b,10,"route");boolean a=bool(b,"attempted"),s=bool(b,"spawned");loot.add(new BlockLoot(b.getInt("ordinal"),b.getUuid("uuid"),b.getUuid("incarnation"),FoodInventoryImage.fromBytes(b.getByteArray("image")),b.getDouble("x"),b.getDouble("y"),b.getDouble("z"),FoodScatterSaveEvidence.route(b.get("route")),a,s));}
        return new FoodSourceScatterPlan(n.getUuid("operation"),n.getLong("requiredWalSequence"),FoodEndpointBirth.fromNbt(n.get("sourceBirth")),FoodEndpointReceipt.fromNbt(n.get("sourceBefore")),FoodScatterSaveEvidence.route(n.get("sourceRoute")),FoodScatterSaveEvidence.PositiveCapture.fromNbt(n.get("baseline")),FoodScatterSaveEvidence.FenceCut.fromNbt(n.get("baselineFence")),cuts,FoodScatterObservation.decode(n.getByteArray("observation")),ids,loot);}
    public static FoodSourceScatterPlan decode(byte[] bytes,RegistryWrapper.WrapperLookup lookup){if(bytes==null||bytes.length<4||bytes.length>MAX_BYTES)throw invalid();var own=bytes.clone();try(var in=new DataInputStream(new ByteArrayInputStream(own))){var n=NbtIo.readCompound(in,new NbtSizeTracker(1024*1024,64));if(in.available()!=0||!Arrays.equals(own,FoodInventoryImage.canonicalBytes(n,MAX_BYTES)))throw invalid();var p=fromNbt(n);if(!Arrays.equals(own,p.encode()))throw invalid();p.sourceBeforeImage().decodeStacks(lookup);for(var b:p.blockLoot)b.image().decodeStacks(lookup);return p;}catch(IOException|RuntimeException malformed){throw new IllegalArgumentException("food-source-scatter-plan-invalid",malformed);}}
    public List<FoodSourceScatterRecords.Part> parts(long firstSequence){int total=(encoded.length+PART_BYTES-1)/PART_BYTES;if(total<1||total>MAX_PARTS||firstSequence<1||firstSequence+total!=requiredWalSequence)throw invalid();var result=new ArrayList<FoodSourceScatterRecords.Part>();for(int i=0;i<total;i++)result.add(new FoodSourceScatterRecords.Part(operationId,i+1,total,encoded.length,hash,Arrays.copyOfRange(encoded,i*PART_BYTES,Math.min(encoded.length,(i+1)*PART_BYTES)),firstSequence+i));return List.copyOf(result);}
    public FoodEndpointReceipt sourceFinalReceipt(){return sourceSuccessor(FoodEndpointReceipt.Phase.SCATTERED,sourceEmptyImage(),requiredWalSequence);}
    public FoodEndpointReceipt sourceSuccessor(FoodEndpointReceipt.Phase phase,FoodInventoryImage image,long sequence){if(phase!=FoodEndpointReceipt.Phase.BASELINE&&phase!=FoodEndpointReceipt.Phase.SCATTERED||sequence<requiredWalSequence||phase==FoodEndpointReceipt.Phase.BASELINE&&sequence==requiredWalSequence)throw invalid();return FoodEndpointReceipt.create(sourceBefore.journalId(),sourceBefore.identity(),Math.addExact(sourceBefore.revision(),1),operationId,operationId,phase,sourceBefore.headHash(),image.digest(),sequence);}
    static FoodInventoryImage withCount(FoodInventoryImage one,int q){if(one.size()!=1||q<0||q>99)throw invalid();var n=FoodInventoryImage.readCanonical(one.bytes(),FoodInventoryImage.MAX_BYTES);var slot=n.getList("slots",10).getCompound(0);if(q==0){slot.remove("stack");slot.putBoolean("empty",true);}else{if(!slot.contains("stack",10))throw invalid();slot.getCompound("stack").putInt("count",q);}return FoodInventoryImage.fromBytes(FoodInventoryImage.canonicalBytes(n,FoodInventoryImage.MAX_BYTES));}
    static int count(FoodInventoryImage one){var s=FoodInventoryImage.readCanonical(one.bytes(),FoodInventoryImage.MAX_BYTES).getList("slots",10).getCompound(0);return s.contains("empty")?0:s.getCompound("stack").getInt("count");}
    static boolean same(FoodInventoryImage a,FoodInventoryImage b){return a!=null&&b!=null&&Arrays.equals(a.bytes(),b.bytes());}
    static NbtIntArray uuidArray(UUID u){return new NbtIntArray(new int[]{(int)(u.getMostSignificantBits()>>32),(int)u.getMostSignificantBits(),(int)(u.getLeastSignificantBits()>>32),(int)u.getLeastSignificantBits()});}
    private static boolean bool(NbtCompound n,String key){if(!n.contains(key,1)||n.getByte(key)<0||n.getByte(key)>1)throw invalid();return n.getByte(key)==1;}
    private static int floor(double v){double f=Math.floor(v);if(!Double.isFinite(f)||f<Integer.MIN_VALUE||f>Integer.MAX_VALUE)throw invalid();return(int)f;}
    private static boolean validPosition(double x,double y,double z,FoodEndpointSaveWitness.Route r){return r!=null&&"entities".equals(r.storageType())&&r.chunkX()==(floor(x)>>4)&&r.chunkZ()==(floor(z)>>4)&&Double.isFinite(y)&&y>=Integer.MIN_VALUE&&y<=Integer.MAX_VALUE;}
    static IllegalArgumentException invalid(){return new IllegalArgumentException("food-source-scatter-plan-invalid");}
    @Override public boolean equals(Object other){return other instanceof FoodSourceScatterPlan p&&Arrays.equals(encoded,p.encoded);}
    @Override public int hashCode(){return Arrays.hashCode(encoded);}
}
