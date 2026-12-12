package dev.zyzy.jev.village;

import com.google.gson.JsonObject;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Opt-in, single-request contract check; never runs during ordinary build/test. */
public final class ChiefLiveProbe {
    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Pass one new evidence path");
        String key = System.getenv("DEEPSEEK_API_KEY");
        if (key == null || key.isBlank()) throw new IllegalStateException("DeepSeek key unavailable");
        Path output = Path.of(args[0]).toAbsolutePath();
        Files.createDirectories(output.getParent());
        Files.createFile(output); // reserve the attempt before sending; never overwrite an earlier receipt
        ChiefSnapshot snapshot = new ChiefSnapshot(0, List.of(
                new ChiefSnapshot.Worker("w0", "farmer", 8, 1f),
                new ChiefSnapshot.Worker("w1", "librarian", 12, 0.8f)));
        ChiefAnswer answer = new DeepSeekChiefClient(key).decide(snapshot).get(15, TimeUnit.SECONDS);
        JsonObject receipt = new JsonObject();
        receipt.addProperty("at", Instant.now().toString());
        receipt.addProperty("schema", "village-chief-work-v1");
        receipt.addProperty("model", answer.model());
        receipt.addProperty("action", answer.action().name());
        receipt.addProperty("workerIndex", answer.workerIndex());
        receipt.addProperty("reason", answer.reason());
        receipt.addProperty("promptTokens", answer.promptTokens());
        receipt.addProperty("completionTokens", answer.completionTokens());
        Files.writeString(output, receipt.toString(), StandardCharsets.UTF_8);
        if (answer.action() != ChiefAnswer.Action.WORK || answer.workerIndex() >= 2
                || answer.reason().isBlank())
            throw new IllegalStateException("Real model did not select an offered WORK worker");
        System.out.println("DeepSeek chief contract accepted; model=" + answer.model()
                + " inputTokens=" + answer.promptTokens() + " outputTokens=" + answer.completionTokens());
    }
}
