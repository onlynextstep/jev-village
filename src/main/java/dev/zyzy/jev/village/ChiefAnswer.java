package dev.zyzy.jev.village;

public record ChiefAnswer(Action action, int workerIndex, String reason, String model, int promptTokens,
                          int completionTokens) {
    public enum Action { WAIT, WORK, STORE, FARM, BUILD, TRADE, SURVEY, BAKE }

    public ChiefAnswer {
        if (action == null || workerIndex < -1 || reason == null || reason.isBlank()
                || reason.codePointCount(0, reason.length()) > 120
                || reason.codePoints().anyMatch(c -> Character.isISOControl(c)
                    || Character.getType(c) == Character.LINE_SEPARATOR
                    || Character.getType(c) == Character.PARAGRAPH_SEPARATOR)
                || model == null || !model.matches("[a-zA-Z0-9._-]{1,64}")
                || promptTokens < 0 || completionTokens < 0
                || action == Action.WAIT && workerIndex != -1
                || action != Action.WAIT && workerIndex < 0)
            throw new IllegalArgumentException("invalid chief answer");
    }
}
