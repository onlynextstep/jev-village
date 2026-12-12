package dev.zyzy.jev.village;

public record TreasuryPurchaseAnswer(Action action,String reason,String model,int promptTokens,int completionTokens) {
    public enum Action { BUY, DECLINE, WAIT }
}
