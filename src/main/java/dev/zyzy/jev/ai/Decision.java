package dev.zyzy.jev.ai;

import java.util.Objects;

public record Decision(Action action, double confidence, String provider) {
    public Decision {
        Objects.requireNonNull(action);
        Objects.requireNonNull(provider);
        if (!Double.isFinite(confidence) || confidence < 0 || confidence > 1) {
            throw new IllegalArgumentException("confidence must be within [0, 1]");
        }
    }
}
