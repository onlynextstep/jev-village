package dev.zyzy.jev.network;

import com.google.gson.*;
import dev.zyzy.jev.ai.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

/** Explicit V1 fixed-sample probe, never run by ordinary JUnit/build. */
public final class VillagerLiveProbe {
    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Expected one new evidence path");
        String key = System.getenv("TYPESAFE_API_KEY");
        if (key == null || key.isBlank()) throw new IllegalStateException("TYPESAFE_API_KEY missing");
        Path output = Path.of(args[0]).toAbsolutePath();
        Files.createDirectories(output.getParent());
        String runId = "v1-fixed-" + UUID.randomUUID();
        JsonObject report = new JsonObject();
        report.addProperty("runId", runId);
        report.addProperty("requestLimit", 2);
        report.addProperty("sharedFixedLimit", 4);
        report.addProperty("questionVersion", JevHttpClient.VILLAGER_QUESTION_VERSION);
        report.addProperty("requestedModel", JevHttpClient.MODEL);
        report.addProperty("complete", false);
        JsonArray results = new JsonArray(); report.add("results", results);
        Gson gson = new GsonBuilder().serializeNulls().setPrettyPrinting().create();
        Files.writeString(output, gson.toJson(report), StandardOpenOption.CREATE_NEW);
        reserve(runId, 2);
        int attempts = 0, successes = 0;
        long input = 0, outputTokens = 0;
        try (JevHttpClient client = new JevHttpClient(key)) {
            for (boolean home : new boolean[]{false, true}) {
                if (attempts > 0) Thread.sleep(1100);
                var observation = new VillagerObservation(UUID.randomUUID(), 40, 18, 20,
                        true, false, home, home ? 12 : Double.NaN, Action.FLEE,
                        home ? Set.of(Action.FLEE, Action.GO_HOME) : Set.of(Action.FLEE));
                JsonObject row = new JsonObject();
                row.addProperty("scenario", home ? "reachable-home" : "no-home");
                row.add("wireRequest", JsonParser.parseString(client.requestJson(observation)));
                row.addProperty("status", "attempted");
                row.addProperty("at", Instant.now().toString());
                results.add(row); attempts++;
                report.addProperty("attempts", attempts);
                Files.writeString(output, gson.toJson(report), StandardOpenOption.TRUNCATE_EXISTING);
                long started = System.nanoTime();
                try {
                    JevAnswer answer = client.evaluate(observation).get();
                    row.addProperty("status", "success");
                    row.add("answer", gson.toJsonTree(answer));
                    row.addProperty("expectedCandidate", !home ? answer.action() == Action.FLEE
                            : Set.of(Action.FLEE, Action.GO_HOME).contains(answer.action()));
                    successes++; input += answer.inputTokens(); outputTokens += answer.outputTokens();
                } catch (ExecutionException failure) {
                    Throwable cause = failure.getCause();
                    row.addProperty("status", "failed");
                    row.addProperty("errorCategory", cause instanceof JevFailure known ? known.category() : "INTERNAL");
                }
                row.addProperty("elapsedMillis", TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
                report.addProperty("successes", successes);
                report.addProperty("knownInputTokens", input);
                report.addProperty("knownOutputTokens", outputTokens);
                report.addProperty("unknownUsageRequests", attempts - successes);
                Files.writeString(output, gson.toJson(report), StandardOpenOption.TRUNCATE_EXISTING);
            }
        }
        report.addProperty("complete", true);
        report.addProperty("finishedAt", Instant.now().toString());
        Files.writeString(output, gson.toJson(report), StandardOpenOption.TRUNCATE_EXISTING);
        System.out.println("Villager fixed probe: attempts=" + attempts + " successes=" + successes + " evidence=" + output);
    }

    private static void reserve(String runId, int count) throws Exception {
        Path ledger = Path.of(".local", "evidence", "v1-fixed-budget.json").toAbsolutePath();
        Files.createDirectories(ledger.getParent());
        boolean existed = Files.exists(ledger);
        try (FileChannel channel = FileChannel.open(ledger, StandardOpenOption.CREATE,
                StandardOpenOption.READ, StandardOpenOption.WRITE); var lock = channel.lock()) {
            if (channel.size() > 8192 || existed && channel.size() == 0)
                throw new IllegalStateException("Invalid V1 fixed budget ledger");
            ByteBuffer bytes = ByteBuffer.allocate((int) channel.size());
            while (bytes.hasRemaining() && channel.read(bytes) >= 0) { }
            JsonObject budget = bytes.position() == 0 ? new JsonObject() : JsonParser.parseString(
                    new String(bytes.array(), 0, bytes.position(), StandardCharsets.UTF_8)).getAsJsonObject();
            int used = budget.has("reserved") ? budget.get("reserved").getAsInt() : 0;
            if (used < 0 || used + count > 4) throw new IllegalStateException("V1 fixed budget exhausted");
            budget.addProperty("limit", 4); budget.addProperty("reserved", used + count);
            JsonArray runs = budget.has("runs") ? budget.getAsJsonArray("runs") : new JsonArray();
            JsonObject entry = new JsonObject(); entry.addProperty("runId", runId);
            entry.addProperty("count", count); entry.addProperty("at", Instant.now().toString());
            runs.add(entry); budget.add("runs", runs);
            byte[] encoded = new GsonBuilder().setPrettyPrinting().create().toJson(budget).getBytes(StandardCharsets.UTF_8);
            channel.truncate(0); channel.position(0);
            ByteBuffer data = ByteBuffer.wrap(encoded);
            while (data.hasRemaining()) channel.write(data);
            channel.force(true);
        }
    }
}
