package dev.zyzy.jev.network;

import java.util.Objects;

/** Two genuine Choice answers from one request. Usage belongs to the request, never their sum. */
public record JevAmountDecision(JevChoiceAnswer approval, JevChoiceAnswer quantity) {
    public JevAmountDecision {
        Objects.requireNonNull(approval); Objects.requireNonNull(quantity);
        if (!approval.model().equals(quantity.model()) || approval.inputTokens() != quantity.inputTokens()
                || approval.outputTokens() != quantity.outputTokens())
            throw new IllegalArgumentException("amount-decision-request-mismatch");
    }
    public String model() { return approval.model(); }
    public long inputTokens() { return approval.inputTokens(); }
    public long outputTokens() { return approval.outputTokens(); }
}
