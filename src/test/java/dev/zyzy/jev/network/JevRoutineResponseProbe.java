package dev.zyzy.jev.network;

import com.google.gson.*;
import dev.zyzy.jev.ai.*;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

/** Explicit real transport diagnosis, with synthetic immutable facts and no game execution. */
public final class JevRoutineResponseProbe {
    public static void main(String[] args) throws Exception {
        if (args.length != 2 || !args[1].matches("[0-9a-f]{40}"))
            throw new IllegalArgumentException("Expected a new evidence path and frozen source SHA");
        String key = System.getenv("TYPESAFE_API_KEY");
        if (key == null || key.isBlank()) throw new IllegalStateException("TYPESAFE_API_KEY missing");
        Path output = Path.of(args[0]).toAbsolutePath(); Files.createDirectories(output.getParent());
        Gson gson = new GsonBuilder().serializeNulls().setPrettyPrinting().create();
        JsonObject report = new JsonObject();
        report.addProperty("source", args[1]); report.addProperty("run", UUID.randomUUID().toString());
        report.addProperty("scope", "synthetic-routine-real-transport-not-game-acceptance");
        report.addProperty("budget", 0); report.addProperty("scenarioCount", 2);
        report.addProperty("requestedModel", JevHttpClient.MODEL);
        report.addProperty("economicAcceptance", false); report.addProperty("complete", false);
        JsonArray results = new JsonArray(); report.add("results", results);
        Files.writeString(output, gson.toJson(report), StandardOpenOption.CREATE_NEW);
        int known = 0, attempted = 0; long input = 0, tokens = 0;
        try (var client = new JevHttpClient(key)) {
            for (Action action : new Action[]{Action.WORK, Action.GO_HOME}) {
                if (attempted > 0) Thread.sleep(1100);
                var observation = new VillagerRoutineObservation(UUID.randomUUID(), 40, 20, 20,
                        Action.IDLE, action, 24, Set.of(Action.IDLE, action));
                JsonObject row = new JsonObject(); results.add(row);
                row.addProperty("scenario", action.name()); row.addProperty("at", Instant.now().toString());
                row.add("wireRequest", JsonParser.parseString(client.requestJson(observation)));
                row.addProperty("status", "attempted"); attempted++;
                Files.writeString(output, gson.toJson(report), StandardOpenOption.TRUNCATE_EXISTING);
                long started = System.nanoTime(); boolean usageKnown = false;
                try {
                    JevAnswer answer = client.evaluate((VillagerSnapshot) observation).get();
                    row.addProperty("status", "success"); row.add("answer", gson.toJsonTree(answer));
                    usageKnown = true; input += answer.inputTokens(); tokens += answer.outputTokens();
                } catch (ExecutionException rejected) {
                    row.addProperty("status", "failed");
                    if (rejected.getCause() instanceof JevFailure failure) {
                        row.addProperty("category", failure.category()); row.addProperty("diagnostic", failure.diagnostic());
                        row.add("response", gson.toJsonTree(failure.responseInfo()));
                        row.add("probabilityTotal", gson.toJsonTree(failure.probabilityTotal()));
                        row.add("probabilityCount", gson.toJsonTree(failure.probabilityCount()));
                        usageKnown = failure.usageKnown();
                        if (usageKnown) {
                            row.addProperty("inputTokens", failure.inputTokens()); row.addProperty("outputTokens", failure.outputTokens());
                            input += failure.inputTokens(); tokens += failure.outputTokens();
                        }
                    } else row.addProperty("category", "INTERNAL");
                }
                if (usageKnown) known++;
                row.addProperty("usageKnown", usageKnown);
                row.addProperty("elapsedMillis", TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
                report.addProperty("attempts", attempted); report.addProperty("usageKnown", known);
                report.addProperty("usageUnknown", attempted - known);
                report.addProperty("inputTokens", input); report.addProperty("outputTokens", tokens);
                Files.writeString(output, gson.toJson(report), StandardOpenOption.TRUNCATE_EXISTING);
            }
        }
        report.addProperty("complete", true); report.addProperty("finishedAt", Instant.now().toString());
        Files.writeString(output, gson.toJson(report), StandardOpenOption.TRUNCATE_EXISTING);
        System.out.println("Real routine diagnosis completed: attempts=" + attempted + " usageKnown=" + known);
    }
}
