package dev.zyzy.jev.village;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** Async transport for one bounded chief decision; never touches Minecraft state. */
public final class DeepSeekChiefClient {
    public static final String MODEL = "deepseek-flash";
    private static final com.google.gson.Gson RESIDENT_JSON = new com.google.gson.GsonBuilder().serializeNulls().create();
    public enum FailureClass {
        NONE, DNS, CONNECT_TIMEOUT, REQUEST_TIMEOUT, REQUEST_DEADLINE, TLS,
        CONNECTION, NETWORK, CANCELLED, HTTP_AUTH, HTTP_CONFIG, HTTP_RATE_LIMIT,
        HTTP_SERVER, HTTP_OTHER, RESPONSE_OVERSIZED, PROTOCOL_ENVELOPE,
        PROTOCOL_FINISH, PROTOCOL_JSON, PROTOCOL_ACTION, PROTOCOL_WORKER,
        PROTOCOL_USAGE, PROTOCOL_ANSWER, PROTOCOL_REASON, PROTOCOL_MODEL, UNKNOWN
    }

    /** Fixed diagnostics only; never retains remote bodies or exception messages. */
    public static final class Failure extends IllegalArgumentException {
        private final FailureClass category;
        private final String code;
        private final long usageInput,usageOutput;
        private Failure(FailureClass category,String code){this(category,code,-1,-1);}
        private Failure(FailureClass category, String code,long input,long output) {
            super(code);
            this.category = category;
            this.code = code;this.usageInput=input;this.usageOutput=output;
        }
    }

    public record FailureUsage(long input,long output) { }
    public static FailureUsage failureUsage(Throwable error){
        for(int depth=0;error!=null&&depth<8;depth++,error=error.getCause())if(error instanceof Failure f&&f.usageInput>=0&&f.usageOutput>=0)return new FailureUsage(f.usageInput,f.usageOutput);
        return null;
    }

    static Failure httpFailure(int status) {
        if (status < 100 || status > 599) return new Failure(FailureClass.HTTP_OTHER, "chief-http-other");
        FailureClass category = status == 401 || status == 403 ? FailureClass.HTTP_AUTH
                : status == 400 || status == 404 || status == 422 ? FailureClass.HTTP_CONFIG
                : status == 429 ? FailureClass.HTTP_RATE_LIMIT
                : status >= 500 ? FailureClass.HTTP_SERVER : FailureClass.HTTP_OTHER;
        return new Failure(category, "chief-http-" + status);
    }

