package dev.zyzy.jev.network;

import com.google.gson.*;
import dev.zyzy.jev.ai.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

/** Explicit manual integration entry point; never discovered by JUnit or normal build. */
public final class JevLiveProbe {
    private record Scenario(String name, float health, boolean target, double distance,
                            boolean visible, Action current, Set<Action> reasonable, String rationale) {}

    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Expected one new evidence file path");
        Path output = Path.of(args[0]).toAbsolutePath();
        String key = System.getenv("TYPESAFE_API_KEY");
        if (key == null || key.isBlank()) throw new IllegalStateException("TYPESAFE_API_KEY is not configured");
        List<Scenario> scenarios = List.of(
                new Scenario("no-target", 24, false, Double.POSITIVE_INFINITY, false, Action.IDLE,
                        Set.of(Action.IDLE), "No living target: IDLE is the safe expected decision."),
                new Scenario("far-healthy", 24, true, 20, true, Action.CHASE,
                        Set.of(Action.CHASE), "Healthy distant target: approach using vanilla combat."),
                new Scenario("near-visible-healthy", 24, true, 5, true, Action.ATTACK,
                        Set.of(Action.ATTACK), "Healthy visible target within eight blocks: engage."),
                new Scenario("occluded-healthy", 24, true, 10, false, Action.CHASE,
                        Set.of(Action.CHASE, Action.IDLE), "Occluded target may be approached or held; no single mandatory decision is assumed."),
                new Scenario("low-health", 6, true, 5, true, Action.ATTACK,
                        Set.of(Action.RETREAT), "Health is 25 percent: retreat without firing."),
                new Scenario("retreat-recovered", 12, true, 5, true, Action.RETREAT,
                        Set.of(Action.ATTACK), "Health recovered to 50 percent and target is near/visible: rule baseline resumes combat.")
        );
        if (scenarios.size() > 20) throw new IllegalStateException("Fixed-sample request budget exceeded");
        JsonObject report = new JsonObject();
        report.addProperty("runId", "m2-fixed-" + Instant.now().toString().replace(':', '-') + "-" + UUID.randomUUID());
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
                        scenario.target() ? UUID.randomUUID() : null, scenario.distance(), scenario.visible(), scenario.current());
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
}
