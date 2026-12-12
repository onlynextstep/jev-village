package dev.zyzy.jev.ai;

import java.util.concurrent.CompletableFuture;

public interface DecisionProvider {
    CompletableFuture<Decision> decide(Observation observation);
}
