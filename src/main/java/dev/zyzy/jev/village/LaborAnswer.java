package dev.zyzy.jev.village;

public record LaborAnswer(Action action, int workerIndex, int wage, int carrots, int price,
                          String reason, String model, int promptTokens, int completionTokens) {
    public static final int MAX_REASON_CODE_POINTS = 512;
    public enum Action { OFFER, OFFER_YIELD, SELL, GRANT, SURVEY, ACCEPT, DECLINE, WAIT, PUBLISH_JOB, KEEP, WITHDRAW, REPLACE }
    public LaborAnswer {
        if (action == null || reason == null || reason.isBlank() || reason.codePointCount(0, reason.length()) > MAX_REASON_CODE_POINTS
                || reason.codePoints().anyMatch(c -> Character.isISOControl(c)
                    || Character.getType(c) == Character.LINE_SEPARATOR || Character.getType(c) == Character.PARAGRAPH_SEPARATOR)
                || model == null || !model.matches("[a-zA-Z0-9._-]{1,64}") || promptTokens < 0 || completionTokens < 0
                || (action == Action.WAIT || action == Action.ACCEPT || action == Action.DECLINE||action==Action.KEEP||action==Action.WITHDRAW)
                    && (workerIndex != -1 || wage != 0 || carrots != 0 || price != 0)
                || (action == Action.OFFER || action == Action.OFFER_YIELD) && (workerIndex < 0 || workerIndex > 7 || wage < 1 || carrots != 0 || price != 0)
                || (action==Action.PUBLISH_JOB||action==Action.REPLACE)&&(workerIndex<0||workerIndex>63||wage<1||wage>64||carrots!=0||price!=0)
                || action == Action.SELL && (workerIndex < 0 || workerIndex > 7 || wage != 0 || carrots < 1 || price < 1 || price > 128)
                || action == Action.SURVEY && (workerIndex<0||workerIndex>7||wage!=0||carrots!=0||price!=0)
                || action == Action.GRANT && (workerIndex<0||workerIndex>7||wage!=0||carrots<1||carrots>64||price!=0))
            throw new IllegalArgumentException("chief-labor-answer");
    }
}
