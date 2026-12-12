package dev.zyzy.jev.city.durability;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class FoodRejectedSnapshotEvidenceTest {
    @TempDir Path temp;
    private final UUID owner=UUID.randomUUID(),worker=UUID.randomUUID();
    private record Held(OrderedSaveAdmission.Capture capture,CompletableFuture<OrderedSaveAdmission.Permit> permit,
                        CompletionStage<Void> completion,AtomicInteger writes) { }
    private Held held(byte[] payload) {
        var gate=new OrderedSaveAdmission(new OrderedSaveAdmission.Owner(worker,"minecraft:overworld","entities"),
                2,Math.max(1,payload.length),Runnable::run);
        var permit=new CompletableFuture<OrderedSaveAdmission.Permit>();var writes=new AtomicInteger();
        var submission=gate.submit(new OrderedSaveAdmission.Chunk(-3,7),UUID.randomUUID(),OrderedSaveAdmission.Kind.SNAPSHOT,
                payload,capture->permit,capture->{writes.incrementAndGet();return CompletableFuture.completedFuture(null);});
        return new Held(submission.capture(),permit,submission.completion(),writes);
    }
    private Path directory(){return temp.resolve("evidence").resolve(owner.toString());}
    private String sha(byte[] bytes)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}

    @Test void completeOriginalBytesAndFrozenRouteMetadataAreDiagnosticOnlyAndNeverAuthorize()throws Exception {
        var root=temp.resolve("evidence");var evidence=new FoodRejectedSnapshotEvidence(root,owner);
        assertFalse(Files.exists(root));assertEquals(0,evidence.status().attempts());assertFalse(Files.exists(root));
        byte[] raw={10,0,0,1,2,3,(byte)255};var held=held(raw);UUID endpoint=UUID.randomUUID();
        var routes=Map.of(endpoint,new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",-3,7));
        evidence.record(held.capture(),FoodRejectedSnapshotEvidence.Reason.HEAD_OR_IMAGE_CONFLICT,19,"a".repeat(64),routes);
        assertArrayEquals(raw,Files.readAllBytes(directory().resolve("sample-1.nbt")));
        var json=JsonParser.parseString(Files.readString(directory().resolve("sample-1.json"))).getAsJsonObject();
        assertTrue(json.get("diagnosticOnly").getAsBoolean());assertFalse(json.get("authorization").getAsBoolean());assertFalse(json.get("forceProof").getAsBoolean());
        assertEquals(sha(raw),json.get("sha256").getAsString());assertEquals(held.capture().digest(),json.get("captureDigest").getAsString());
        assertEquals(worker.toString(),json.get("worker").getAsString());assertEquals("minecraft:overworld",json.get("dimension").getAsString());
        assertEquals("entities",json.get("storageType").getAsString());assertEquals(-3,json.get("chunkX").getAsInt());assertEquals(7,json.get("chunkZ").getAsInt());
        assertEquals(held.capture().sequence(),json.get("captureSequence").getAsLong());assertEquals(19,json.get("authoritySequence").getAsLong());
        var route=json.getAsJsonArray("expectedRoutes").get(0).getAsJsonObject();assertEquals(endpoint.toString(),route.get("endpoint").getAsString());
        assertEquals(-3,route.get("chunkX").getAsInt());assertEquals(7,route.get("chunkZ").getAsInt());
        assertEquals(1,evidence.status().recorded());assertEquals(0,held.writes().get());assertFalse(held.permit().isDone());assertFalse(held.completion().toCompletableFuture().isDone());
        held.permit().completeExceptionally(new IllegalStateException("original-validator-rejection"));
        assertTrue(held.completion().toCompletableFuture().isCompletedExceptionally());assertEquals(0,held.writes().get());
    }
    @Test void fourAttemptBoundNeverOverwritesExistingOwnerFilesAndStatusIsImmutable()throws Exception {
        var evidence=new FoodRejectedSnapshotEvidence(temp.resolve("evidence"),owner);var held=held(new byte[]{1});
        for(int i=0;i<6;i++)evidence.record(held.capture(),FoodRejectedSnapshotEvidence.Reason.SNAPSHOT_INVALID,3,"b".repeat(64),Map.of());
        assertEquals(4,evidence.status().attempts());assertEquals(4,evidence.status().recorded());assertEquals(2,evidence.status().skipped());
        try(var files=Files.list(directory())){assertEquals(8,files.count());}
        byte[] original=Files.readAllBytes(directory().resolve("sample-1.nbt"));String json=Files.readString(directory().resolve("sample-1.json"));
        var reopened=new FoodRejectedSnapshotEvidence(temp.resolve("evidence"),owner);
        reopened.record(held(new byte[]{99}).capture(),FoodRejectedSnapshotEvidence.Reason.HEAD_OR_IMAGE_CONFLICT,4,"c".repeat(64),Map.of());
        assertEquals(0,reopened.status().recorded());assertEquals(1,reopened.status().failed());assertEquals("EVIDENCE_IO_FAILED",reopened.status().lastError());
        assertArrayEquals(original,Files.readAllBytes(directory().resolve("sample-1.nbt")));assertEquals(json,Files.readString(directory().resolve("sample-1.json")));
        var snapshot=evidence.status();assertThrows(UnsupportedOperationException.class,()->snapshot.samples().clear());
        assertEquals(4,snapshot.samples().size());
    }
    @Test void ioFailureDoesNotThrowExposeBodyOrTurnAnAuthorizationFailureIntoAWrite()throws Exception {
        var blocked=temp.resolve("not-a-directory");Files.writeString(blocked,"private unrelated contents");
        var evidence=new FoodRejectedSnapshotEvidence(blocked,owner);var held=held(new byte[]{4,5});
        assertDoesNotThrow(()->evidence.record(held.capture(),FoodRejectedSnapshotEvidence.Reason.OWNER_UNAVAILABLE,0,null,Map.of()));
        assertEquals(1,evidence.status().failed());assertEquals("EVIDENCE_IO_FAILED",evidence.status().lastError());
        assertEquals("private unrelated contents",Files.readString(blocked));assertFalse(evidence.status().toString().contains("private unrelated"));
        assertFalse(held.permit().isDone());assertEquals(0,held.writes().get());
        var original=new IllegalStateException("original rejected authorization");held.permit().completeExceptionally(original);
        assertTrue(held.completion().toCompletableFuture().isCompletedExceptionally());assertEquals(0,held.writes().get());
    }
    @Test void oversizeOrUnboundedMetadataConsumesOnlyBoundedFailureSlotWithoutWriting()throws Exception {
        var root=temp.resolve("evidence");var evidence=new FoodRejectedSnapshotEvidence(root,owner);
        var tooBig=held(new byte[FoodSaveAdmissionBridge.MAX_SNAPSHOT_BYTES+1]);
        evidence.record(tooBig.capture(),FoodRejectedSnapshotEvidence.Reason.SNAPSHOT_INVALID,1,"d".repeat(64),Map.of());
        assertEquals("EVIDENCE_INPUT_INVALID",evidence.status().lastError());assertFalse(Files.exists(root));
        var tooMany=new HashMap<UUID,FoodEndpointSaveWitness.Route>();
        for(int i=0;i<=FoodRejectedSnapshotEvidence.MAX_EXPECTED_ROUTES;i++)tooMany.put(UUID.randomUUID(),new FoodEndpointSaveWitness.Route("minecraft:overworld","entities",0,0));
        evidence.record(held(new byte[]{1}).capture(),FoodRejectedSnapshotEvidence.Reason.EXPECTED_ENDPOINT_ABSENT,1,"d".repeat(64),tooMany);
        assertEquals(2,evidence.status().failed());assertFalse(Files.exists(root));
        assertFalse(tooBig.permit().isDone());assertEquals(0,tooBig.writes().get());
    }
}
