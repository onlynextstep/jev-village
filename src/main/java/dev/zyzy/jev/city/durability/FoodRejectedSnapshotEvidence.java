package dev.zyzy.jev.city.durability;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/**
 * Bounded diagnostic snapshots. Invoke from the existing background validator only.
 * No force, authorization, Minecraft reads, worker thread, cleanup or cross-map lookup.
 */
public final class FoodRejectedSnapshotEvidence {
    public static final int MAX_SAMPLES=4,MAX_EXPECTED_ROUTES=256;
    private static final int MAX_METADATA_BYTES=1024*1024;
    public enum Reason { OWNER_UNAVAILABLE,SNAPSHOT_INVALID,HEAD_OR_IMAGE_CONFLICT,MANAGED_RECEIPT_MISSING,
        EXPECTED_ENDPOINT_ABSENT,ROUTE_CHANGE_REQUIRES_MIGRATION,UNEXPECTED_VALIDATION_FAILURE }
    public record Sample(int index,Reason reason,String result,String payloadFile,String metadataFile,String payloadSha256) { }
    public record Status(UUID owner,int attempts,int recorded,int failed,long skipped,String lastError,List<Sample> samples) {
        public Status { samples=List.copyOf(samples); }
    }
    private final UUID owner;
    private final Path root,directory;
    private final ArrayList<Sample> samples=new ArrayList<>();
    private int attempts,recorded,failed;
    private long skipped;
    private String lastError="NONE";

    /** No filesystem access occurs here or in status(). Root is supplied by the current map owner. */
    public FoodRejectedSnapshotEvidence(Path root,UUID owner) {
        this.owner=Objects.requireNonNull(owner);this.root=Objects.requireNonNull(root).toAbsolutePath().normalize();
        directory=this.root.resolve(owner.toString());
    }
    public synchronized Status status(){return new Status(owner,attempts,recorded,failed,skipped,lastError,samples);}

    /** A failed evidence write never replaces the caller's original authorization rejection. */
    public void record(OrderedSaveAdmission.Capture capture,Reason reason,long authoritySequence,String authorityHeadHash,
                       Map<UUID,FoodEndpointSaveWitness.Route> expectedRoutes) {
        final int index;
        synchronized(this) {
            if(attempts>=MAX_SAMPLES){if(skipped<Long.MAX_VALUE)skipped++;lastError="EVIDENCE_CAPACITY";return;}
            index=++attempts;
        }
        String payloadFile="sample-"+index+".nbt",metadataFile="sample-"+index+".json",digest=null;
        String result="EVIDENCE_INPUT_INVALID";
        try {
            if(capture==null || reason==null || authoritySequence<0
                    || (authorityHeadHash==null?authoritySequence!=0:!hash(authorityHeadHash))
                    || expectedRoutes==null || expectedRoutes.size()>MAX_EXPECTED_ROUTES)throw invalid();
            byte[] payload=capture.payload();
            if(payload.length>FoodSaveAdmissionBridge.MAX_SNAPSHOT_BYTES)throw invalid();
            digest=sha256(payload);
            var routes=new TreeMap<UUID,FoodEndpointSaveWitness.Route>();routes.putAll(expectedRoutes);
            String metadata=metadata(capture,reason,authoritySequence,authorityHeadHash,routes,digest,payloadFile,index);
            byte[] json=metadata.getBytes(StandardCharsets.UTF_8);if(json.length>MAX_METADATA_BYTES)throw invalid();
            result="EVIDENCE_IO_FAILED";
            rejectSymlinkAncestors(root);rejectSymlinkAncestors(directory);
            Files.createDirectories(directory);
            Files.write(directory.resolve(payloadFile),payload,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE);
            Files.write(directory.resolve(metadataFile),json,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE);
            result="RECORDED_DIAGNOSTIC_ONLY";
        } catch(IOException | RuntimeException failure) {
            // Deliberately do not include exception text, data bodies or environment values.
        }
        synchronized(this) {
            samples.add(new Sample(index,reason,result,payloadFile,metadataFile,digest));
            samples.sort(Comparator.comparingInt(Sample::index));
            if(result.equals("RECORDED_DIAGNOSTIC_ONLY")){recorded++;lastError="NONE";}
            else {failed++;lastError=result;}
        }
    }
    private String metadata(OrderedSaveAdmission.Capture c,Reason reason,long sequence,String head,
                            SortedMap<UUID,FoodEndpointSaveWitness.Route> routes,String digest,String file,int index) {
        var json=new StringBuilder("{\n\"schema\":1,\"diagnosticOnly\":true,\"authorization\":false,\"forceProof\":false,");
        json.append("\n\"owner\":").append(quoted(owner.toString())).append(",\"sample\":").append(index)
                .append(",\"reason\":").append(quoted(reason.name())).append(",\"payloadFile\":").append(quoted(file))
                .append(",\"payloadBytes\":").append(c.payload().length).append(",\"sha256\":").append(quoted(digest))
                .append(",\"kind\":").append(quoted(c.kind().name())).append(",\"worker\":").append(quoted(c.owner().session().toString()))
                .append(",\"dimension\":").append(quoted(c.owner().dimension())).append(",\"storageType\":").append(quoted(c.owner().storageType()))
                .append(",\"chunkX\":").append(c.chunk().x()).append(",\"chunkZ\":").append(c.chunk().z())
                .append(",\"captureSequence\":").append(c.sequence()).append(",\"captureTransaction\":").append(quoted(c.transaction().toString()))
                .append(",\"captureDigest\":").append(quoted(c.digest())).append(",\"authoritySequence\":").append(sequence)
                .append(",\"authorityHeadHash\":").append(head==null?"null":quoted(head)).append(",\"expectedRoutes\":[");
        boolean first=true;
        for(var entry:routes.entrySet()) {
            var route=Objects.requireNonNull(entry.getValue());if(!first)json.append(',');first=false;
            json.append("{\"endpoint\":").append(quoted(entry.getKey().toString()))
                    .append(",\"dimension\":").append(quoted(route.dimension())).append(",\"storageType\":").append(quoted(route.storageType()))
                    .append(",\"chunkX\":").append(route.chunkX()).append(",\"chunkZ\":").append(route.chunkZ()).append('}');
        }
        return json.append("]\n}\n").toString();
    }
    private static String quoted(String text) {
        if(text==null || text.length()>256)throw invalid();var result=new StringBuilder("\"");
        for(char value:text.toCharArray()) {
            if(value=='"'||value=='\\')result.append('\\').append(value);
            else if(value<32 || Character.isSurrogate(value))result.append(String.format(Locale.ROOT,"\\u%04x",(int)value));
            else result.append(value);
        }
        return result.append('"').toString();
    }
    private static void rejectSymlinkAncestors(Path path)throws IOException {
        Path cursor=path.getRoot();for(Path component:path){cursor=cursor.resolve(component);
            if(Files.exists(cursor,LinkOption.NOFOLLOW_LINKS)&&Files.isSymbolicLink(cursor))throw new IOException("diagnostic-symlink");}
    }
    private static boolean hash(String value){return value!=null&&value.matches("[0-9a-f]{64}");}
    private static String sha256(byte[] bytes) {
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}
        catch(NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
    }
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("EVIDENCE_INPUT_INVALID");}
}
