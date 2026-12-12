package dev.zyzy.jev.network;

import dev.zyzy.jev.ai.Action;
import java.util.Map;

public record JevAnswer(Action action, double confidence, Map<Action, Double> probabilities,
                        String model, long inputTokens, long outputTokens, JevChoiceAnswer storeAmount) {
    public JevAnswer(Action action,double confidence,Map<Action,Double> probabilities,String model,long inputTokens,long outputTokens) {
        this(action,confidence,probabilities,model,inputTokens,outputTokens,null);
    }
    public JevAnswer {
        probabilities = Map.copyOf(probabilities);
        if(storeAmount!=null&&(!model.equals(storeAmount.model())||inputTokens!=storeAmount.inputTokens()||outputTokens!=storeAmount.outputTokens()))
            throw new IllegalArgumentException("store-amount-request-mismatch");
    }
}
