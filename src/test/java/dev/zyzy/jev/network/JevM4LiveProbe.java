package dev.zyzy.jev.network;

import com.google.gson.*;
import dev.zyzy.jev.ai.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

/** Explicit M4 integration entry point, only after Java game acceptance. Never run by JUnit/build. */
public final class JevM4LiveProbe {
    private record Scenario(String name, float health, boolean target, double distance,
                            boolean visible, Action current, boolean recentlyAttacked, Set<Action> reasonable, String rationale) {}

    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Expected one new evidence file path");
        Path output = Path.of(args[0]).toAbsolutePath();
        String key = System.getenv("TYPESAFE_API_KEY");
        if (key == null || key.isBlank()) throw new IllegalStateException("TYPESAFE_API_KEY is not configured");
        List<Scenario> scenarios = List.of(
                new Scenario("healthy-no-hit", 24, true, 5, true, Action.ATTACK, false,
                        Set.of(Action.ATTACK), "Healthy, visible near target, no recent attack: engage."),
                new Scenario("healthy-recent-hit", 24, true, 5, true, Action.ATTACK, true,
                        Set.of(Action.RETREAT), "Same full health and target, but self attack signal active: short retreat."),
                new Scenario("hit-expired-recovered", 24, true, 5, true, Action.RETREAT, false,
                        Set.of(Action.ATTACK), "Recent-hit TTL expired and health high: resume combat instead of lingering in retreat."),
                new Scenario("low-health-no-hit", 6, true, 5, true, Action.ATTACK, false,
                        Set.of(Action.RETREAT), "Low-health protection remains active without a recent-hit signal.")
        );
        JsonObject report = new JsonObject();
        report.addProperty("runId", "m4-fixed-" + Instant.now().toString().replace(':', '-') + "-" + UUID.randomUUID());
        report.addProperty("startedAt", Instant.now().toString());
        report.addProperty("questionVersion", JevHttpClient.QUESTION_VERSION);
        report.addProperty("requestedModel", JevHttpClient.MODEL);
        report.addProperty("requestLimit", 4);
        report.addProperty("fixedExperimentLimit", 8);
        report.addProperty("plannedRequests", scenarios.size());
        report.addProperty("deadlineMillis", 2000);
        report.addProperty("retries", 0);
        report.addProperty("complete", false);
        JsonArray records = new JsonArray(); report.add("results", records);
        Gson gson = new GsonBuilder().serializeNulls().setPrettyPrinting().create();
        if (output.getParent() != null) Files.createDirectories(output.getParent());
        // Reserve before making any billable request. Existing evidence is never overwritten.
        Files.writeString(output, gson.toJson(report), StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
        // Shared M4 ledger counts reserved calls conservatively, including interrupted runs.
        // It must not be deleted/reset to obtain extra calls. Different output paths share this budget.
        int reservedTotal = reserveBudget(report.get("runId").getAsString(), scenarios.size());
        report.addProperty("fixedBudgetReservedBefore", reservedTotal - scenarios.size());
        report.addProperty("fixedBudgetReservedAfter", reservedTotal);
        Files.writeString(output, gson.toJson(report), StandardCharsets.UTF_8, StandardOpenOption.TRUNCATE_EXISTING);
        long inputTokens = 0, outputTokens = 0;
        int requests = 0, successes = 0;
        try (JevHttpClient client = new JevHttpClient(key)) {
            for (Scenario scenario : scenarios) {
                // Delay after the preceding response, so starts are always more than one second apart.
                if (requests > 0) Thread.sleep(1100);
                if (requests >= 4) throw new IllegalStateException("Fixed-sample request budget exceeded");
                Observation observation = new Observation(UUID.randomUUID(), 0, scenario.health(), 24,
                        scenario.target() ? UUID.randomUUID() : null, scenario.distance(), scenario.visible(), scenario.current(),
                        Action.basicActions(), 0, scenario.recentlyAttacked());
                JsonObject record = new JsonObject(); record.addProperty("scenario", scenario.name());
                record.add("wireRequest", JsonParser.parseString(client.requestJson(observation)));
                record.addProperty("rationale", scenario.rationale());
                record.add("reasonableActions", gson.toJsonTree(scenario.reasonable()));
                record.addProperty("startedAt", Instant.now().toString());
                records.add(record);
                requests++;
                report.addProperty("requestCount", requests);
                // Persist an attempted request before sending. Interruption cannot silently lose its budget accounting.
                record.addProperty("status", "attempted");
                Files.writeString(output, gson.toJson(report), StandardCharsets.UTF_8, StandardOpenOption.TRUNCATE_EXISTING);
                long started = System.nanoTime();
                boolean halt = false;
                try {
                    JevAnswer answer = client.evaluate(observation).get();
                    record.addProperty("schemaValid", true);
                    record.addProperty("actualModel", answer.model());
                    record.add("answer", gson.toJsonTree(answer));
                    record.addProperty("reasonable", scenario.reasonable().contains(answer.action()));
                    record.addProperty("meetsConfidenceThreshold", answer.confidence() >= 0.5);
                    record.addProperty("status", "success");
                    inputTokens += answer.inputTokens(); outputTokens += answer.outputTokens(); successes++;
                } catch (ExecutionException | CancellationException error) {
                    Throwable cause = error instanceof ExecutionException ? error.getCause() : error;
                    record.addProperty("schemaValid", false);
                    record.addProperty("status", "failed");
                    record.addProperty("errorCategory", cause instanceof JevFailure failure ? failure.category() : "INTERNAL");
                    halt = cause instanceof JevFailure failure && Set.of("AUTH", "CONFIG").contains(failure.category());
                    if (halt) report.addProperty("haltReason", "Remote disabled after authentication/configuration failure");
                    record.add("actualModel", JsonNull.INSTANCE);
                    record.add("usage", JsonNull.INSTANCE);
                }
                record.addProperty("elapsedMillis", TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
                report.addProperty("successCount", successes);
                report.addProperty("failureCount", requests - successes);
                report.addProperty("knownInputTokens", inputTokens); report.addProperty("knownOutputTokens", outputTokens);
                report.addProperty("unknownUsageRequests", requests - successes);
                Files.writeString(output, gson.toJson(report), StandardCharsets.UTF_8, StandardOpenOption.TRUNCATE_EXISTING);
                if (halt) break;
            }
        }
        report.addProperty("complete", true); report.addProperty("finishedAt", Instant.now().toString());
        report.addProperty("allScenariosAttempted", requests == scenarios.size());
        report.addProperty("unattemptedScenarios", scenarios.size() - requests);
        Files.writeString(output, gson.toJson(report), StandardCharsets.UTF_8, StandardOpenOption.TRUNCATE_EXISTING);
        System.out.println("Jev fixed probe completed: requests=" + requests + ", successes=" + successes + ", evidence=" + output);
    }

    private static int reserveBudget(String runId, int count) throws Exception {
        Path ledger = Path.of(".local", "evidence", "m4-fixed-budget.json").toAbsolutePath();
        Files.createDirectories(ledger.getParent());
        boolean existed = Files.exists(ledger);
        try (var channel = java.nio.channels.FileChannel.open(ledger, StandardOpenOption.CREATE,
                StandardOpenOption.READ, StandardOpenOption.WRITE);
             var lock = channel.lock()) {
            if (channel.size() > 8192) throw new IllegalStateException("Invalid M4 fixed-budget ledger");
            if (existed && channel.size() == 0) throw new IllegalStateException("Empty existing M4 ledger requires budget audit, not reset");
            var buffer = java.nio.ByteBuffer.allocate((int) channel.size());
            while (buffer.hasRemaining() && channel.read(buffer) >= 0) { }
            JsonObject budget = buffer.position() == 0 ? new JsonObject() : JsonParser.parseString(
                    new String(buffer.array(), 0, buffer.position(), StandardCharsets.UTF_8)).getAsJsonObject();
            int used = budget.has("reserved") ? budget.get("reserved").getAsBigDecimal().intValueExact() : 0;
            if (used < 0 || used + count > 8) throw new IllegalStateException("M4 fixed experiment budget8 exhausted; do not reset ledger");
            budget.addProperty("limit", 8); budget.addProperty("reserved", used + count);
            JsonArray reservations = budget.has("runs") ? budget.getAsJsonArray("runs") : new JsonArray();
            JsonObject reservation = new JsonObject(); reservation.addProperty("runId", runId);
            reservation.addProperty("reserved", count); reservation.addProperty("at", Instant.now().toString());
            reservations.add(reservation); budget.add("runs", reservations);
            byte[] bytes = new GsonBuilder().setPrettyPrinting().create().toJson(budget).getBytes(StandardCharsets.UTF_8);
            channel.position(0); channel.truncate(0);
            var data = java.nio.ByteBuffer.wrap(bytes); while (data.hasRemaining()) channel.write(data);
            channel.force(true);
            return used + count;
        }
    }
}
