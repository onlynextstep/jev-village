package dev.zyzy.jev.village;

/** A nomination, never the nominee's consent or an appointment. */
public record SuccessionAnswer(int candidate,String reason,String model,int promptTokens,int completionTokens) {
    public SuccessionAnswer {if(candidate< -1||candidate>127||reason==null||reason.isBlank()||reason.length()>120||model==null||model.isBlank()||model.length()>128||promptTokens<0||completionTokens<0)throw new IllegalArgumentException("succession-answer-invalid");}
    public boolean waiting(){return candidate<0;}
}