    public static FailureClass failureClass(Throwable error) {
        if (error == null) return FailureClass.NONE;
        FailureClass fallback = FailureClass.UNKNOWN;
        // JDK HttpClient commonly nests DNS beneath ConnectException. Bound the
        // traversal and inspect types only; message text is never trusted.
        var seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Throwable, Boolean>());
        for (Throwable cause = error; cause != null && seen.size() < 16 && seen.add(cause); cause = cause.getCause()) {
            if (cause instanceof Failure failure) return failure.category;
            if (cause instanceof java.net.UnknownHostException || cause instanceof java.nio.channels.UnresolvedAddressException) return FailureClass.DNS;
            if (cause instanceof java.net.http.HttpConnectTimeoutException) return FailureClass.CONNECT_TIMEOUT;
            if (cause instanceof java.net.http.HttpTimeoutException) return FailureClass.REQUEST_TIMEOUT;
            if (cause instanceof java.util.concurrent.TimeoutException) return FailureClass.REQUEST_DEADLINE;
            if (cause instanceof javax.net.ssl.SSLException) return FailureClass.TLS;
            if (cause instanceof java.util.concurrent.CancellationException) return FailureClass.CANCELLED;
            if (cause instanceof java.net.ConnectException) fallback = FailureClass.CONNECTION;
            else if (cause instanceof java.io.IOException && fallback == FailureClass.UNKNOWN) fallback = FailureClass.NETWORK;
        }
        return fallback;
    }

    public static String failureCode(Throwable error) {
        if (error == null) return "none";
        var seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Throwable, Boolean>());
        for (Throwable cause = error; cause != null && seen.size() < 16 && seen.add(cause); cause = cause.getCause())
            if (cause instanceof Failure failure) return failure.code;
        return "chief-" + failureClass(error).name().toLowerCase(java.util.Locale.ROOT).replace('_', '-');
    }
    private final URI endpoint;
    private final String key;
    private final HttpClient http;

    public DeepSeekChiefClient(String key) {
        this(URI.create("https://api.deepseek.com/chat/completions"), key);
    }

    public DeepSeekChiefClient(URI endpoint, String key) {
        if (key == null || key.isBlank() || endpoint == null || !("https".equals(endpoint.getScheme())
                || "http".equals(endpoint.getScheme()) && "127.0.0.1".equals(endpoint.getHost())))
            throw new IllegalArgumentException("Invalid DeepSeek configuration");
        this.endpoint = endpoint;
        this.key = key;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER).build();
    }

    public CompletableFuture<ChiefAnswer> decide(ChiefSnapshot snapshot) {
        return send(requestJson(snapshot), body -> parse(body, snapshot.workers().size(),
                snapshot.storageWorkers().size(), snapshot.farmWorkers().size(),
                snapshot.buildWorkers().size(), snapshot.tradeWorkers().size(), snapshot.surveySites().size(), snapshot.bakingWorkers().size()));
    }

    public CompletableFuture<LaborAnswer> decideLabor(LaborSnapshot snapshot) {
        return send(requestJson(snapshot), body -> parseLabor(body, snapshot));
    }

    public CompletableFuture<SuccessionAnswer> decideSuccession(SuccessionSnapshot snapshot) {
        return send(requestJson(snapshot),body->parseSuccession(body,snapshot));
    }
    public CompletableFuture<TreasuryPurchaseAnswer> decideTreasuryPurchase(TreasuryPurchaseSnapshot snapshot) {
        return send(requestJson(snapshot),body->parseTreasuryPurchase(body,snapshot));
    }
    static String requestJson(TreasuryPurchaseSnapshot snapshot) {
        var root=new JsonObject();root.addProperty("model",MODEL);root.addProperty("stream",false);root.addProperty("max_tokens",192);
        root.add("thinking",JsonParser.parseString("{\"type\":\"disabled\"}"));
        root.add("response_format",JsonParser.parseString("{\"type\":\"json_object\"}"));
        var messages=new JsonArray();var system=new JsonObject();system.addProperty("role","system");
        system.addProperty("content","You are this city's actual incumbent chief independently acting as PUBLIC BUYER, not the resident seller or a company. "
                +"TREASURY pays the exact total integer Emeralds to PERSONAL seller; the seller's exact ordinary carrot batch goes into the public barrel. "
                +"Use only your supplied lawful public fiscal sight, earned wage obligations and publicly reported needs. Seller private wealth, hunger and motives are unknown. "
                +"Neither shortage nor quotation requires purchase. Do not invent money, waive owed wages or promise future free income. "
                +"Allowed action: "+(snapshot.buyAvailable()?"BUY, DECLINE, WAIT":"DECLINE, WAIT")
                +". BUY agrees only to this exact termsId, batch and total. DECLINE/WAIT move nothing. Later public sale, grant or production needs separate decisions. "
                +"Return JSON {action:allowed action,reason:short text}; no extra fields; reason <=120 characters.");
        var payload=RESIDENT_JSON.toJsonTree(snapshot).getAsJsonObject();
        projectPublicPurchases(payload.getAsJsonObject("fiscalFacts"),"recentPublicPurchases");
        messages.add(system);var user=new JsonObject();user.addProperty("role","user");user.addProperty("content",payload.toString());messages.add(user);root.add("messages",messages);
        String body=RESIDENT_JSON.toJson(root);if(body.getBytes(StandardCharsets.UTF_8).length>32768)throw new IllegalArgumentException("chief-treasury-purchase-payload-oversized");return body;
    }
    static TreasuryPurchaseAnswer parseTreasuryPurchase(String body,TreasuryPurchaseSnapshot snapshot) {
        int input=-1,output=-1;
        try {
            var envelope=JsonParser.parseString(body).getAsJsonObject();var usage=envelope.getAsJsonObject("usage");
            if(usage==null)throw new IllegalArgumentException();
            int in=integer(usage.get("prompt_tokens")),out=integer(usage.get("completion_tokens"));if(in<0||out<0)throw new IllegalArgumentException();input=in;output=out;
            var choice=envelope.getAsJsonArray("choices").get(0).getAsJsonObject();if(!"stop".equals(string(choice.get("finish_reason"))))throw new IllegalArgumentException();
            var payload=JsonParser.parseString(string(choice.getAsJsonObject("message").get("content"))).getAsJsonObject();
            if(!payload.keySet().equals(java.util.Set.of("action","reason")))throw new IllegalArgumentException();
            var action=TreasuryPurchaseAnswer.Action.valueOf(string(payload.get("action")));
            if(action==TreasuryPurchaseAnswer.Action.BUY&&!snapshot.buyAvailable())throw new IllegalArgumentException();
            String reason=string(payload.get("reason"));if(reason.isBlank()||reason.length()>120||reason.chars().anyMatch(Character::isISOControl))throw new IllegalArgumentException();
            return new TreasuryPurchaseAnswer(action,reason,string(envelope.get("model")),input,output);
        }catch(RuntimeException invalid){throw new Failure(FailureClass.PROTOCOL_ANSWER,"chief-treasury-purchase-answer-invalid",input,output);}
    }
    static String requestJson(SuccessionSnapshot snapshot) {
        var root=new JsonObject();root.addProperty("model",MODEL);root.addProperty("stream",false);root.addProperty("max_tokens",192);
        root.add("thinking",JsonParser.parseString("{\"type\":\"disabled\"}"));
        root.add("response_format",JsonParser.parseString("{\"type\":\"json_object\"}"));
        var messages=new JsonArray();var system=new JsonObject();system.addProperty("role","system");
        system.addProperty("content","You are this city's public succession institution, not its deceased chief. Only public membership and confirmed vacancy facts are supplied. Nomination is not consent, appointment, wealth, income or permission to work. Independently nominate any listed alias or WAIT; no preferred first candidate. Return JSON {action:NOMINATE,candidate:nN,reason:short text} or {action:WAIT,reason:short text}. The nominee later independently chooses travel and separately accepts the full office at the known point. Invent no resources, private knowledge or willingness. One line reason <=120 characters.");
        messages.add(system);var user=new JsonObject();user.addProperty("role","user");user.addProperty("content",RESIDENT_JSON.toJson(snapshot));messages.add(user);root.add("messages",messages);
        String body=RESIDENT_JSON.toJson(root);if(body.getBytes(StandardCharsets.UTF_8).length>32768)throw new IllegalArgumentException("chief-succession-payload-oversized");return body;
    }
    static SuccessionAnswer parseSuccession(String body,SuccessionSnapshot snapshot) {
        int input=-1,output=-1;
        try {
            var e=JsonParser.parseString(body).getAsJsonObject();var usage=e.getAsJsonObject("usage");
            if(usage==null)throw new IllegalArgumentException();
            int in=integer(usage.get("prompt_tokens")),out=integer(usage.get("completion_tokens"));if(in<0||out<0)throw new IllegalArgumentException();input=in;output=out;
            var choice=e.getAsJsonArray("choices").get(0).getAsJsonObject();
            if(!"stop".equals(string(choice.get("finish_reason"))))throw new IllegalArgumentException();
            var p=JsonParser.parseString(string(choice.getAsJsonObject("message").get("content"))).getAsJsonObject();
            String action=string(p.get("action"));boolean wait=action.equals("WAIT");
            if(!wait&&!action.equals("NOMINATE")||!p.keySet().equals(wait?java.util.Set.of("action","reason"):java.util.Set.of("action","candidate","reason")))throw new IllegalArgumentException();
            int index=-1;if(!wait){String alias=string(p.get("candidate"));index=snapshot.candidates().indexOf(alias);if(index<0)throw new IllegalArgumentException();}
            String reason=string(p.get("reason"));if(reason.isBlank()||reason.length()>120||reason.chars().anyMatch(Character::isISOControl))throw new IllegalArgumentException();
            return new SuccessionAnswer(index,reason,string(e.get("model")),input,output);
        }catch(RuntimeException invalid){throw new Failure(FailureClass.PROTOCOL_ANSWER,"chief-succession-answer-invalid",input,output);}
    }

    private <T> CompletableFuture<T> send(String body, java.util.function.Function<String, T> parser) {
        HttpRequest request = HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(10))
                .header("Authorization", "Bearer " + key)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)).build();
        return http.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .orTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
                .thenApply(response -> {
                    if (response.statusCode() != 200)
                        throw httpFailure(response.statusCode());
                    if(response.body().length()>16384)
                        throw new Failure(FailureClass.RESPONSE_OVERSIZED, "chief-response-oversized");
                    return parser.apply(response.body());
                });
    }

    static Failure safeFailure(Throwable error) { return new Failure(failureClass(error), failureCode(error)); }

    static String requestJson(LaborSnapshot snapshot) {
        String body=laborPayload(snapshot);
        if(body.getBytes(StandardCharsets.UTF_8).length>32768)throw new IllegalArgumentException("chief-labor-payload-oversized");
        return body;
    }
    /** Measures the same complete serialization before its local request-resource guard. */
    static int laborPayloadBytes(LaborSnapshot snapshot){return laborPayload(snapshot).getBytes(StandardCharsets.UTF_8).length;}
    /** Never give the model an example using a worker or site absent from this snapshot. */
    private static String availableExamples(LaborSnapshot snapshot) {
        var examples=new java.util.ArrayList<String>();
        for(String action:List.of("OFFER","OFFER_YIELD")){
            snapshot.workers().stream().filter(w->action.equals("OFFER")?w.privateSeed():w.harvestYield()).findFirst()
                    .ifPresent(w->examples.add("{\"action\":\""+action+"\",\"worker\":\""+w.alias()+"\",\"wage\":1,\"reason\":\"short explanation\"}"));
        }
        if(!snapshot.buyers().isEmpty())examples.add("{\"action\":\"SELL\",\"worker\":\"b0\",\"carrots\":1,\"price\":1,\"reason\":\"short explanation\"}");
        if(!snapshot.recipients().isEmpty())examples.add("{\"action\":\"GRANT\",\"worker\":\"g0\",\"carrots\":1,\"reason\":\"short explanation\"}");
        if(!snapshot.surveys().isEmpty())examples.add("{\"action\":\"SURVEY\",\"worker\":\"i0\",\"reason\":\"short explanation\"}");
        examples.add("{\"action\":\"WAIT\",\"reason\":\"short explanation\"}");
        return "Reply JSON only. Shapes, not recommendations: "+String.join(" or ",examples)
                +". For worker copy one exact alias listed for that action in aliasChoices. Empty means unavailable. Never use resident.id or fieldRef as worker. ";
    }
    private static String laborPayload(LaborSnapshot snapshot) {
        var root = new JsonObject();
        root.addProperty("model", MODEL); root.addProperty("stream", false); root.addProperty("max_tokens", 192);
        root.add("thinking", JsonParser.parseString("{\"type\":\"disabled\"}"));
        root.add("response_format", JsonParser.parseString("{\"type\":\"json_object\"}"));
        var messages = new JsonArray(); var system = new JsonObject(); system.addProperty("role", "system");
        system.addProperty("content", snapshot.procurement()
                ? "You independently reply as the PUBLIC SELLER to one actual ENTERPRISE carrot procurement inquiry. This is not general city planning or a personal food sale. The company cash is unknown; never infer its wealth. Use only observed public supply, public needs and the explicit anonymous request. "
                    + "Reply JSON only: {\"action\":\"SELL\",\"worker\":\"b0\",\"carrots\":1,\"price\":1,\"reason\":\"short reason\"}, or {\"action\":\"DECLINE\",\"reason\":\"short reason\"}, or {\"action\":\"WAIT\",\"reason\":\"short reason\"}. "
                    + "All quantities 1..maxCarrots and integer TOTAL batch prices 1..128 are optional, none recommended. Company separately chooses BUY/DECLINE/WAIT after this quote. Actual company Emeralds go to treasury; public carrots go to company barrel, never a personal wallet. No quote is income, payment, production or guaranteed sale. No commands, coordinates or invented resources. Use one short single-line reason."
                : snapshot.review() != null
                ? "You review an actual counteroffer for your city's public treasury. Use only supplied public observations and counterTerms; the other resident's private wallet is unknown. "
                    + "Reply JSON only: {\"action\":\"ACCEPT\",\"reason\":\"short explanation\"}, {\"action\":\"DECLINE\",\"reason\":\"short explanation\"}, or {\"action\":\"WAIT\",\"reason\":\"short explanation\"}. "
                    + "ACCEPT binds exactly the proposed counterTerms. "
                    + (snapshot.review().kind() == LaborSnapshot.Kind.WAGE
                        ? (snapshot.review().seedSource()==LaborSnapshot.SeedSource.HARVEST_YIELD
                            ? "You represent the public treasury as EMPLOYER. counterTerms.seedSource and workTerms remain binding; accept only the wage counteroffer for that same HARVEST_YIELD work. Actual successful replant with G=1/net0 earns the wage; no fake delivery or minted money. Other positive net cargo must actually be fully delivered. "
                            : "For WAGE you represent the public treasury as EMPLOYER, and the resident is the WORKER. The worker harvests and replants one real mature carrot plot, then delivers its net new carrots into the public barrel. After actual delivery the treasury pays counterTerms.wage existing Emeralds to the worker. This reduces treasury cash; approval alone does no work and pays no wage. ")
                        : "For SALE you represent the public treasury as SELLER, and the resident is the private BUYER. At actual settlement the public barrel sends counterTerms.carrots to the buyer, and the buyer pays counterTerms.price existing Emeralds into the treasury. The treasury receives that exact total batch price; it does not pay it. Current treasury cash is not an upper limit on the sale price, and zero treasury cash alone does not prevent a sale. The price is an integer total for the entire batch, not a unit price. Approval creates no revenue yet; a distant buyer still independently chooses travel and a fresh purchase after arrival. ")
                    + (snapshot.review().kind()==LaborSnapshot.Kind.WAGE&&snapshot.observation().containsKey("laborTerms")
                        ? "This is the original conditional two-leg laborTerms contract. Previously observed maturity/funds are not current guarantees; exact original field/store and seed rules remain binding. " : "")
                    + "Java still checks resources, permissions and execution. "
                    + "DECLINE and WAIT approve nothing and move no resources. No OFFER, SELL, worker alias or amounts in your reply, and no silent revision of terms. "
                    + "Decide freely using public reserves, food needs, actual cash, costs and observed replies; no price or acceptance is required. Do not invent income, stock, forecasts or private wealth. "
                    + "marketSettlementEvidence counts only retained actual settlements. A quoted price, arrival, acceptance or refusal is not a paid sale or established market value; when settledTradeCount is zero no settled price is supplied. "
                    + "Give one single-line reason of at most 120 characters. No commands or coordinates."
                : "Manage public treasury/food from supplied facts and anonymous candidates. Private wallets/forecasts are unknown. "
                + availableExamples(snapshot)
                + "OFFER requires privateSeed=true; OFFER_YIELD requires harvestYield=true. "
                + "capturedDirectLaborProposalAliases lists options, not current execution permission. OFFER consumes a private seed. OFFER_YIELD replants from harvest with no pre-existing private seed. Empty lists still allow other actions including noticeOptions. "
                + (snapshot.observation().containsKey("conditionalLaborPolicy")
                    ? "See conditionalLaborPolicy.seedModes. "
                    : LaborSnapshot.workTerms(LaborSnapshot.SeedSource.HARVEST_YIELD)+" ")
                + "OFFER fN: propose 1..wageLimit for harvest, replant and net delivery. Worker may counter/refuse. Pay only for performance. laborTermsShared applies to all workers. fieldRef pN means laborFieldObservations row N. Past funds/fields can change; withinTimeWindow is recency only. "
                + "SELL bN: offer 1..maxCarrots for 1..128 Emeralds total to treasury. maxCarrots is a batch limit, never a wallet. Buyers had funds for a positive bid at capture, possibly less than your price. Compare a single meal and smaller batches to actual wage receipts and prior offers. Buyer may counter, decline or wait. "
                + "GRANT gN: offer 1..maxCarrots with no Emerald payment or debt. Transfers require separate resident consent, including travel when needed. "
                + "SURVEY iN: visit only. public_farm and public_farm_store_geometry give registered sites at captureTick or predicted distance/path/ray geometry, not actual sight, stocks, yields or authority. "
                + "Use resident.id across rounds; fN/bN/gN only this turn. self is you. Compare your pending meal with others. Wages and net yields are not market prices. Only settled trade receipts establish a price. Private food is unallocated to others. hasOwnMeal by resident id counts any visible edible portion after seed and cargo reserves. Absent means unknown. Zero carrots alone does not imply hunger. Consider today's accessible portions and next harvest after seed costs. "
                + "Requests ask for terms. PLANNED, wages, travel and accepted offers do not feed anyone. Only settlement moves money or food. recentPublicCarrotPurchases are treasury purchases from residents. *_UNAVAILABLE is failure, not refusal. TRAVEL_WAIT/DECLINE are travel choices. Missing facts are unknown. "
                + "Hunger damage after 24000 pending eligible ticks then 1HP each 1200. Peaceful none, easy floor10, normal floor1, hard lethal. Eating resets hunger and heals up to 2. "
                + "Choose freely, including WAIT. Reason: one line <=120 characters. No commands, coordinates or invented resources.");
        var observation=RESIDENT_JSON.toJsonTree(snapshot.observation()).getAsJsonObject();
        projectPublicPurchases(observation,"recentPublicCarrotPurchases");
        if(compactLaborHistory(observation) || hasNoticeContext(snapshot))
            system.addProperty("content",system.get("content").getAsString()
                    + " Table rows follow columns and inherit shared fields.");
        if(observation.has("foodAccess"))system.addProperty("content",system.get("content").getAsString()
                + " foodAccess: seenDueWithoutFood counts directly seen adults due now without an edible portion, even with partial village data. servableFromSeenStock is how many of those meals the observed public supply could cover in principle. Neither implies a route, funds or consent. Compare access to existing stock with producing more. Check prior wages, requests and who actually ate, including others before self-grants. deferredResidents are busy. uncoveredToday is a due shortfall, nextMealShortfall is for one meal per adult. Missing is unknown. Respect refusals. Reconsider timing and terms after failures. mealTick is separate (-1 unknown), source unknown.");
        if(observation.has("recentUndeliveredProposals"))system.addProperty("content",system.get("content").getAsString()
                + " NOT_DELIVERED means terms never reached the worker, not a worker refusal, job or payment. localResultId is local history only.");
        if(hasNoticeContext(snapshot))system.addProperty("content",system.get("content").getAsString()
                + " Only when noticeAtPoint=true: use noticeOptions to post without a present worker. With no OPEN notice reply {action:PUBLISH_JOB,field:nN,wage:1..wageLimit,reason:text}. REPLACE uses same fields on OPEN. KEEP or WITHDRAW needs notice:id,version,reason. KEEP never extends expiry. Workers must read and choose APPLY. Posting assigns/pays nothing. Receipt zeros are event facts, not later contract totals. created=false with localProposalId means no notice was created or replaced. public_point SURVEY visits only.");
        messages.add(system);
        var state = new JsonObject(); state.addProperty("schema", snapshot.procurement()?"economy-company-public-inquiry-v1":"economy-chief-production-sales-v1");
        state.add("observation", observation);
        var workers = new JsonArray();
        var privateSeedAliases=new JsonArray();var harvestYieldAliases=new JsonArray();
        var fieldFacts=new java.util.ArrayList<JsonObject>();var fieldAliases=new java.util.LinkedHashMap<String,Integer>();
        for (var candidate : snapshot.workers()) {
            var entry = new JsonObject(); entry.addProperty("id", candidate.alias()); entry.addProperty("wageLimit", candidate.wageLimit());
            entry.add("resident",RESIDENT_JSON.toJsonTree(candidate.resident()));
            entry.addProperty("privateSeed",candidate.privateSeed());entry.addProperty("harvestYield",candidate.harvestYield());
            if(candidate.privateSeed())privateSeedAliases.add(candidate.alias());
            if(candidate.harvestYield())harvestYieldAliases.add(candidate.alias());
            if(candidate.laborTerms()!=null){
                var terms=RESIDENT_JSON.toJsonTree(candidate.laborTerms()).getAsJsonObject();
                if(terms.has("fieldOptions"))for(var mode:terms.getAsJsonObject("fieldOptions").entrySet()){
                    var option=mode.getValue().getAsJsonObject();var fact=option.remove("fieldObservation").getAsJsonObject();
                    int index=fieldAliases.computeIfAbsent(fact.toString(),key->{fieldFacts.add(fact);return fieldFacts.size()-1;});
                    option.addProperty("fieldRef","p"+index);
                }
                entry.add("laborTerms",terms);
            }workers.add(entry);
        }
        state.add("workers", workers);
        if(!snapshot.procurement()&&snapshot.review()==null){
            var directAliases=new JsonObject();directAliases.add("OFFER",privateSeedAliases);directAliases.add("OFFER_YIELD",harvestYieldAliases);
            state.add("capturedDirectLaborProposalAliases",directAliases);
            var aliases=directAliases.deepCopy();
            aliases.add("SELL",RESIDENT_JSON.toJsonTree(snapshot.buyers().stream().map(LaborSnapshot.BuyerCandidate::alias).toList()));
            aliases.add("GRANT",RESIDENT_JSON.toJsonTree(snapshot.recipients().stream().map(LaborSnapshot.GrantCandidate::alias).toList()));
            aliases.add("SURVEY",RESIDENT_JSON.toJsonTree(snapshot.surveys().stream().map(ChiefSnapshot.SurveySite::alias).toList()));
            state.add("aliasChoices",aliases);
        }
        if(observation.has("noticeOptions")){
            for(var value:observation.getAsJsonArray("noticeOptions")){
                var option=value.getAsJsonObject();var fact=option.remove("fieldObservation");if(fact==null||!fact.isJsonObject())continue;
                int index=fieldAliases.computeIfAbsent(fact.toString(),key->{fieldFacts.add(fact.getAsJsonObject());return fieldFacts.size()-1;});
                option.addProperty("fieldRef","p"+index);
            }
        }
        if(!workers.isEmpty()&&workers.asList().stream().allMatch(w->w.getAsJsonObject().has("laborTerms"))){
            var shared=new JsonObject();var first=workers.get(0).getAsJsonObject().getAsJsonObject("laborTerms");
            for(var key:java.util.List.of("conditional","store","fundingRef","policyRef")){
                var value=first.get(key);
                if(value!=null&&workers.asList().stream().allMatch(w->value.equals(w.getAsJsonObject().getAsJsonObject("laborTerms").get(key)))){
                    shared.add(key,value);for(var worker:workers)worker.getAsJsonObject().getAsJsonObject("laborTerms").remove(key);
                }
            }
            if(!shared.isEmpty())state.add("laborTermsShared",shared);
        }
        if(!fieldFacts.isEmpty()){
            // Lossless bounded table: pN identifies row N, columns retain every original observation field.
            var names=new java.util.LinkedHashSet<String>();fieldFacts.forEach(f->names.addAll(f.keySet()));
            var columns=new JsonArray();names.forEach(columns::add);var rows=new JsonArray();
            for(var fact:fieldFacts){var row=new JsonArray();for(var name:names)row.add(fact.has(name)?fact.get(name):com.google.gson.JsonNull.INSTANCE);rows.add(row);}
            var table=new JsonObject();table.add("columns",columns);table.add("rows",rows);state.add("laborFieldObservations",table);
        }
        var buyers = new JsonArray();
        for (var candidate : snapshot.buyers()) {
            var entry = new JsonObject(); entry.addProperty("id", candidate.alias()); entry.addProperty("maxCarrots", candidate.maxCarrots());
            if(snapshot.procurement()){entry.addProperty("role","ENTERPRISE");buyers.add(entry);continue;}
            entry.addProperty("self",candidate.self());entry.addProperty("worker",candidate.workerAlias());
            entry.add("resident",RESIDENT_JSON.toJsonTree(candidate.resident()));
            if(candidate.food()==null)entry.add("food",com.google.gson.JsonNull.INSTANCE);
            else {var food=new JsonObject();food.addProperty("consumableCarrots",candidate.food().consumableCarrots());
                food.addProperty("pendingMeal",candidate.food().pendingMeal());entry.add("food",food);}
            buyers.add(entry);
        }
        state.add("buyers", buyers);
        var recipients=new JsonArray();
        for(var candidate:snapshot.recipients()){
            var entry=new JsonObject();entry.addProperty("id",candidate.alias());entry.addProperty("maxCarrots",candidate.maxCarrots());
            entry.addProperty("self",candidate.self());entry.add("resident",RESIDENT_JSON.toJsonTree(candidate.resident()));recipients.add(entry);
        }
        state.add("recipients",recipients);
        state.add("surveys",RESIDENT_JSON.toJsonTree(snapshot.surveys()));
        if (snapshot.review() != null) {
            var review = snapshot.review(); var terms = new JsonObject(); terms.addProperty("kind", review.kind().name());
            if (review.kind() == LaborSnapshot.Kind.WAGE) {terms.addProperty("wage", review.wage());if(review.seedSource()==LaborSnapshot.SeedSource.HARVEST_YIELD){terms.addProperty("seedSource",review.seedSource().name());terms.addProperty("workTerms",LaborSnapshot.workTerms(review.seedSource()));}}
            else { terms.addProperty("carrots", review.carrots()); terms.addProperty("price", review.price()); }
            state.add("counterTerms", terms);
        }
        if(hasNoticeContext(snapshot))compactNoticeContext(state,observation);
        var user = new JsonObject(); user.addProperty("role", "user"); user.addProperty("content", state.toString()); messages.add(user); root.add("messages", messages);
        String body = root.toString();
        if (!snapshot.procurement() && snapshot.review() == null && body.getBytes(StandardCharsets.UTF_8).length > 32768) {
            // Different villagers and timestamps leave fewer shared fields. Keep all options and exact values.
            if (!hasNoticeContext(snapshot)) compactNoticeContext(state, observation);
            for (var key : List.of("surveys", "buyers", "recipients", "workers")) packList(state, key);
            for (var key : List.of("farmCandidates", "recentPublicCarrotPurchases")) packList(observation, key);
            system.addProperty("content", system.get("content").getAsString()
                    + " Candidate and history tables: read each row in column order with all shared fields. Use the id or alias, never row number.");
            user.addProperty("content", state.toString());
            body = root.toString();
        }
        return body;
    }

    private static void packList(JsonObject owner, String key) {
        var rows = owner.get(key);
        if (rows == null || !rows.isJsonArray()) return;
        var table = noticeRows(rows.getAsJsonArray());
        if (table != null && table.toString().length() < rows.toString().length()) owner.add(key, table);
    }

    /** Only the actual public exchange informs planning. Identity and provider receipts stay local. */
    private static void projectPublicPurchases(JsonObject observation,String field) {
        var rows = observation.get(field);
        if (rows == null || !rows.isJsonArray()) return;
        var receipts = new JsonArray();
        for (var row : rows.getAsJsonArray()) {
            var receipt = new JsonObject();
            for (var key : List.of("tick", "carrots", "emeralds"))
                receipt.add(key, row.getAsJsonObject().get(key));
            receipts.add(receipt);
        }
        observation.add(field, receipts);
    }

    private static boolean hasNoticeContext(LaborSnapshot snapshot){
        var observation=snapshot.observation();var current=observation.get("publicLaborNotice");var history=observation.get("recentPublicNoticeResults");
        return observation.containsKey("noticeOptions")||current instanceof Map<?,?> notice&&!notice.isEmpty()||history instanceof List<?> results&&!results.isEmpty();
    }
    /** A posting or retained notice history remains complete within the same wire limit, including away from the point. */
    private static void compactNoticeContext(JsonObject state,JsonObject observation){
        for(var key:List.of("noticeOptions","recentPublicNoticeResults","recentCompletedContracts","recentContractReplies","recentPublicRequests",
                "recentPublicFoodGrants","recentFoodTrades","recentPublicQuoteResponses")){
            var rows=observation.get(key);if(rows!=null&&rows.isJsonArray()&&!rows.getAsJsonArray().isEmpty()){
                var table=noticeRows(rows.getAsJsonArray());if(table!=null)observation.add(key,table);
            }
        }
        var fields=state.getAsJsonObject("laborFieldObservations");
        if(fields!=null){
            var records=new JsonArray();var columns=fields.getAsJsonArray("columns");
            for(var value:fields.getAsJsonArray("rows")){var record=new JsonObject();var row=value.getAsJsonArray();
                for(int i=0;i<columns.size();i++)record.add(columns.get(i).getAsString(),row.get(i));records.add(record);}
            var packed=noticeRows(records);if(packed!=null)state.add("laborFieldObservations",packed);
        }
    }
    private static JsonObject noticeRows(JsonArray records){
        if(records.isEmpty()||!records.get(0).isJsonObject())return null;
        var first=records.get(0).getAsJsonObject();if(records.asList().stream().anyMatch(r->!r.isJsonObject()||!r.getAsJsonObject().keySet().equals(first.keySet())))return null;
        var names=new java.util.LinkedHashSet<>(first.keySet());var shared=new JsonObject();
        for(var key:List.copyOf(names)){var value=first.get(key);if(records.asList().stream().allMatch(r->value.equals(r.getAsJsonObject().get(key)))){shared.add(key,value);names.remove(key);}}
        var columns=new JsonArray();names.forEach(columns::add);var rows=new JsonArray();
        for(var record:records){var row=new JsonArray();for(var name:names)row.add(record.getAsJsonObject().get(name));rows.add(row);}
        var table=new JsonObject();table.add("shared",shared);table.add("columns",columns);table.add("rows",rows);return table;
    }

    /** Two bounded histories use lossless rows, keeping the original request resource limit. */
    private static boolean compactLaborHistory(JsonObject observation){
        boolean compacted=false;
        for(var name:java.util.List.of("recentUndeliveredProposals","unfinishedContracts")){
            var value=observation.get(name);
            if(value==null||!value.isJsonArray()||value.getAsJsonArray().isEmpty())continue;
            var records=value.getAsJsonArray();if(!records.get(0).isJsonObject())continue;
            var first=records.get(0).getAsJsonObject();
            if(records.asList().stream().anyMatch(r->!r.isJsonObject()||!r.getAsJsonObject().keySet().equals(first.keySet())))continue;
            var names=new java.util.LinkedHashSet<>(first.keySet());var shared=new JsonObject();
            for(var key:java.util.List.of("result","reason","workerReply","contractCreated","workPerformed","deliveredCarrots","paidEmeralds","stage","remainingDelivery")){
                var common=first.get(key);
                if(common!=null&&records.asList().stream().allMatch(r->common.equals(r.getAsJsonObject().get(key)))){
                    shared.add(key,common);names.remove(key);
                }
            }
            var columns=new JsonArray();names.forEach(columns::add);var rows=new JsonArray();
            for(var record:records){var row=new JsonArray();for(var key:names)row.add(record.getAsJsonObject().get(key));rows.add(row);}
            var table=new JsonObject();table.add("shared",shared);table.add("columns",columns);table.add("rows",rows);
            observation.add(name,table);compacted=true;
        }
        return compacted;
    }

    static LaborAnswer parseLabor(String json, LaborSnapshot snapshot) {
        String stage = "envelope";
        try {
            var envelope = JsonParser.parseString(json).getAsJsonObject();
            var choice = envelope.getAsJsonArray("choices").get(0).getAsJsonObject();
            stage = "finish";
            if (!"stop".equals(choice.get("finish_reason").getAsString())) throw new IllegalArgumentException();
            stage = "json";
            var proposal = JsonParser.parseString(choice.getAsJsonObject("message").get("content").getAsString()).getAsJsonObject();
            stage = "action";
            var action = LaborAnswer.Action.valueOf(string(proposal.get("action")));
            if (snapshot.procurement()
                    ? action != LaborAnswer.Action.SELL && action != LaborAnswer.Action.DECLINE && action != LaborAnswer.Action.WAIT
                    : snapshot.review() == null
                    ? action != LaborAnswer.Action.OFFER && action != LaborAnswer.Action.OFFER_YIELD && action != LaborAnswer.Action.SELL && action != LaborAnswer.Action.GRANT && action != LaborAnswer.Action.SURVEY && action != LaborAnswer.Action.WAIT
                        &&action!=LaborAnswer.Action.PUBLISH_JOB&&action!=LaborAnswer.Action.REPLACE&&action!=LaborAnswer.Action.KEEP&&action!=LaborAnswer.Action.WITHDRAW
                    : action != LaborAnswer.Action.ACCEPT && action != LaborAnswer.Action.DECLINE && action != LaborAnswer.Action.WAIT)
                throw new IllegalArgumentException();
            var keys = (action == LaborAnswer.Action.OFFER || action == LaborAnswer.Action.OFFER_YIELD) ? java.util.Set.of("action", "worker", "wage", "reason")
                    : action == LaborAnswer.Action.SELL ? java.util.Set.of("action", "worker", "carrots", "price", "reason")
                    : action == LaborAnswer.Action.GRANT ? java.util.Set.of("action","worker","carrots","reason")
                    : action == LaborAnswer.Action.SURVEY ? java.util.Set.of("action","worker","reason")
                    : action==LaborAnswer.Action.PUBLISH_JOB||action==LaborAnswer.Action.REPLACE?java.util.Set.of("action","field","wage","reason")
                    : action==LaborAnswer.Action.KEEP||action==LaborAnswer.Action.WITHDRAW?java.util.Set.of("action","notice","version","reason")
                    : java.util.Set.of("action", "reason");
            if (!proposal.keySet().equals(keys)) throw new IllegalArgumentException();
            int index = -1, wage = 0, carrots = 0, price = 0;
            if(action==LaborAnswer.Action.PUBLISH_JOB||action==LaborAnswer.Action.REPLACE||action==LaborAnswer.Action.KEEP||action==LaborAnswer.Action.WITHDRAW){
                if(!Boolean.TRUE.equals(snapshot.observation().get("noticeAtPoint")))throw new IllegalArgumentException();
                var current=snapshot.observation().get("publicLaborNotice");boolean open=current instanceof Map<?,?> n&&"OPEN".equals(n.get("status"));
                if(action==LaborAnswer.Action.PUBLISH_JOB||action==LaborAnswer.Action.REPLACE){
                    if(action==LaborAnswer.Action.REPLACE?!open:open)throw new IllegalArgumentException();
                    var alias=string(proposal.get("field"));if(!alias.matches("n(?:[0-9]|[1-5][0-9]|6[0-3])"))throw new IllegalArgumentException();
                    index=Integer.parseInt(alias.substring(1));var values=snapshot.observation().get("noticeOptions");
                    if(!(values instanceof List<?> options)||index>=options.size()||!(options.get(index) instanceof Map<?,?> candidate)||!alias.equals(candidate.get("id")))throw new IllegalArgumentException();
                    wage=laborInteger(proposal.get("wage"),"chief-protocol-answer-wage-type");
                    if(!(candidate.get("wageLimit") instanceof Number limit)||wage<1||wage>limit.intValue())throw new IllegalArgumentException();
                }else{
                    if(!open||!(current instanceof Map<?,?> notice)||!string(proposal.get("notice")).equals(notice.get("id")))throw new IllegalArgumentException();
                    var version=proposal.get("version");if(version==null||!version.isJsonPrimitive()||!version.getAsJsonPrimitive().isNumber()
                            ||!new java.math.BigDecimal(version.getAsString()).equals(new java.math.BigDecimal(notice.get("version").toString())))throw new IllegalArgumentException();
                }
            }
            if (action == LaborAnswer.Action.OFFER || action == LaborAnswer.Action.OFFER_YIELD || action == LaborAnswer.Action.SELL || action == LaborAnswer.Action.GRANT || action == LaborAnswer.Action.SURVEY) {
                stage = "worker"; String alias = string(proposal.get("worker"));
                String prefix = (action == LaborAnswer.Action.OFFER || action == LaborAnswer.Action.OFFER_YIELD) ? "f" : action == LaborAnswer.Action.SELL ? "b" : action == LaborAnswer.Action.GRANT ? "g" : "i";
                if (!alias.matches(prefix + "[0-7]")) throw new IllegalArgumentException();
                index = Integer.parseInt(alias.substring(1));
                if (index >= ((action == LaborAnswer.Action.OFFER || action == LaborAnswer.Action.OFFER_YIELD) ? snapshot.workers().size() : action == LaborAnswer.Action.SELL ? snapshot.buyers().size() : action == LaborAnswer.Action.GRANT ? snapshot.recipients().size() : snapshot.surveys().size())) throw new IllegalArgumentException();
                stage = "answer";
                if (action == LaborAnswer.Action.OFFER || action == LaborAnswer.Action.OFFER_YIELD) {
                    var candidate=snapshot.workers().get(index);
                    if(action==LaborAnswer.Action.OFFER?!candidate.privateSeed():!candidate.harvestYield())
                        throw new Failure(FailureClass.PROTOCOL_ANSWER,"chief-protocol-answer-seed-mode");
                    wage = laborInteger(proposal.get("wage"),"chief-protocol-answer-wage-type");
                    if (wage < 1 || wage > snapshot.workers().get(index).wageLimit())
                        throw new Failure(FailureClass.PROTOCOL_ANSWER,"chief-protocol-answer-wage-range");
                } else if(action==LaborAnswer.Action.GRANT){
                    carrots=laborInteger(proposal.get("carrots"),"chief-protocol-answer-grant-carrots-type");
                    if(carrots<1||carrots>snapshot.recipients().get(index).maxCarrots())
                        throw new Failure(FailureClass.PROTOCOL_ANSWER,"chief-protocol-answer-grant-carrots-range");
                } else if(action==LaborAnswer.Action.SELL) {
                    carrots = laborInteger(proposal.get("carrots"),"chief-protocol-answer-sale-carrots-type");
                    price = laborInteger(proposal.get("price"),"chief-protocol-answer-sale-price-type");
                    if (carrots < 1 || carrots > snapshot.buyers().get(index).maxCarrots())
                        throw new Failure(FailureClass.PROTOCOL_ANSWER,"chief-protocol-answer-sale-carrots-range");
                    if (price < 1 || price > 128)
                        throw new Failure(FailureClass.PROTOCOL_ANSWER,"chief-protocol-answer-sale-price-range");
                }
            }
            stage = "usage"; var usage = envelope.getAsJsonObject("usage");
            int prompt = usage == null ? 0 : integer(usage.get("prompt_tokens"));
            int completion = usage == null ? 0 : integer(usage.get("completion_tokens"));
            if (prompt < 0 || completion < 0) throw new IllegalArgumentException();
            stage = "reason";
            String reason = string(proposal.get("reason"));
            if(reason.isBlank()) throw new Failure(FailureClass.PROTOCOL_REASON,"chief-protocol-reason-blank");
            if(reason.codePointCount(0,reason.length())>LaborAnswer.MAX_REASON_CODE_POINTS)
                throw new Failure(FailureClass.PROTOCOL_REASON,"chief-protocol-reason-length");
            if(reason.codePoints().anyMatch(c->Character.isISOControl(c)
                    ||Character.getType(c)==Character.LINE_SEPARATOR||Character.getType(c)==Character.PARAGRAPH_SEPARATOR))
                throw new Failure(FailureClass.PROTOCOL_REASON,"chief-protocol-reason-control");
            stage = "model";
            String model = string(envelope.get("model"));
            if(!model.matches("[a-zA-Z0-9._-]{1,64}")) throw new Failure(FailureClass.PROTOCOL_MODEL,"chief-protocol-model");
            stage = "answer";
            return new LaborAnswer(action, index, wage, carrots, price, reason, model, prompt, completion);
        } catch (RuntimeException invalid) {
            if(invalid instanceof Failure failure) throw failure;
            throw new Failure(FailureClass.valueOf("PROTOCOL_" + stage.toUpperCase(java.util.Locale.ROOT)), "chief-protocol-" + stage);
        }
    }

    private static int laborInteger(com.google.gson.JsonElement value,String failureCode) {
        try { return integer(value); }
        catch(RuntimeException invalid) { throw new Failure(FailureClass.PROTOCOL_ANSWER,failureCode); }
    }

    private static int integer(com.google.gson.JsonElement value) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) throw new IllegalArgumentException();
        return value.getAsBigDecimal().intValueExact();
    }

    private static String string(com.google.gson.JsonElement value) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) throw new IllegalArgumentException();
        return value.getAsString();
    }

    static String requestJson(ChiefSnapshot snapshot) {
        JsonObject root = new JsonObject();
        root.addProperty("model", MODEL);
        root.addProperty("stream", false);
        root.addProperty("max_tokens", 128);
        root.add("thinking", JsonParser.parseString("{\"type\":\"disabled\"}"));
        root.add("response_format", JsonParser.parseString("{\"type\":\"json_object\"}"));
        JsonArray messages = new JsonArray();
        JsonObject system = new JsonObject();
        system.addProperty("role", "system");
        system.addProperty("content", snapshot.foodDemand() != null
                ? "You coordinate this city's real food reserves using current sight and received reports. "
                    + "One carrot, potato, beetroot or bread is one project meal portion, not vanilla nutrition. "
                    + "Wheat, seeds and poisonous potatoes are not food portions. "
                    + "public_carrots and personal_consumable are exact carrot-only subtotals; food_portions include all four foods. "
                    + "Farmer carrot and potato planting reserves and protected public cargo are excluded from personal food portions. "
                    + "STORE candidates name a concrete carrot, potato, beetroot or bread item; count is the maximum offered batch, at most 16. "
                    + "A resident independently accepts or declines; your proposal cannot substitute another food or authorize their work. "
                    + "FARM candidates with harvest_terms describe one real carrot, potato, beetroot or wheat harvest. "
                    + "Their unknown gross/net yields are not food already available: one actual matching planting item from those drops replants the crop, "
                    + "and all remaining drops enter that worker's inventory. No carried seed is required or consumed for those candidates. "
                    + "Wheat needs a separate processing permission to become bread. FARM does not authorize STORE: the worker must separately consent to a later deposit. "
                    + "BAKE candidates propose one fixed batch: 3 original carried wheat become 1 bread in that worker inventory at their own composter. "
                    + "The worker independently accepts BAKE or declines; no automatic repetition, deposit, composting, wages or meals are authorized. "
                    + "Incomplete knowledge contains observed subtotals only; unknown is not zero. Village totals and thresholds are null until complete. "
                    + "When knowledge is incomplete, local food candidates remain optional verified tasks, not proof of a village-wide shortfall. "
                    + "You may choose SURVEY, FARM, BAKE, STORE or WAIT from the actual listed candidates in the same request. "
                    + "Choose {\"action\":\"SURVEY\",\"worker\":\"i0\",\"reason\":\"short explanation\"} "
                    + "from survey_candidates to move YOURSELF and gather information; another listed local food task or WAIT is also valid. "
                    + "public_farm or public_farm_store_geometry/source public-asset-register-current-read is public register geometry/use read at captureTick, not a past announcement or current crop age, yield or stock. Omitted window sites are not absent or proven unreachable. public_farm_store_geometry is predicted distance/path/ray geometry only, never observed stock, workers or labor permission. Only later actual local sight can establish crop state. "
                    + "Directions identify areas to investigate, not known resident or resource locations. "
                    + "The near_* directions are relative to your current position; north/east/south/west are around the registered city center. "
                    + "previous_result is this boot's actual navigation result, not proof of inventory knowledge. Arrival grants no resources or automatic knowledge. "
                    + "previous_movement_count is 0 or 1: whether progress towards that destination was recorded in its last investigation, not travelled blocks or completed production. "
                    + "Reports are bounded stale estimates, not a live inventory ledger; respect their supplied age. Reply with JSON only: "
                    + "{\"action\":\"STORE\",\"worker\":\"s0\",\"reason\":\"short explanation\"}, "
                    + "{\"action\":\"FARM\",\"worker\":\"f0\",\"reason\":\"short explanation\"}, "
                    + "{\"action\":\"BAKE\",\"worker\":\"k0\",\"reason\":\"short explanation\"}, "
                    + "or {\"action\":\"WAIT\",\"reason\":\"short explanation\"}. "
                    + "Use only the anonymous supplied food_demand and listed candidates. Decide whether to "
                    + "produce, bake one batch, deposit surplus or wait based on reserve shortfall, pending meals, available surplus "
                    + "and travel distance. Choose the candidate and explain your economic reasoning; there is no "
                    + "fixed action priority. Choose WAIT if acting is unjustified or no candidate is available. "
                    + "Only complete knowledge has a public-stock warning of two meal-days and target of four; "
                    + "with incomplete knowledge all three thresholds remain null and cannot be inferred from observed subtotals. "
                    + "Choose local work using its supplied actual facts and pending needs without inventing remote inventories. effective_reserve is unallocated public food only, "
                    + "not private holdings minus pending meals. Private food is not available to another hungry resident without a separate voluntary transfer. "
                    + "pending_residents_without_own_meal counts observed pending residents with no usable food of their own; null means this distribution is unknown. "
                    + "minimum_uncovered_meals is only a lower bound even if all observed public food could be shared, not proof of routes, pickup permission or eating. "
                    + "Aggregate stock arithmetic never proves an individual's pending meal is covered. With complete knowledge FARM candidates are omitted when replenishment "
                    + "is off; incomplete local candidates do not assert or change that village-wide state. No WORK, BUILD, TRADE, commands, coordinates or invented resources. "
                    + "Give one single-line reason of at most 80 characters. Java rechecks all permissions."
                : "You are a Minecraft village chief. Reply with JSON only: "
                + "{\"action\":\"WORK\",\"worker\":\"w0\",\"reason\":\"short explanation\"}, "
                + "{\"action\":\"STORE\",\"worker\":\"s0\",\"reason\":\"short explanation\"}, "
                + "{\"action\":\"FARM\",\"worker\":\"f0\",\"reason\":\"short explanation\"}, "
                + "{\"action\":\"BUILD\",\"worker\":\"b0\",\"reason\":\"short explanation\"}, "
                + "or {\"action\":\"WAIT\",\"reason\":\"short explanation\"}. "
                + "When trade_candidates are listed, an opted-in player is present; you may choose "
                + "{\"action\":\"TRADE\",\"worker\":\"t0\",\"reason\":\"short explanation\"} "
                + "for a real vanilla offer backed by registered stock. "
                + "Choose one listed candidate or WAIT using only the supplied resources, work opportunities, "
                + "storage needs, funded blueprint and consenting player's trade offers. "
                + "Decide which action and worker are appropriate and explain your reasoning; "
                + "there is no fixed action priority. Choose WAIT if acting is unjustified. "
                + "Give a single-line reason of at most 120 characters using only the supplied candidate facts. "
                + "Java has already validated routes and resource ownership. No commands, coordinates or invented resources.");
        messages.add(system);
        JsonObject user = new JsonObject();
        user.addProperty("role", "user");
        if(snapshot.foodDemand()!=null) system.addProperty("content",system.get("content").getAsString()+" A proposal is not completed work. public_work_feedback contains only bounded actual results from this boot; an empty list is not proof that no earlier work occurred. CANCELLED is not a resident's explicit refusal, and neither a proposal nor approval feeds anyone. food_participants links each current candidate to a stable same-city resident pseudonym and their public food goal/revision. The same resident may have a different candidate alias in a later request; match feedback by resident, not by candidate position. UNPLANNED means unknown intent, not willingness to cooperate. A public goal is not consent to a task or permission over assets. A null feedback resident has unknown identity; do not infer it. Use the new observed candidates and facts to choose freely, including another task, resident, survey or WAIT; do not replay a failed offer as permission. observed_pooled_meal_gap and aggregate_after_pending are aggregate arithmetic, not a full village deficit, public reserve or allocation. A zero pooled gap can coexist with empty hungry residents. Private food has not automatically moved to other pending residents: STORE, collection and consumption are separate voluntary actions. WAIT remains valid; no fixed action priority is imposed.");
        JsonObject state = new JsonObject();
        boolean localFoodCandidates = !snapshot.storageWorkers().isEmpty() || !snapshot.farmWorkers().isEmpty()
                || !snapshot.bakingWorkers().isEmpty();
        state.addProperty("schema", snapshot.foodDemand() == null ? "village-chief-work-v1"
                : snapshot.foodDemand().complete() ? "city-food-chief-v1"
                : localFoodCandidates ? "city-local-food-chief-v1" : "city-chief-survey-v1");
        if (snapshot.foodDemand() != null) {
            var demand = snapshot.foodDemand();
            JsonObject facts = new JsonObject();
            facts.addProperty("complete", demand.complete());
            facts.addProperty(demand.complete() ? "adult_residents" : "observed_adult_residents", demand.adultResidents());
            facts.addProperty("unknown_residents", demand.unknownResidents());
            facts.addProperty("unknown_public_stores", snapshot.unknownStores());
            facts.addProperty(demand.complete() ? "public_carrots" : "observed_public_carrots", demand.publicCarrots());
            facts.addProperty(demand.complete() ? "personal_consumable" : "observed_personal_consumable", demand.personalConsumable());
            facts.addProperty(demand.complete() ? "public_food_portions" : "observed_public_food_portions", demand.publicFoodPortions());
            facts.addProperty(demand.complete() ? "personal_food_portions" : "observed_personal_food_portions", demand.personalFoodPortions());
            facts.addProperty(demand.complete() ? "pending_meals" : "observed_pending_meals", demand.pendingMeals());
            facts.addProperty(demand.complete() ? "pending_residents_without_own_meal" : "observed_pending_residents_without_own_meal",
                    demand.pendingResidentsWithoutOwnMeal());
            facts.addProperty(demand.complete() ? "minimum_uncovered_meals" : "observed_minimum_uncovered_meals",
                    demand.minimumUncoveredMeals());
            facts.addProperty(demand.complete() ? "aggregate_after_pending" : "observed_aggregate_after_pending",
                    demand.aggregateAfterPending());
            facts.addProperty("allocation_limits","Private stock is owned, not public or assigned to another resident. Own-meal availability excludes planting reserves and protected cargo; TTL-only availability is unknown. Public stock is unallocated: access, route, permission, voluntary pickup and eating still need actual checks. Partial counts describe observed residents only.");
            facts.addProperty("observed_pooled_meal_gap",Math.max(0,demand.pendingMeals()
                    -demand.publicFoodPortions()-demand.personalFoodPortions()));
            facts.addProperty("reported_residents", demand.reportedResidents());
            facts.addProperty("oldest_report_age_ticks", demand.oldestReportAge());
            facts.addProperty("knowledge", "current-sight-plus-received-reports-ttl-1200");
            facts.addProperty("effective_reserve", demand.complete() ? demand.effectiveReserve() : null);
            facts.addProperty("warning", demand.complete() ? demand.warning() : null);
            facts.addProperty("target", demand.complete() ? demand.target() : null);
            state.add("food_demand", facts);
            JsonObject feedback=new JsonObject();
            feedback.addProperty("scope","this-boot-not-complete-history");
            JsonArray recent=new JsonArray();
            for(var result:snapshot.recentFoodWork()) {
                JsonObject event=new JsonObject();
                event.addProperty("action",result.action().name());event.addProperty("status",result.status().name());
                event.addProperty("diagnostic",result.diagnostic());event.addProperty("age_ticks",snapshot.tick()-result.tick());
                event.addProperty("resident",result.resident());
                recent.add(event);
            }
            feedback.add("recent",recent);state.add("public_work_feedback",feedback);
            JsonArray participants=new JsonArray();
            for(var participant:snapshot.foodParticipants()) {
                JsonObject entry=new JsonObject();
                entry.addProperty("candidate",participant.alias());entry.addProperty("resident",participant.resident());
                entry.addProperty("goal",participant.goal());entry.addProperty("revision",participant.revision());
                participants.add(entry);
            }
            state.add("food_participants",participants);
            state.addProperty("production_assessment", demand.complete() ? "assessed"
                    : localFoodCandidates ? "local-candidates-only" : "not-assessed-incomplete-food");
        }
        JsonArray surveys = new JsonArray();
        for (var site : snapshot.surveySites()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("id", site.alias());
            entry.addProperty("purpose", site.purpose());
            entry.addProperty("distance", site.distance());
            entry.addProperty("previous_result", site.previousResult());
            entry.addProperty("previous_movement_count", site.previousMovementCount());
            if(site.source()!=null){entry.addProperty("source",site.source());entry.addProperty("crop",site.crop());entry.addProperty("captureTick",site.captureTick());}
            surveys.add(entry);
        }
        state.add("survey_candidates", surveys);
        if(snapshot.surveyWindow()!=null)state.add("survey_window",RESIDENT_JSON.toJsonTree(snapshot.surveyWindow().publicView()));
        JsonArray workers = new JsonArray();
        for (var worker : snapshot.workers()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("id", worker.alias());
            entry.addProperty("profession", worker.profession());
            entry.addProperty("distance", worker.distance());
            entry.addProperty("health_ratio", worker.healthRatio());
            workers.add(entry);
        }
        state.add("work_candidates", workers);
        JsonArray storage = new JsonArray();
        for (var worker : snapshot.storageWorkers()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("id", worker.alias());
            entry.addProperty("item", worker.item());
            entry.addProperty("count", worker.count());
            entry.addProperty("distance", worker.distance());
            storage.add(entry);
        }
        state.add("store_candidates", storage);
        JsonArray farms = new JsonArray();
        for (var worker : snapshot.farmWorkers()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("id", worker.alias());
            entry.addProperty("crop", worker.crop());
            entry.addProperty("distance", worker.distance());
            if (worker.harvestTerms() != null) {
                var terms = worker.harvestTerms();
                JsonObject harvest = new JsonObject();
                harvest.addProperty("crop", terms.crop().id());
                harvest.addProperty("produce_item", terms.produceItem());
                harvest.addProperty("planting_item", terms.plantingItem());
                harvest.addProperty("planting_source", "actual_harvest_drops");
                harvest.addProperty("planting_units", 1);
                harvest.add("gross_yield", com.google.gson.JsonNull.INSTANCE);
                harvest.add("net_yield", com.google.gson.JsonNull.INSTANCE);
                harvest.addProperty("remainder_destination", "worker_inventory");
                harvest.addProperty("store_requires_new_consent", true);
                entry.add("harvest_terms", harvest);
            }
            farms.add(entry);
        }
        state.add("farm_candidates", farms);
        JsonArray baking = new JsonArray();
        for (var worker : snapshot.bakingWorkers()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("id", worker.alias());
            entry.addProperty("carried_wheat", worker.carriedWheat());
            entry.addProperty("distance", worker.distance());
            JsonObject recipe = new JsonObject();
            recipe.addProperty("input_item", "minecraft:wheat"); recipe.addProperty("input_units", 3);
            recipe.addProperty("output_item", "minecraft:bread"); recipe.addProperty("output_units", 1);
            recipe.addProperty("input_source", "carried_inventory");
            recipe.addProperty("output_destination", "worker_inventory");
            entry.add("recipe", recipe);
            baking.add(entry);
        }
        state.add("bake_candidates", baking);
        JsonArray builds = new JsonArray();
        for (var worker : snapshot.buildWorkers()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("id", worker.alias());
            entry.addProperty("blueprint", worker.blueprint());
            entry.addProperty("remaining", worker.remaining());
            entry.addProperty("distance", worker.distance());
            builds.add(entry);
        }
        state.add("build_candidates", builds);
        JsonArray trades = new JsonArray();
        for (var worker : snapshot.tradeWorkers()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("id", worker.alias());
            entry.addProperty("buy_item", worker.buyItem());
            entry.addProperty("buy_count", worker.buyCount());
            if (worker.secondBuyCount() > 0) {
                entry.addProperty("second_buy_item", worker.secondBuyItem());
                entry.addProperty("second_buy_count", worker.secondBuyCount());
                entry.addProperty("second_registered_stock", worker.secondStock());
            }
            entry.addProperty("sell_item", worker.sellItem());
            entry.addProperty("sell_count", worker.sellCount());
            entry.addProperty("registered_stock", worker.stock());
            entry.addProperty("distance", worker.distance());
            trades.add(entry);
        }
        state.add("trade_candidates", trades);
        user.addProperty("content", state.toString());
        messages.add(user);
        root.add("messages", messages);
        return root.toString();
    }

    static ChiefAnswer parse(String json, int workerCount) { return parse(json, workerCount, 0, 0, 0); }

    static ChiefAnswer parse(String json, int workerCount, int storeCount) {
        return parse(json, workerCount, storeCount, 0, 0);
    }

    static ChiefAnswer parse(String json, int workerCount, int storeCount, int farmCount) {
        return parse(json, workerCount, storeCount, farmCount, 0);
    }

    static ChiefAnswer parse(String json, int workerCount, int storeCount, int farmCount, int buildCount) {
        return parse(json, workerCount, storeCount, farmCount, buildCount, 0);
    }

    static ChiefAnswer parse(String json, int workerCount, int storeCount, int farmCount,
                             int buildCount, int tradeCount) {
        return parse(json, workerCount, storeCount, farmCount, buildCount, tradeCount, 0);
    }

    static ChiefAnswer parse(String json, int workerCount, int storeCount, int farmCount,
                             int buildCount, int tradeCount, int surveyCount) {
        return parse(json, workerCount, storeCount, farmCount, buildCount, tradeCount, surveyCount, 0);
    }

    static ChiefAnswer parse(String json, int workerCount, int storeCount, int farmCount,
                             int buildCount, int tradeCount, int surveyCount, int bakeCount) {
        String stage="envelope";
        try {
            JsonObject envelope = JsonParser.parseString(json).getAsJsonObject();
            JsonObject choice = envelope.getAsJsonArray("choices").get(0).getAsJsonObject();
            stage="finish";
            if (!"stop".equals(choice.get("finish_reason").getAsString())) throw new IllegalArgumentException();
            stage="json";
            JsonObject proposal = JsonParser.parseString(choice.getAsJsonObject("message")
                    .get("content").getAsString()).getAsJsonObject();
            stage="action";
            String action = proposal.get("action").getAsString();
            String reason = proposal.get("reason").getAsString();
            int workerIndex = -1;
            if ("WORK".equals(action) || "STORE".equals(action)
                    || "FARM".equals(action) || "BUILD".equals(action) || "TRADE".equals(action) || "SURVEY".equals(action) || "BAKE".equals(action)) {
                stage="worker";
                String alias = proposal.get("worker").getAsString();
                String prefix = "STORE".equals(action) ? "s" : "FARM".equals(action) ? "f"
                        : "BUILD".equals(action) ? "b" : "TRADE".equals(action) ? "t" : "SURVEY".equals(action) ? "i" : "BAKE".equals(action) ? "k" : "w";
                if (!alias.matches(prefix + "[0-7]"))
                    throw new IllegalArgumentException();
                workerIndex = Integer.parseInt(alias.substring(1));
                int offered = "STORE".equals(action) ? storeCount : "FARM".equals(action) ? farmCount
                        : "BUILD".equals(action) ? buildCount : "TRADE".equals(action) ? tradeCount
                        : "SURVEY".equals(action) ? surveyCount : "BAKE".equals(action) ? bakeCount : workerCount;
                if (workerIndex >= offered)
                    throw new IllegalArgumentException();
            } else if (!"WAIT".equals(action)) throw new IllegalArgumentException();
            stage="usage";
            JsonObject usage = envelope.has("usage") ? envelope.getAsJsonObject("usage") : null;
            int prompt = usage == null ? 0 : usage.get("prompt_tokens").getAsInt();
            int completion = usage == null ? 0 : usage.get("completion_tokens").getAsInt();
            stage="answer";
            return new ChiefAnswer(ChiefAnswer.Action.valueOf(action), workerIndex, reason,
                    envelope.get("model").getAsString(), prompt, completion);
        } catch (RuntimeException invalid) {
            throw new Failure(FailureClass.valueOf("PROTOCOL_" + stage.toUpperCase(java.util.Locale.ROOT)), "chief-protocol-"+stage);
        }
    }
}
