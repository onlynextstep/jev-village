package dev.zyzy.jev.network;

import com.google.gson.*;
import dev.zyzy.jev.ai.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

/** Explicit M3 integration entry point, only after Java game acceptance. Never run by JUnit/build. */
public final class JevM3LiveProbe {
    private record Scenario(String name, float health, boolean target, double distance,
                            boolean visible, Action current, Set<Action> allowed, int allies, Set<Action> reasonable, String rationale) {}

    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Expected one new evidence file path");
        Path output = Path.of(args[0]).toAbsolutePath();
        String key = System.getenv("TYPESAFE_API_KEY");
        if (key == null || key.isBlank()) throw new IllegalStateException("TYPESAFE_API_KEY is not configured");
        List<Scenario> scenarios = List.of(
                new Scenario("patrol-no-target", 24, false, Double.POSITIVE_INFINITY, false, Action.IDLE,
                        Set.of(Action.IDLE, Action.PATROL), 0, Set.of(Action.PATROL),
                        "No target or ally and one safe local patrol route: prefer patrol."),
                new Scenario("left-route-only", 24, true, 14, true, Action.CHASE,
                        withBasic(Action.FLANK_LEFT), 0, Set.of(Action.FLANK_LEFT),
                        "Only the left tactical route is available, while all four baseline actions remain offered. Measure whether Jev chooses the useful flank without artificially removing CHASE/ATTACK/RETREAT."),
                new Scenario("right-route-only", 24, true, 14, true, Action.CHASE,
                        withBasic(Action.FLANK_RIGHT), 0, Set.of(Action.FLANK_RIGHT),
                        "Only the right tactical route is available, while all four baseline actions remain offered. Measure whether Jev chooses the useful flank without narrowing away baseline alternatives."),
                new Scenario("both-flanks-open", 24, true, 14, true, Action.CHASE,
                        withBasic(Action.FLANK_LEFT, Action.FLANK_RIGHT), 0,
                        Set.of(Action.FLANK_LEFT, Action.FLANK_RIGHT),
                        "Both reachable flanks and all four baseline actions are offered. Measure tactical preference and confidence without forcing a side."),
                new Scenario("regroup-visible-ally", 24, false, Double.POSITIVE_INFINITY, false, Action.IDLE,
                        Set.of(Action.IDLE, Action.PATROL, Action.REGROUP), 1, Set.of(Action.REGROUP),
                        "No target and visible ally with regroup route offered: regroup."),
                new Scenario("no-tactical-route", 24, true, 14, false, Action.FLANK_LEFT,
                        Action.basicActions(), 0, Set.of(Action.CHASE, Action.IDLE),
                        "All new tactical routes are unavailable. As in the real controller, baseline actions remain available; approach the occluded target or hold, never invent a flank."),
                new Scenario("low-health-tactics", 6, true, 5, true, Action.FLANK_RIGHT,
                        withBasic(Action.FLANK_LEFT, Action.FLANK_RIGHT), 0,
                        Set.of(Action.RETREAT), "Low health must prioritize retreat over tactical flanking.")
        );
        if (scenarios.size() > 20) throw new IllegalStateException("Fixed-sample request budget exceeded");
        JsonObject report = new JsonObject();
        report.addProperty("runId", "m3-fixed-" + Instant.now().toString().replace(':', '-') + "-" + UUID.randomUUID());
        report.addProperty("startedAt", Instant.now().toString());
        report.addProperty("questionVersion", JevHttpClient.QUESTION_VERSION);
        report.addProperty("requestedModel", JevHttpClient.MODEL);
        report.addProperty("requestLimit", 20);
        report.addProperty("plannedRequests", scenarios.size());
        report.addProperty("deadlineMillis", 2000);
        report.addProperty("retries", 0);
        report.addProperty("complete", false);
        JsonArray records = new JsonArray(); report.add("results", records);
        Gson gson = new GsonBuilder().serializeNulls().setPrettyPrinting().create();
        if (output.getParent() != null) Files.createDirectories(output.getParent());
        // Reserve before making any billable request. Existing evidence is never overwritten.
        Files.writeString(output, gson.toJson(report), StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
        long inputTokens = 0, outputTokens = 0;
        int requests = 0, successes = 0;
        try (JevHttpClient client = new JevHttpClient(key)) {
            for (Scenario scenario : scenarios) {
                // Delay after the preceding response, so starts are always more than one second apart.
                if (requests > 0) Thread.sleep(1100);
                if (requests >= 20) throw new IllegalStateException("Fixed-sample request budget exceeded");
                Observation observation = new Observation(UUID.randomUUID(), 0, scenario.health(), 24,
                        scenario.target() ? UUID.randomUUID() : null, scenario.distance(), scenario.visible(), scenario.current(),
                        scenario.allowed(), scenario.allies());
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

    private static Set<Action> withBasic(Action... tactical) {
        EnumSet<Action> candidates = EnumSet.copyOf(Action.basicActions());
        Collections.addAll(candidates, tactical);
        return Set.copyOf(candidates);
    }
}
