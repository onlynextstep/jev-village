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

/** Explicit B1 fixed contract experiment; ordinary build/test never invokes this main class. */
public final class VillagerRoutineLiveProbe {
    private static final int LIMIT = 2;

    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Expected one new evidence path");
        String key = System.getenv("TYPESAFE_API_KEY");
        if (key == null || key.isBlank()) throw new IllegalStateException("TYPESAFE_API_KEY missing");
        Path output = Path.of(args[0]).toAbsolutePath();
        Files.createDirectories(output.getParent());
        String runId = "b1-fixed-" + UUID.randomUUID();
        Gson gson = new GsonBuilder().serializeNulls().setPrettyPrinting().create();
        JsonObject report = new JsonObject();
        report.addProperty("runId", runId);
        report.addProperty("requestLimit", LIMIT);
        report.addProperty("questionVersion", JevHttpClient.VILLAGER_ROUTINE_QUESTION_VERSION);
        report.addProperty("requestedModel", JevHttpClient.MODEL);
        report.addProperty("complete", false);
        JsonArray results = new JsonArray(); report.add("results", results);
        Files.writeString(output, gson.toJson(report), StandardOpenOption.CREATE_NEW);
        reserve(runId);
        int attempts = 0, successes = 0;
        long input = 0, outputTokens = 0;
        try (JevHttpClient client = new JevHttpClient(key)) {
            for (Action action : new Action[]{Action.WORK, Action.GO_HOME}) {
                if (attempts > 0) Thread.sleep(1100);
                VillagerRoutineObservation observation = new VillagerRoutineObservation(UUID.randomUUID(),
                        40, 20, 20, Action.IDLE, action, 24, Set.of(Action.IDLE, action));
                JsonObject row = new JsonObject();
                row.addProperty("scenario", action.name());
                row.add("wireRequest", JsonParser.parseString(client.requestJson(observation)));
                row.addProperty("status", "attempted");
                row.addProperty("at", Instant.now().toString());
                results.add(row); attempts++;
                report.addProperty("attempts", attempts);
                Files.writeString(output, gson.toJson(report), StandardOpenOption.TRUNCATE_EXISTING);
                long started = System.nanoTime();
                try {
                    JevAnswer answer = client.evaluate((VillagerSnapshot) observation).get();
                    row.addProperty("status", "success");
                    row.add("answer", gson.toJsonTree(answer));
                    row.addProperty("scheduledActionChosen", answer.action() == action);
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
        System.out.println("Villager routine fixed probe: attempts=" + attempts + " successes=" + successes
                + " evidence=" + output);
    }

    private static void reserve(String runId) throws Exception {
        Path ledger = Path.of(".local", "evidence", "b1-fixed-budget.json").toAbsolutePath();
        Files.createDirectories(ledger.getParent());
        boolean existed = Files.exists(ledger);
        try (FileChannel channel = FileChannel.open(ledger, StandardOpenOption.CREATE,
                StandardOpenOption.READ, StandardOpenOption.WRITE); var lock = channel.lock()) {
            if (channel.size() > 8192 || existed && channel.size() == 0)
                throw new IllegalStateException("Invalid B1 fixed budget ledger");
            ByteBuffer bytes = ByteBuffer.allocate((int) channel.size());
            while (bytes.hasRemaining() && channel.read(bytes) >= 0) { }
            JsonObject budget = bytes.position() == 0 ? new JsonObject() : JsonParser.parseString(
                    new String(bytes.array(), 0, bytes.position(), StandardCharsets.UTF_8)).getAsJsonObject();
            int used = budget.has("reserved") ? budget.get("reserved").getAsInt() : 0;
            if (used < 0 || used + LIMIT > LIMIT) throw new IllegalStateException("B1 fixed budget exhausted");
            budget.addProperty("limit", LIMIT); budget.addProperty("reserved", used + LIMIT);
            JsonArray runs = budget.has("runs") ? budget.getAsJsonArray("runs") : new JsonArray();
            JsonObject entry = new JsonObject(); entry.addProperty("runId", runId);
            entry.addProperty("count", LIMIT); entry.addProperty("at", Instant.now().toString());
            runs.add(entry); budget.add("runs", runs);
            byte[] encoded = new GsonBuilder().setPrettyPrinting().create().toJson(budget).getBytes(StandardCharsets.UTF_8);
            channel.truncate(0); channel.position(0);
            ByteBuffer data = ByteBuffer.wrap(encoded);
            while (data.hasRemaining()) channel.write(data);
            channel.force(true);
        }
    }
}
