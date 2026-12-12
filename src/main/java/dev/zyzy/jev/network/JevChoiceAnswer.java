package dev.zyzy.jev.network;

import java.util.Map;

/** A validated answer to the caller's string-keyed choice, independent of mob Action enums. */
public record JevChoiceAnswer(String choice, double confidence, Map<String, Double> probabilities,
                              String model, long inputTokens, long outputTokens) {
    public JevChoiceAnswer { probabilities = Map.copyOf(probabilities); }
}
