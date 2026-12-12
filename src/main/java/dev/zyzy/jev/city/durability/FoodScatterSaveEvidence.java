package dev.zyzy.jev.city.durability;

import java.util.*;
import net.minecraft.nbt.*;

/** Immutable native evidence claims. The owner must bind these fields to real
 * capture bytes, worker writes/force/sync and admission fences before append.
 * Witness and admission sessions have independent namespaces. */
public final class FoodScatterSaveEvidence {
    private FoodScatterSaveEvidence() {}
    public record CaptureKey(UUID admissionSession,UUID workerGeneration,FoodEndpointSaveWitness.Route route,
            long captureSequence,OrderedSaveAdmission.Kind kind,int byteLength,String admissionDigest,
            String snapshotDigest,long forcedJournalSequence) {
        public CaptureKey {
            if(admissionSession==null||workerGeneration==null||route==null||captureSequence<1||kind==null
                    ||byteLength<0||byteLength>FoodSaveAdmissionBridge.MAX_SNAPSHOT_BYTES||!hash(admissionDigest)||!hash(snapshotDigest)
                    ||forcedJournalSequence<1||(kind==OrderedSaveAdmission.Kind.DELETION)!=(byteLength==0)
                    ||kind==OrderedSaveAdmission.Kind.EMPTY_ENTITY_CHUNK&&!"entities".equals(route.storageType()))throw invalid();
        }
        public NbtCompound toNbt(){var n=base();n.putUuid("session",admissionSession);n.putUuid("worker",workerGeneration);n.put("route",routeNbt(route));
            n.putLong("captureSequence",captureSequence);n.putString("kind",kind.name());n.putInt("byteLength",byteLength);
            n.putString("admissionDigest",admissionDigest);n.putString("snapshotDigest",snapshotDigest);n.putLong("forcedJournalSequence",forcedJournalSequence);return n;}
        public static CaptureKey fromNbt(NbtElement raw){var n=compound(raw,Set.of("schema","session","worker","route","captureSequence","kind","byteLength","admissionDigest","snapshotDigest","forcedJournalSequence"));
            uuid(n,"session");uuid(n,"worker");types(n,4,"captureSequence","forcedJournalSequence");types(n,8,"kind","admissionDigest","snapshotDigest");types(n,3,"byteLength");types(n,10,"route");
            return new CaptureKey(n.getUuid("session"),n.getUuid("worker"),FoodScatterSaveEvidence.route(n.get("route")),n.getLong("captureSequence"),OrderedSaveAdmission.Kind.valueOf(n.getString("kind")),n.getInt("byteLength"),n.getString("admissionDigest"),n.getString("snapshotDigest"),n.getLong("forcedJournalSequence"));}
    }
    /** Used for a real positive OR negative write; role/manifest is verified by
     * its containing record. Name does not grant presence or save permission. */
    public record PositiveCapture(UUID ownerSession,UUID watchId,CaptureKey capture,long writeEpoch,long syncEpoch) {
        public PositiveCapture {if(ownerSession==null||watchId==null||capture==null||writeEpoch<1||syncEpoch<1)throw invalid();}
        public FoodEndpointSaveWitness.Route route(){return capture.route();}
        public String snapshotDigest(){return capture.snapshotDigest();}
        public NbtCompound toNbt(){var n=base();n.putUuid("ownerSession",ownerSession);n.putUuid("watchId",watchId);n.put("capture",capture.toNbt());n.putLong("writeEpoch",writeEpoch);n.putLong("syncEpoch",syncEpoch);return n;}
        public static PositiveCapture fromNbt(NbtElement raw){var n=compound(raw,Set.of("schema","ownerSession","watchId","capture","writeEpoch","syncEpoch"));uuid(n,"ownerSession");uuid(n,"watchId");types(n,10,"capture");types(n,4,"writeEpoch","syncEpoch");return new PositiveCapture(n.getUuid("ownerSession"),n.getUuid("watchId"),CaptureKey.fromNbt(n.get("capture")),n.getLong("writeEpoch"),n.getLong("syncEpoch"));}
    }
    public record FenceCut(UUID admissionSession,UUID workerGeneration,FoodEndpointSaveWitness.Route route,
            long epoch,long submissionSequence,long gateCaptureCut) {
        public FenceCut {if(admissionSession==null||workerGeneration==null||route==null||epoch<1||submissionSequence<0||gateCaptureCut<0)throw invalid();}
        public void requireCoverage(CaptureKey key){if(!admissionSession.equals(key.admissionSession())||!workerGeneration.equals(key.workerGeneration())||!route.equals(key.route())||gateCaptureCut<key.captureSequence())throw invalid();}
        public NbtCompound toNbt(){var n=base();n.putUuid("session",admissionSession);n.putUuid("worker",workerGeneration);n.put("route",routeNbt(route));n.putLong("epoch",epoch);n.putLong("submissionSequence",submissionSequence);n.putLong("gateCaptureCut",gateCaptureCut);return n;}
        public static FenceCut fromNbt(NbtElement raw){var n=compound(raw,Set.of("schema","session","worker","route","epoch","submissionSequence","gateCaptureCut"));uuid(n,"session");uuid(n,"worker");types(n,10,"route");types(n,4,"epoch","submissionSequence","gateCaptureCut");return new FenceCut(n.getUuid("session"),n.getUuid("worker"),FoodScatterSaveEvidence.route(n.get("route")),n.getLong("epoch"),n.getLong("submissionSequence"),n.getLong("gateCaptureCut"));}
    }
    /** Actual persisted native directory/worker read, not a loaded-entity query
     * or a native write Positive. Presence and source images are checked by owner. */
    public record NativeReadCut(UUID readSession,long writeGeneration) {
        public NativeReadCut {if(readSession==null||writeGeneration<0)throw invalid();}
        public NbtCompound toNbt(){var n=base();n.putUuid("session",readSession);n.putLong("generation",writeGeneration);return n;}
        public static NativeReadCut fromNbt(NbtElement raw){var n=compound(raw,Set.of("schema","session","generation"));uuid(n,"session");types(n,4,"generation");return new NativeReadCut(n.getUuid("session"),n.getLong("generation"));}
    }
    /** The owner constructs verifiedCut only after this original worker's
     * jev$legacyVerifyCut(batch.readSession, batch.writeGeneration) succeeds. */
    public record RouteRead(FoodEndpointSaveWitness.Route route,UUID readSession,long writeGeneration,
            NativeReadCut verifiedCut,int byteLength,String snapshotDigest) {
        public RouteRead {if(route==null||readSession==null||writeGeneration<0||verifiedCut==null
                    ||!readSession.equals(verifiedCut.readSession())||writeGeneration!=verifiedCut.writeGeneration()
                    ||byteLength<0||byteLength>FoodSaveAdmissionBridge.MAX_SNAPSHOT_BYTES||!hash(snapshotDigest))throw invalid();}
        public NbtCompound toNbt(){var n=base();n.put("route",routeNbt(route));n.putUuid("session",readSession);n.putLong("generation",writeGeneration);n.put("verifiedCut",verifiedCut.toNbt());n.putInt("byteLength",byteLength);n.putString("snapshotDigest",snapshotDigest);return n;}
        public static RouteRead fromNbt(NbtElement raw){var n=compound(raw,Set.of("schema","route","session","generation","verifiedCut","byteLength","snapshotDigest"));types(n,10,"route","verifiedCut");uuid(n,"session");types(n,4,"generation");types(n,3,"byteLength");types(n,8,"snapshotDigest");return new RouteRead(FoodScatterSaveEvidence.route(n.get("route")),n.getUuid("session"),n.getLong("generation"),NativeReadCut.fromNbt(n.get("verifiedCut")),n.getInt("byteLength"),n.getString("snapshotDigest"));}
    }
    public record ReadEvidence(String directoryManifestDigest,String scanDigest,
            int scannedChunks,List<RouteRead> routes) {
        public ReadEvidence {
            if(!hash(directoryManifestDigest)||!hash(scanDigest)||scannedChunks<1||scannedChunks>65536||routes==null||routes.isEmpty()||routes.size()>16||routes.stream().anyMatch(Objects::isNull))throw invalid();
            routes=List.copyOf(routes);var seen=new HashSet<FoodEndpointSaveWitness.Route>();var workers=new HashMap<String,NativeReadCut>();var sessions=new HashMap<UUID,String>();
            for(var r:routes){if(!seen.add(r.route()))throw invalid();var worker=r.route().dimension()+"/"+r.route().storageType();var previous=workers.putIfAbsent(worker,r.verifiedCut());if(previous!=null&&!previous.equals(r.verifiedCut()))throw invalid();var other=sessions.putIfAbsent(r.readSession(),worker);if(other!=null&&!other.equals(worker))throw invalid();}
        }
        public NbtCompound toNbt(){var n=base();n.putString("directory",directoryManifestDigest);n.putString("scan",scanDigest);n.putInt("scannedChunks",scannedChunks);var l=new NbtList();routes.forEach(r->l.add(r.toNbt()));n.put("routes",l);return n;}
        public static ReadEvidence fromNbt(NbtElement raw){var n=compound(raw,Set.of("schema","directory","scan","scannedChunks","routes"));types(n,8,"directory","scan");types(n,3,"scannedChunks");types(n,9,"routes");var l=n.getList("routes",10);if(l.size()==0||l.size()>16)throw invalid();var r=new ArrayList<RouteRead>();for(int i=0;i<l.size();i++)r.add(RouteRead.fromNbt(l.getCompound(i)));return new ReadEvidence(n.getString("directory"),n.getString("scan"),n.getInt("scannedChunks"),r);}
    }
    static boolean hash(String value){return value!=null&&value.matches("[0-9a-f]{64}");}
    static NbtCompound base(){var n=new NbtCompound();n.putInt("schema",1);return n;}
    static NbtCompound compound(NbtElement raw,Set<String> fields){if(!(raw instanceof NbtCompound n)||!n.getKeys().equals(fields)||!n.contains("schema",3)||n.getInt("schema")!=1)throw invalid();return n;}
    static void types(NbtCompound n,int type,String...names){for(var name:names)if(!n.contains(name,type))throw invalid();}
    static void uuid(NbtCompound n,String name){if(!n.contains(name,11)||!n.containsUuid(name))throw invalid();}
    static NbtCompound routeNbt(FoodEndpointSaveWitness.Route r){return FoodResidentMigrationMarker.routeNbt(r);}
    static FoodEndpointSaveWitness.Route route(NbtElement e){if(!(e instanceof NbtCompound n))throw invalid();return FoodResidentMigrationMarker.route(n);}
    static IllegalArgumentException invalid(){return new IllegalArgumentException("food-scatter-evidence-invalid");}
}
