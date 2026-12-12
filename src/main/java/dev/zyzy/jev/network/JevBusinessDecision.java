package dev.zyzy.jev.network;

import java.util.Map;
import java.util.Objects;

/** One action with independent speculative quantities from one HTTP response and one usage. */
public record JevBusinessDecision(JevChoiceAnswer action, Map<String,JevChoiceAnswer> quantities) {
    public JevBusinessDecision {
        Objects.requireNonNull(action); quantities=Map.copyOf(quantities);
        for(var quantity:quantities.values())
            if(!action.model().equals(quantity.model())||action.inputTokens()!=quantity.inputTokens()
                    ||action.outputTokens()!=quantity.outputTokens())
                throw new IllegalArgumentException("business-decision-request-mismatch");
    }
    public String model(){return action.model();}
    public long inputTokens(){return action.inputTokens();}
    public long outputTokens(){return action.outputTokens();}
}
