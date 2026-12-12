package dev.zyzy.jev.debug;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Pure server-snapshot presentation, testable without a Minecraft client. */
public final class HudSnapshotFormatter {
    // Upper-case action keys are inside probabilities, never top-level fields.
    private static final Pattern FIELD = Pattern.compile("(?:^| )([a-z][A-Za-z0-9]*)=");
    private HudSnapshotFormatter() {}

    public static List<String> format(String snapshot) {
        if (snapshot.isEmpty()) return List.of();
        int newline = snapshot.indexOf('\n');
        String name = newline < 0 ? "Pillager" : snapshot.substring(0, newline).replaceFirst("^name=", "");
        String debug = newline < 0 ? snapshot : snapshot.substring(newline + 1);
        var matcher = FIELD.matcher(debug);
        Map<String, String> fields = new LinkedHashMap<>();
        String key = null;
        int start = 0;
        while (matcher.find()) {
            if (key != null) fields.put(key, debug.substring(start, matcher.start()).trim());
            key = matcher.group(1);
            start = matcher.end();
        }
        if (key != null) fields.put(key, debug.substring(start).trim());
        String provider = value(fields, "provider");
        String confidence = value(fields, "confidence");
        boolean modelDecision = provider.equals("jev") || provider.equals("jev-test");
        List<String> result = new ArrayList<>();
        result.add("Jev HUD | " + name);
        result.add("Entity: " + value(fields, "uuid"));
        result.add("Action: " + value(fields, "action") + " | " + provider + " | confidence=" + confidence
                + (modelDecision ? "" : " (rule, not probability)"));
        result.add("Last model: " + value(fields, "model") + " | raw confidence=" + value(fields, "modelConfidence"));
        String probabilities = value(fields, "probabilities").replace("{", "").replace("}", "");
        String[] entries = probabilities.split(",\\s*");
        for (int i = 0; i < entries.length; i++) entries[i] = compactProbability(entries[i]);
        int halfway = (entries.length + 1) / 2;
        result.add("Last model P: " + String.join("  ", java.util.Arrays.copyOfRange(entries, 0, halfway)));
        result.add("              " + String.join("  ", java.util.Arrays.copyOfRange(entries, halfway, entries.length)));
        result.add("Latency: " + value(fields, "latencyMs") + " ms | error=" + value(fields, "error"));
        String target = value(fields, "target");
        result.add("Recent hit: " + value(fields, "recentlyAttacked") + " age=" + value(fields, "recentAttackAge")
                + " | Target: " + (target.equals("null") ? "none" : target));
        result.add("Nav: " + value(fields, "navigation") + " | destination=" + value(fields, "destination"));
        result.add("Jev applied/executed: " + value(fields, "jevApplied") + "/" + value(fields, "jevExecuted")
                + " | goals=" + value(fields, "runningGoals"));
        if (fields.containsKey("memoryWary"))
            result.add("Memory: wary=" + value(fields, "memoryWary") + " | " + value(fields, "personality")
                    + " danger=" + shortNumber(value(fields, "memoryDanger"))
                    + " tolerance=" + shortNumber(value(fields, "memoryTolerance")));
        return List.copyOf(result);
    }

    private static String shortNumber(String value) {
        try { return String.format(java.util.Locale.ROOT, "%.2f", Double.parseDouble(value)); }
        catch (NumberFormatException ignored) { return value; }
    }

    private static String value(Map<String, String> fields, String name) {
        return fields.getOrDefault(name, "none");
    }

    private static String compactProbability(String entry) {
        int separator = entry.indexOf('=');
        if (separator < 0) return entry;
        String action = entry.substring(0, separator).trim();
        String label = switch (action) {
            case "FLANK_LEFT" -> "FL";
            case "FLANK_RIGHT" -> "FR";
            case "REGROUP" -> "GROUP";
            default -> action;
        };
        try {
            double probability = Double.parseDouble(entry.substring(separator + 1));
            return label + "=" + String.format(java.util.Locale.ROOT, "%.3f", probability);
        } catch (NumberFormatException ignored) {
            return entry;
        }
    }
}
