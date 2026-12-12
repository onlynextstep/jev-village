package dev.zyzy.jev.network;

/** Deliberately contains neither transport causes nor response bodies/credentials. */
public final class JevFailure extends RuntimeException {
    private final String category;
    private final long retryAfterMillis;
    private final boolean retryable;
    private final String diagnostic;
    private final Long inputTokens, outputTokens;
    private final Double probabilityTotal;
    private final Integer probabilityCount;
    private final ResponseInfo responseInfo;
    public JevFailure(String category, long retryAfterMillis, boolean retryable) {
        this(category, retryAfterMillis, retryable, "none", null, null, null, null);
    }
    JevFailure(String category, long retryAfterMillis, boolean retryable, String diagnostic,
               Long inputTokens, Long outputTokens, Double probabilityTotal, Integer probabilityCount) {
        this(category, retryAfterMillis, retryable, diagnostic, inputTokens, outputTokens,
                probabilityTotal, probabilityCount, null);
    }
    private JevFailure(String category, long retryAfterMillis, boolean retryable, String diagnostic,
                       Long inputTokens, Long outputTokens, Double probabilityTotal, Integer probabilityCount,
                       ResponseInfo responseInfo) {
        super("Jev request failed: " + category);
        this.category = category;
        this.retryAfterMillis = Math.max(0, retryAfterMillis);
        this.retryable = retryable;
        this.diagnostic = java.util.Set.of("none", "invalid-json", "response-shape", "model-mismatch",
                "choice-type", "unoffered-choice", "confidence", "probability-keys", "probability-value",
                "probability-total", "usage", "http-status", "response-parse",
                "villager-danger-missing").contains(diagnostic) ? diagnostic : "none";
        boolean known = inputTokens != null && outputTokens != null && inputTokens >= 0 && outputTokens >= 0;
        this.inputTokens = known ? inputTokens : null;
        this.outputTokens = known ? outputTokens : null;
        this.probabilityTotal = probabilityTotal != null && Double.isFinite(probabilityTotal)
                && probabilityTotal >= 0 && probabilityTotal <= 255 ? probabilityTotal : null;
        this.probabilityCount = probabilityCount != null && probabilityCount >= 0 && probabilityCount <= 255
                ? probabilityCount : null;
        this.responseInfo = responseInfo;
    }
    public String category() { return category; }
    public long retryAfterMillis() { return retryAfterMillis; }
    public boolean retryable() { return retryable; }
    public String diagnostic() { return diagnostic; }
    public boolean usageKnown() { return inputTokens != null && outputTokens != null; }
    public long inputTokens() { return inputTokens == null ? 0 : inputTokens; }
    public long outputTokens() { return outputTokens == null ? 0 : outputTokens; }
    public Double probabilityTotal() { return probabilityTotal; }
    public Integer probabilityCount() { return probabilityCount; }
    public ResponseInfo responseInfo() { return responseInfo; }
    JevFailure withUsage(long input, long output) {
        return new JevFailure(category, retryAfterMillis, retryable, diagnostic, input, output,
                probabilityTotal, probabilityCount, responseInfo);
    }
    JevFailure withResponse(ResponseInfo response) {
        return new JevFailure(category, retryAfterMillis, retryable, diagnostic, inputTokens, outputTokens,
                probabilityTotal, probabilityCount, response == null ? responseInfo : response);
    }

    /** Failure stays a failure; trusted provider usage still belongs to this request. */
    public JevScheduler.Outcome outcome() {
        var failure = switch (category) {
            case "AUTH" -> JevScheduler.Failure.AUTHENTICATION;
            case "CONFIG" -> JevScheduler.Failure.CONFIGURATION;
            case "RATE_LIMIT" -> JevScheduler.Failure.RATE_LIMIT;
            case "OVERLOADED" -> JevScheduler.Failure.OVERLOADED;
            case "SERVER" -> JevScheduler.Failure.SERVER;
            case "TIMEOUT" -> JevScheduler.Failure.TIMEOUT;
            case "NETWORK" -> JevScheduler.Failure.NETWORK;
            case "CANCELLED" -> JevScheduler.Failure.CANCELLED;
            default -> JevScheduler.Failure.INVALID_RESPONSE;
        };
        return new JevScheduler.Outcome(failure,
                java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(retryAfterMillis), inputTokens(), outputTokens());
    }

    /** Only enum values survive an arbitrary remote Content-Type header. */
    public enum MediaType {
        JSON, HTML, TEXT, OTHER, MISSING;
        static MediaType from(String header) {
            if (header == null || header.isBlank()) return MISSING;
            if (header.length() > 256) return OTHER;
            return switch (header.split(";", 2)[0].strip().toLowerCase(java.util.Locale.ROOT)) {
                case "application/json" -> JSON;
                case "text/html" -> HTML;
                case "text/plain" -> TEXT;
                default -> OTHER;
            };
        }
    }
    public record ResponseInfo(int status, MediaType mediaType, Integer receivedBytes) {
        public ResponseInfo {
            if (status < 100 || status > 599 || mediaType == null
                    || receivedBytes != null && (receivedBytes < 0 || receivedBytes > 65536))
                throw new IllegalArgumentException("Invalid response summary");
        }
        ResponseInfo withBytes(int bytes) { return new ResponseInfo(status, mediaType, bytes); }
    }
}
