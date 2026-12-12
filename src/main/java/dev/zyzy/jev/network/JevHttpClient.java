package dev.zyzy.jev.network;

import com.google.gson.*;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import dev.zyzy.jev.ai.Action;
import dev.zyzy.jev.ai.Observation;
import dev.zyzy.jev.ai.VillagerObservation;
import dev.zyzy.jev.ai.VillagerRoutineObservation;
import dev.zyzy.jev.ai.VillagerSnapshot;
import dev.zyzy.jev.ai.VillagerFoodObservation;
import dev.zyzy.jev.ai.VillagerChildPickupObservation;
import dev.zyzy.jev.ai.VillagerChildApproachObservation;
import dev.zyzy.jev.ai.VillagerPublicWorkObservation;
import dev.zyzy.jev.ai.VillagerBreadObservation;
import dev.zyzy.jev.ai.VillagerFoodPlanObservation;
import dev.zyzy.jev.ai.VillagerFoodRequestObservation;
import dev.zyzy.jev.ai.VillagerChiefFoodContext;
import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.charset.CodingErrorAction;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Immutable snapshots only. No retries, Minecraft references or blocking waits. */
public final class JevHttpClient implements AutoCloseable {
    /** Local serialization resource bound, independent of request/token/cost budgets. */
    public static final int MAX_REQUEST_BYTES = 32 * 1024;
    public static final String MODEL = "jev-1.13.0";
    public static final String QUESTION_VERSION = "pillager-recent-attack-v5";
    public static final String VILLAGER_QUESTION_VERSION = "villager-danger-v2";
    public static final String VILLAGER_ROUTINE_QUESTION_VERSION = "villager-routine-v1";
    public static final String VILLAGER_CHILD_PICKUP_QUESTION_VERSION = "villager-child-pickup-v1";
    public static final String VILLAGER_CHILD_APPROACH_QUESTION_VERSION = "villager-child-approach-v1";
    public static final String VILLAGER_PUBLIC_WORK_QUESTION_VERSION = "villager-public-work-v3";
    private final URI endpoint;
    private final String key, model;
    private final Duration timeout;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "jev-http-deadline"); t.setDaemon(true); return t;
    });
    private final HttpClient client;
    private final Set<CompletableFuture<?>> active = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean closed = new AtomicBoolean();

    public JevHttpClient(String key) {
        this(URI.create("https://api.typesafe.ai/v1/systemone"), key, MODEL, Duration.ofSeconds(2));
    }
    public JevHttpClient(URI endpoint, String key, String model, Duration timeout) {
        if (key == null || key.isBlank() || model == null || model.isBlank() || timeout.isNegative()
                || timeout.isZero() || !("https".equals(endpoint.getScheme()) ||
                ("http".equals(endpoint.getScheme()) && Set.of("localhost", "127.0.0.1", "[::1]").contains(endpoint.getHost())))) {
            throw failure("CONFIG", false);
        }
        this.endpoint = endpoint; this.key = key; this.model = model; this.timeout = timeout;
        client = HttpClient.newBuilder().executor(executor).connectTimeout(timeout)
                .followRedirects(HttpClient.Redirect.NEVER).build();
    }

    public CompletableFuture<JevAnswer> evaluate(Observation observation) {
        if (closed.get()) return CompletableFuture.failedFuture(failure("CANCELLED", false));
        try { return evaluate(requestJson(observation), observation.allowedActions()); }
        catch (JevFailure failure) { return CompletableFuture.failedFuture(failure); }
    }

    public CompletableFuture<JevAnswer> evaluate(VillagerObservation observation) {
        if (closed.get()) return CompletableFuture.failedFuture(failure("CANCELLED", false));
        try { return evaluate(requestJson(observation), observation.allowedActions()); }
        catch (JevFailure failure) { return CompletableFuture.failedFuture(failure); }
    }

    public CompletableFuture<JevAnswer> evaluate(VillagerSnapshot observation) {
        if (observation instanceof VillagerObservation danger) return evaluate(danger);
        if(observation instanceof dev.zyzy.jev.ai.VillagerSuccessionObservation office){
            if(closed.get())return CompletableFuture.failedFuture(failure("CANCELLED",false));
            try{return evaluate(requestJson(office),office.allowedActions());}catch(JevFailure failure){return CompletableFuture.failedFuture(failure);}
        }

        if(observation instanceof dev.zyzy.jev.ai.VillagerPrivateSeedObservation seed){
            if(closed.get())return CompletableFuture.failedFuture(failure("CANCELLED",false));
            try{return evaluate(requestJson(seed),seed.allowedActions());}catch(JevFailure failure){return CompletableFuture.failedFuture(failure);}
        }
        if(observation instanceof dev.zyzy.jev.ai.VillagerPublicContactObservation contact){
            if(closed.get())return CompletableFuture.failedFuture(failure("CANCELLED",false));
            try{return evaluate(requestJson(contact),contact.allowedActions());}catch(JevFailure failure){return CompletableFuture.failedFuture(failure);}
        }
        if (observation instanceof VillagerFoodRequestObservation request) {
            if(closed.get())return CompletableFuture.failedFuture(failure("CANCELLED",false));
            try{return evaluate(requestJson(request),request.allowedActions());}catch(JevFailure failure){return CompletableFuture.failedFuture(failure);}
        }
        if (observation instanceof VillagerFoodPlanObservation plan) {
            if(closed.get())return CompletableFuture.failedFuture(failure("CANCELLED",false));
            try{return evaluate(requestJson(plan),plan.allowedActions());}catch(JevFailure failure){return CompletableFuture.failedFuture(failure);}
        }
        if (observation instanceof VillagerBreadObservation bread) {
            if (closed.get()) return CompletableFuture.failedFuture(failure("CANCELLED", false));
            try { return evaluate(requestJson(bread), bread.allowedActions()); }
            catch (JevFailure failure) { return CompletableFuture.failedFuture(failure); }
        }
        if (observation instanceof VillagerPublicWorkObservation work) {
            if (closed.get()) return CompletableFuture.failedFuture(failure("CANCELLED", false));
            try { return work.proposedAction()==Action.STORE?evaluateStore(work):evaluate(requestJson(work), work.allowedActions()); }
            catch (JevFailure failure) { return CompletableFuture.failedFuture(failure); }
        }
        if (observation instanceof VillagerChildApproachObservation approach) {
            if (closed.get()) return CompletableFuture.failedFuture(failure("CANCELLED", false));
            try { return evaluate(requestJson(approach), approach.allowedActions()); }
            catch (JevFailure failure) { return CompletableFuture.failedFuture(failure); }
        }
        if (observation instanceof VillagerChildPickupObservation pickup) {
            if (closed.get()) return CompletableFuture.failedFuture(failure("CANCELLED", false));
            try { return evaluate(requestJson(pickup), pickup.allowedActions()); }
            catch (JevFailure failure) { return CompletableFuture.failedFuture(failure); }
        }
        if(observation instanceof VillagerFoodObservation food) {
            if(closed.get()) return CompletableFuture.failedFuture(failure("CANCELLED",false));
            try {return evaluate(requestJson(food),food.allowedActions());}
            catch(JevFailure failure){return CompletableFuture.failedFuture(failure);}
        }
        VillagerRoutineObservation routine = (VillagerRoutineObservation) observation;
        if (closed.get()) return CompletableFuture.failedFuture(failure("CANCELLED", false));
        try { return evaluate(requestJson(routine), routine.allowedActions()); }
        catch (JevFailure failure) { return CompletableFuture.failedFuture(failure); }
    }

    /** Serializes a caller-built, bounded local snapshot before any asynchronous work starts. */
    public CompletableFuture<JevChoiceAnswer> evaluateChoice(Map<String, Object> immutableState,
                                                            Map<String, String> criteria,
                                                            String instructions) {
        if (closed.get()) return CompletableFuture.failedFuture(failure("CANCELLED", false));
        try {
            if (immutableState == null || criteria == null || criteria.isEmpty() || criteria.size() > 255
                    || instructions == null || instructions.isBlank()) throw failure("CONFIG", false);
            JsonObject choices = new JsonObject();
            for (var candidate : criteria.entrySet()) {
                if (candidate.getKey() == null || candidate.getKey().isBlank()
                        || candidate.getValue() == null || candidate.getValue().isBlank())
                    throw failure("CONFIG", false);
                choices.addProperty(candidate.getKey(), candidate.getValue());
            }
            Set<String> candidates = Set.copyOf(criteria.keySet());
            JsonObject root = new JsonObject(); root.addProperty("model", model);
            root.add("state", snapshotJson(immutableState, 0));
            JsonObject action = new JsonObject(); action.addProperty("type", "choice");
            action.addProperty("instructions", instructions); action.add("criteria", choices);
            JsonObject questions = new JsonObject(); questions.add("action", action); root.add("questions", questions);
            return evaluate(root.toString(), bytes -> parseChoice(bytes, candidates));
        } catch (JevFailure error) { return CompletableFuture.failedFuture(error); }
        catch (RuntimeException ignored) { return CompletableFuture.failedFuture(failure("CONFIG", false)); }
    }

    private static JsonElement snapshotJson(Object value, int depth) {
        if (depth > 16) throw failure("CONFIG", false);
        if (value == null) return JsonNull.INSTANCE;
        if (value instanceof String text) return new JsonPrimitive(text);
        if (value instanceof Boolean flag) return new JsonPrimitive(flag);
        if (value instanceof Number number) {
            // Only JSON numbers, never NaN/infinity or an arbitrary object's serialization.
            try { return new JsonPrimitive(new java.math.BigDecimal(number.toString())); }
            catch (NumberFormatException ignored) { throw failure("CONFIG", false); }
        }
        if (value instanceof Map<?, ?> map) {
            JsonObject object = new JsonObject();
            for (var entry : map.entrySet()) {
                if (!(entry.getKey() instanceof String key)) throw failure("CONFIG", false);
                object.add(key, snapshotJson(entry.getValue(), depth + 1));
            }
            return object;
        }
        if (value instanceof List<?> list) {
            JsonArray array = new JsonArray();
            for (Object element : list) array.add(snapshotJson(element, depth + 1));
            return array;
        }
        throw failure("CONFIG", false);
    }

    /** Approval and hypothetical quantity are independent questions in one bounded request. */
    public CompletableFuture<JevAmountDecision> evaluateAmountChoice(Map<String,Object> immutableState,
                                                                   Map<String,String> quantityCriteria,
                                                                   String instructions) {
        if (closed.get()) return CompletableFuture.failedFuture(failure("CANCELLED", false));
        try {
            if (immutableState == null || quantityCriteria == null || quantityCriteria.isEmpty()
                    || quantityCriteria.size() > 64 || instructions == null || instructions.isBlank())
                throw failure("CONFIG", false);
            JsonObject quantities = new JsonObject();
            for (var candidate : quantityCriteria.entrySet()) {
                String key = candidate.getKey();
                if (key == null || key.isBlank() || candidate.getValue() == null || candidate.getValue().isBlank())
                    throw failure("CONFIG", false);
                String integer = key.substring(key.lastIndexOf('_') + 1);
                int amount = Integer.parseInt(integer);
                if (amount < 1 || amount > 64 || !integer.equals(Integer.toString(amount)))
                    throw failure("CONFIG", false);
                quantities.addProperty(key, candidate.getValue());
            }
            Set<String> candidates = Set.copyOf(quantityCriteria.keySet());
            JsonObject root = new JsonObject(); root.addProperty("model", model);
            root.add("state", snapshotJson(immutableState, 0));
            JsonObject approval = new JsonObject(); approval.addProperty("type", "choice");
            approval.addProperty("instructions", instructions + " Independently decide whether to proceed with this operation at any feasible quantity. WAIT refuses all execution. The separate quantity question is hypothetical and does not approve an action.");
            JsonObject approvals = new JsonObject();
            approvals.addProperty("PROCEED", "Approve this operation using the independently selected feasible quantity; Java rechecks before executing.");
            approvals.addProperty("WAIT", "Refuse this operation. No quantity answer authorizes any asset movement.");
            approval.add("criteria", approvals);
            JsonObject quantity = new JsonObject(); quantity.addProperty("type", "choice");
            quantity.addProperty("instructions", "Independently choose one exact feasible quantity for state.amountTransfer, assuming hypothetically that it proceeds. Answer this question regardless of the separate approval answer; quantity alone has no execution effect. Use your own needs, actual resources and business results in state. Do not manufacture quantities, infer permission from this answer, or choose an unoffered option.");
            quantity.add("criteria", quantities);
            JsonObject questions = new JsonObject(); questions.add("approval", approval); questions.add("quantity", quantity);
            root.add("questions", questions);
            return evaluate(root.toString(), bytes -> parseAmountChoice(bytes, candidates));
        } catch (JevFailure error) { return CompletableFuture.failedFuture(error); }
        catch (RuntimeException ignored) { return CompletableFuture.failedFuture(failure("CONFIG", false)); }
    }

    /** Wood A only: at most four material candidates, one WAIT, and each exact 1..8 amount. */
    public CompletableFuture<JevBusinessDecision> evaluateMaterialChoice(Map<String,Object> state,Map<String,String> actions,Map<String,Map<String,String>> quantities,String instructions){
        if(closed.get())return CompletableFuture.failedFuture(failure("CANCELLED",false));
        try{
            if(state==null||actions==null||quantities==null||instructions==null||instructions.isBlank()||actions.size()<2||actions.size()>5||!actions.containsKey("WAIT")||quantities.isEmpty()||quantities.size()>4)throw failure("CONFIG",false);
            var expected=new HashSet<>(actions.keySet());expected.remove("WAIT");if(!expected.equals(quantities.keySet())||expected.stream().anyMatch(k->!k.matches("M[0-3]")))throw failure("CONFIG",false);
            var root=new JsonObject();root.addProperty("model",model);root.add("state",snapshotJson(state,0));var questions=new JsonObject();var action=new JsonObject();action.addProperty("type","choice");action.addProperty("instructions",instructions);action.add("criteria",businessCriteria(actions,false));questions.add("action",action);
            var offered=new LinkedHashMap<String,Set<String>>();for(var e:quantities.entrySet()){
                if(e.getValue().isEmpty()||e.getValue().size()>8||e.getValue().keySet().stream().anyMatch(k->!k.matches("[1-8]")))throw failure("CONFIG",false);
                var amount=new JsonObject();amount.addProperty("type","choice");amount.addProperty("instructions","If "+e.getKey()+": materialCandidates."+e.getKey()+". Hypothetical quantity alone is not permission; WAIT ignores it.");amount.add("criteria",businessCriteria(e.getValue(),true));questions.add("amount_"+e.getKey(),amount);offered.put(e.getKey(),Set.copyOf(e.getValue().keySet()));
            }
            root.add("questions",questions);return evaluate(root.toString(),bytes->parseBusinessChoice(bytes,Set.copyOf(actions.keySet()),Map.copyOf(offered)));
        }catch(JevFailure e){return CompletableFuture.failedFuture(e);}catch(RuntimeException invalid){return CompletableFuture.failedFuture(failure("CONFIG",false));}
    }

    /** One management action and every currently feasible transfer's independent conditional amount. */
    public CompletableFuture<JevBusinessDecision> evaluateBusinessChoice(Map<String,Object> immutableState,
            Map<String,String> actionCriteria,Map<String,Map<String,String>> quantityCriteria,String instructions) {
        if(closed.get())return CompletableFuture.failedFuture(failure("CANCELLED",false));
        try {
            if(immutableState==null||actionCriteria==null||actionCriteria.isEmpty()||actionCriteria.size()>255
                    ||quantityCriteria==null||quantityCriteria.size()>5||instructions==null||instructions.isBlank())
                throw failure("CONFIG",false);
            Set<String> operations=Set.of("INVEST","SEED","TAKE_FOOD","RETURN","DISTRIBUTE");
            var offeredOperations=new HashSet<>(actionCriteria.keySet());offeredOperations.retainAll(operations);
            if(!offeredOperations.equals(quantityCriteria.keySet()))throw failure("CONFIG",false);
            JsonObject root=new JsonObject();root.addProperty("model",model);root.add("state",snapshotJson(immutableState,0));
            JsonObject questions=new JsonObject();JsonObject action=new JsonObject();action.addProperty("type","choice");
            action.addProperty("instructions",instructions);action.add("criteria",businessCriteria(actionCriteria,false));questions.add("action",action);
            var candidates=new LinkedHashMap<String,Set<String>>();
            for(var entry:quantityCriteria.entrySet()) {
                JsonObject quantity=new JsonObject();quantity.addProperty("type","choice");
                quantity.addProperty("instructions",businessQuantityInstructions(entry.getKey()));
                quantity.add("criteria",businessCriteria(entry.getValue(),true));
                questions.add("amount_"+entry.getKey(),quantity);candidates.put(entry.getKey(),Set.copyOf(entry.getValue().keySet()));
            }
            root.add("questions",questions);Set<String> actionCandidates=Set.copyOf(actionCriteria.keySet());
            return evaluate(root.toString(),bytes->parseBusinessChoice(bytes,actionCandidates,Collections.unmodifiableMap(candidates)));
        }catch(JevFailure error){return CompletableFuture.failedFuture(error);}
        catch(RuntimeException ignored){return CompletableFuture.failedFuture(failure("CONFIG",false));}
    }
    /** Quote permission and all 128 hypothetical positive prices share one HTTP request and usage. */
    public CompletableFuture<JevBusinessDecision> evaluatePriceChoice(Map<String,Object> immutableState,
            Map<String,String> priceCriteria,String instructions) {
        if(closed.get())return CompletableFuture.failedFuture(failure("CANCELLED",false));
        try {
            if(immutableState==null||priceCriteria==null||priceCriteria.size()!=128||instructions==null||instructions.isBlank())
                throw failure("CONFIG",false);
            var expected=new HashSet<String>();for(int price=1;price<=128;price++)expected.add("PRICE_"+price);
            if(!priceCriteria.keySet().equals(expected))throw failure("CONFIG",false);
            JsonObject root=new JsonObject();root.addProperty("model",model);root.add("state",snapshotJson(immutableState,0));
            JsonObject approval=new JsonObject();approval.addProperty("type","choice");approval.addProperty("instructions",instructions);
            approval.add("criteria",businessCriteria(Map.of("PROCEED","Approve posting this batch at the separately selected price; the buyer remains free to refuse.",
                    "WAIT","Refuse quoting. The conditional price has no effect and nothing is posted or moved."),false));
            JsonObject price=new JsonObject();price.addProperty("type","choice");
            price.addProperty("instructions","If PROCEED: independently choose this batch's exact positive whole-batch Emerald total. This hypothetical price never grants permission; WAIT ignores it. No price is recommended.");
            price.add("criteria",businessCriteria(priceCriteria,false));
            JsonObject questions=new JsonObject();questions.add("action",approval);questions.add("amount_PROCEED",price);root.add("questions",questions);
            return evaluate(root.toString(),bytes->parseBusinessChoice(bytes,Set.of("PROCEED","WAIT"),Map.of("PROCEED",Set.copyOf(expected))));
        }catch(JevFailure error){return CompletableFuture.failedFuture(error);}
        catch(RuntimeException ignored){return CompletableFuture.failedFuture(failure("CONFIG",false));}
    }

    /** Quote permission and the complete caller's feasible buyer/batch table share one request and usage. */
    public CompletableFuture<JevBusinessDecision> evaluateLotChoice(Map<String,Object> immutableState,
            Map<String,String> lotCriteria,String instructions) {
        if(closed.get())return CompletableFuture.failedFuture(failure("CANCELLED",false));
        try {
            if(immutableState==null||lotCriteria==null||lotCriteria.isEmpty()||lotCriteria.size()>128
                    ||instructions==null||instructions.isBlank())throw failure("CONFIG",false);
            int[] maximum=new int[2];
            for(String key:lotCriteria.keySet()) {
                if(key==null)throw failure("CONFIG",false);
                var parts=key.split("_",-1);
                if(parts.length!=3||!parts[0].equals("LOT"))throw failure("CONFIG",false);
                int buyer=Integer.parseInt(parts[1]),quantity=Integer.parseInt(parts[2]);
                if(buyer<1||buyer>2||quantity<1||quantity>64||!key.equals("LOT_"+buyer+"_"+quantity))
                    throw failure("CONFIG",false);
                maximum[buyer-1]=Math.max(maximum[buyer-1],quantity);
            }
            for(int buyer=1;buyer<=2;buyer++)for(int quantity=1;quantity<=maximum[buyer-1];quantity++)
                if(!lotCriteria.containsKey("LOT_"+buyer+"_"+quantity))throw failure("CONFIG",false);
            JsonObject root=new JsonObject();root.addProperty("model",model);root.add("state",snapshotJson(immutableState,0));
            JsonObject approval=new JsonObject();approval.addProperty("type","choice");approval.addProperty("instructions",instructions);
            approval.add("criteria",businessCriteria(Map.of("PROCEED","Approve continuing a quote for the separately selected feasible buyer and batch; price and purchase remain independent.",
                    "WAIT","Refuse quoting. The hypothetical buyer/batch has no effect and nothing is posted or moved."),false));
            JsonObject lot=new JsonObject();lot.addProperty("type","choice");
            lot.addProperty("instructions","Assuming PROCEED: independently choose exactly one offered buyer and carrot batch. Answer regardless of permission; this hypothetical choice grants none, and WAIT ignores it. Price is chosen later, buyer may refuse; no buyer or quantity is recommended.");
            lot.add("criteria",businessCriteria(lotCriteria,false));
            JsonObject questions=new JsonObject();questions.add("action",approval);questions.add("amount_PROCEED",lot);root.add("questions",questions);
            Set<String> candidates=Set.copyOf(lotCriteria.keySet());
            return evaluate(root.toString(),bytes->parseBusinessChoice(bytes,Set.of("PROCEED","WAIT"),Map.of("PROCEED",candidates)));
        }catch(JevFailure error){return CompletableFuture.failedFuture(error);}
        catch(RuntimeException ignored){return CompletableFuture.failedFuture(failure("CONFIG",false));}
    }

    private static JsonObject businessCriteria(Map<String,String> criteria,boolean quantity) {
        if(criteria==null||criteria.isEmpty()||criteria.size()>(quantity?64:255))throw failure("CONFIG",false);
        JsonObject result=new JsonObject();
        for(var entry:criteria.entrySet()) {
            String key=entry.getKey();
            if(key==null||key.isBlank()||entry.getValue()==null||entry.getValue().isBlank())throw failure("CONFIG",false);
            if(quantity) {
                int amount=Integer.parseInt(key);
                if(amount<1||amount>64||!key.equals(Integer.toString(amount)))throw failure("CONFIG",false);
            }
            result.addProperty(key,entry.getValue());
        }
        return result;
    }
    private static String businessQuantityInstructions(String operation) {
        return "If "+operation+": transfers."+operation+".";
    }

    private CompletableFuture<JevAnswer> evaluate(String requestJson, Set<Action> allowedActions) {
        Set<String> candidates = new HashSet<>();
        for (Action action : allowedActions) candidates.add(action.name());
        return evaluate(requestJson, bytes -> {
            JevChoiceAnswer choice = parseChoice(bytes, candidates);
            Map<Action, Double> probabilities = new EnumMap<>(Action.class);
            choice.probabilities().forEach((key, value) -> probabilities.put(Action.valueOf(key), value));
            return new JevAnswer(Action.valueOf(choice.choice()), choice.confidence(), probabilities,
                    choice.model(), choice.inputTokens(), choice.outputTokens());
        });
    }

    @FunctionalInterface private interface ResponseParser<T> { T parse(byte[] bytes) throws IOException; }

    private <T> CompletableFuture<T> evaluate(String requestJson, ResponseParser<T> parser) {
        long started = System.nanoTime();
        CompletableFuture<T> result = new CompletableFuture<>();
        if (closed.get()) return CompletableFuture.failedFuture(failure("CANCELLED", false));
        active.add(result);
        AtomicReference<CompletableFuture<?>> transport = new AtomicReference<>();
        AtomicReference<LimitedBody> body = new AtomicReference<>();
        AtomicReference<JevFailure.ResponseInfo> responseInfo = new AtomicReference<>();
        AtomicReference<ScheduledFuture<?>> deadline = new AtomicReference<>();
        result.whenComplete((answer, error) -> {
            active.remove(result);
            ScheduledFuture<?> task = deadline.get(); if (task != null) task.cancel(false);
            if (error != null) {
                CompletableFuture<?> request = transport.get(); if (request != null) request.cancel(true);
                LimitedBody subscriber = body.get(); if (subscriber != null) subscriber.abort();
            }
        });
        try {
            deadline.set(timer.schedule(() -> result.completeExceptionally(failure("TIMEOUT", true).withResponse(responseInfo.get())),
                    timeout.toNanos(), TimeUnit.NANOSECONDS));
            byte[] payload = requestJson.getBytes(StandardCharsets.UTF_8);
            if (payload.length > MAX_REQUEST_BYTES) throw failure("OVERSIZE", false);
            HttpRequest request = HttpRequest.newBuilder(endpoint).timeout(timeout)
                    .header("Authorization", "Bearer " + key).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(payload)).build();
            if (closed.get() || result.isDone()) throw failure("CANCELLED", false);
            CompletableFuture<HttpResponse<byte[]>> sent = client.sendAsync(request, info -> {
                responseInfo.set(new JevFailure.ResponseInfo(info.statusCode(), JevFailure.MediaType.from(
                        info.headers().firstValue("Content-Type").orElse(null)), null));
                LimitedBody subscriber = new LimitedBody(length -> responseInfo.updateAndGet(
                        received -> received.withBytes(length))); body.set(subscriber);
                if (result.isDone()) subscriber.abort();
                return subscriber;
            });
            transport.set(sent);
            if (result.isDone()) sent.cancel(true);
            sent.whenComplete((response, error) -> {
                if (result.isDone()) return;
                if (error != null) { result.completeExceptionally(classify(error).withResponse(responseInfo.get())); return; }
                JevFailure.ResponseInfo received = responseInfo.get().withBytes(response.body().length);
                try {
                    if (response.statusCode() != 200) throw statusFailure(response);
                    T answer = parser.parse(response.body());
                    if (System.nanoTime() - started >= timeout.toNanos()) throw failure("TIMEOUT", true);
                    result.complete(answer);
                } catch (JevFailure failure) { result.completeExceptionally(failure.withResponse(received)); }
                catch (Exception ignored) { result.completeExceptionally(protocol("response-parse").withResponse(received)); }
            });
        } catch (JevFailure failure) { result.completeExceptionally(failure); }
        catch (Exception ignored) { result.completeExceptionally(failure(closed.get() ? "CANCELLED" : "CONFIG", false)); }
        if (result.isDone() && deadline.get() != null) deadline.get().cancel(false);
        return result;
    }

    String requestJson(Observation o) {
        if (!Float.isFinite(o.health()) || !Float.isFinite(o.maxHealth()) || o.maxHealth() <= 0
                || o.currentAction() == null) throw failure("CONFIG", false);
        JsonObject root = new JsonObject(); root.addProperty("model", model);
        JsonObject state = new JsonObject();
        state.addProperty("schema", QUESTION_VERSION);
        state.addProperty("health_ratio", Math.max(0, Math.min(1, o.health() / o.maxHealth())));
        state.addProperty("has_target", o.hasTarget());
        state.addProperty("target_visible", o.hasTarget() && o.targetVisible());
        if (o.hasTarget() && Double.isFinite(o.targetDistance()) && o.targetDistance() >= 0)
            state.addProperty("target_distance", o.targetDistance());
        else state.add("target_distance", JsonNull.INSTANCE);
        state.addProperty("current_action", o.currentAction().name());
        state.addProperty("visible_allies", o.visibleAllies());
        state.addProperty("recently_attacked", o.recentlyAttacked());
        JsonArray allowed = new JsonArray();
        for (Action candidate : EnumSet.copyOf(o.allowedActions())) allowed.add(candidate.name());
        state.add("allowed_actions", allowed);
        root.add("state", state);
        JsonObject criteria = new JsonObject();
        criteria.addProperty("IDLE", "Hold position without firing when no useful permitted action exists, including when there is no living target and neither patrol nor regroup is offered.");
        criteria.addProperty("CHASE", "Approach the existing target using vanilla crossbow combat when neither FLANK_LEFT nor FLANK_RIGHT is offered. Under the local tactical policy, prefer an offered flank over a direct approach when outside firing range. Loaded shots remain possible.");
        criteria.addProperty("ATTACK", "Engage a visible target within 8 blocks only if recently_attacked is false. After retreat, resume combat when recently_attacked is false and state.health_ratio is at least 0.50, including exactly 0.50.");
        criteria.addProperty("RETREAT", "Move away without firing when state.recently_attacked is true, even at high health, or when state.health_ratio <= 0.30. If state.current_action is RETREAT, continue while recently_attacked is true or health_ratio < 0.50. Do not remain in retreat at or above 0.50 solely because the previous action was RETREAT.");
        criteria.addProperty("PATROL", "With no target and no offered REGROUP route to a visible ally, follow a short Java-validated local patrol route without firing. Prefer REGROUP over PATROL when both are offered and visible_allies is positive; otherwise prefer PATROL over IDLE.");
        criteria.addProperty("FLANK_LEFT", "With a target, take the offered reachable left-side position relative to the direction toward that target, without firing while moving. Useful for a healthy ranged fighter repositioning beyond direct firing range; choose only if this side is offered.");
        criteria.addProperty("FLANK_RIGHT", "With a target, take the offered reachable right-side position relative to the direction toward that target, without firing while moving. Useful for a healthy ranged fighter repositioning beyond direct firing range; choose only if this side is offered.");
        criteria.addProperty("REGROUP", "Move to a Java-validated position near a visible ally without firing. Prefer when there are visible allies and regrouping is offered while there is no target; also useful to regroup under threat when retreat is unavailable.");
        for (Action candidate : Action.values()) if (!o.allowedActions().contains(candidate)) criteria.remove(candidate.name());
        JsonObject action = new JsonObject(); action.addProperty("type", "choice");
        action.addProperty("instructions", "Choose one high-level Pillager action only from state.allowed_actions. Follow this ordered local tactical policy. Without a target: choose REGROUP if offered with a visible ally, otherwise PATROL if offered, otherwise IDLE. With a target: first RETREAT while recently_attacked is true (a short-lived self injury signal), or at health_ratio <= 0.30, or while current_action is RETREAT and health_ratio < 0.50. Otherwise ATTACK if the target is visible and within 8 blocks. Otherwise prefer an offered FLANK_LEFT or FLANK_RIGHT over CHASE; retain the current flank side if still offered, and either side is acceptable if both are offered and no current flank exists. CHASE is the direct-approach fallback without a offered flank. IDLE is the fallback without a useful permitted option. Java validates paths and owns routes, positions and execution. Never invent targets, coordinates, commands or code.");
        action.add("criteria", criteria);
        JsonObject questions = new JsonObject(); questions.add("action", action); root.add("questions", questions);
        return new GsonBuilder().serializeNulls().create().toJson(root);
    }

    String requestJson(VillagerObservation o) {
        if (!o.inDanger()) throw protocol("villager-danger-missing");
        JsonObject root = new JsonObject(); root.addProperty("model", model);
        JsonObject state = new JsonObject();
        state.addProperty("schema", VILLAGER_QUESTION_VERSION);
        state.addProperty("health_ratio", Math.max(0, Math.min(1, o.health() / o.maxHealth())));
        state.addProperty("hostile_nearby", o.hostileNearby());
        state.addProperty("recently_hurt", o.recentlyHurt());
        state.addProperty("home_known", o.homeKnown());
        if (o.homeKnown()) state.addProperty("home_distance", o.homeDistance());
        else state.add("home_distance", JsonNull.INSTANCE);
        state.addProperty("current_action", o.currentAction().name());
        JsonArray allowed = new JsonArray();
        for (Action candidate : EnumSet.copyOf(o.allowedActions())) allowed.add(candidate.name());
        state.add("allowed_actions", allowed);
        root.add("state", state);
        JsonObject criteria = new JsonObject();
        criteria.addProperty("FLEE", "Use the villager's vanilla panic behavior to move away from a perceived hostile or recent injury. Choose when no validated home route is offered, or when recently hurt or health_ratio <= 0.40 makes immediate flight necessary.");
        if (o.allowedActions().contains(Action.GO_HOME))
            criteria.addProperty("GO_HOME", "Travel to a Java-validated reachable stand beside the villager's bed, farther from the perceived hostile. Prefer when offered, recently_hurt is false and health_ratio > 0.40.");
        JsonObject action = new JsonObject(); action.addProperty("type", "choice");
        action.addProperty("instructions", "Choose one high-level villager danger response from allowed_actions. GO_HOME is offered only after Java validates that a route exists and its destination is farther from a visible hostile. Prefer GO_HOME when offered, recently_hurt is false and health_ratio > 0.40; otherwise choose FLEE. The Java controller owns all movement. Do not invent a home, target, coordinate or command.");
        action.add("criteria", criteria);
        JsonObject questions = new JsonObject(); questions.add("action", action); root.add("questions", questions);
        return new GsonBuilder().serializeNulls().create().toJson(root);
    }

    String requestJson(VillagerRoutineObservation o) {
        JsonObject root = new JsonObject(); root.addProperty("model", model);
        JsonObject state = new JsonObject();
        state.addProperty("schema", VILLAGER_ROUTINE_QUESTION_VERSION);
        state.addProperty("health_ratio", Math.max(0, Math.min(1, o.health() / o.maxHealth())));
        state.addProperty("scheduled_action", o.scheduledAction().name());
        state.addProperty("site_distance", o.siteDistance());
        state.addProperty("current_action", o.currentAction().name());
        JsonArray allowed = new JsonArray();
        for (Action candidate : EnumSet.copyOf(o.allowedActions())) allowed.add(candidate.name());
        state.add("allowed_actions", allowed);
        root.add("state", state);
        JsonObject criteria = new JsonObject();
        criteria.addProperty("IDLE", "Do not request an extra commute. Vanilla villager activities remain in control; choose only when the offered schedule-appropriate trip is not useful.");
        if (o.scheduledAction() == Action.WORK)
            criteria.addProperty("WORK", "Travel toward this villager's own existing, Java-validated workstation during the work schedule, then return control to vanilla work tasks.");
        else criteria.addProperty("GO_HOME", "Travel toward this villager's own existing, Java-validated bed during the rest schedule, then return control to vanilla sleep tasks.");
        JsonObject action = new JsonObject(); action.addProperty("type", "choice");
        action.addProperty("instructions", "Choose one high-level villager routine action only from state.allowed_actions. A known and reachable site is already offered, and this villager is still far away. Prefer the offered scheduled_action to make the villager commute; choose IDLE only if no extra commute is useful. Java rechecks POI, schedule, danger, trade and movement. Do not invent coordinates, jobs, beds, items or commands.");
        action.add("criteria", criteria);
        JsonObject questions = new JsonObject(); questions.add("action", action); root.add("questions", questions);
        return new GsonBuilder().serializeNulls().create().toJson(root);
    }
    /** One binary permission and its independent conditional quantity, sharing a single request and usage. */
    private CompletableFuture<JevAnswer> evaluateStore(VillagerPublicWorkObservation work) {
        JsonObject root=JsonParser.parseString(requestJson(work)).getAsJsonObject();
        root.getAsJsonObject("state").addProperty("schema","villager-public-store-amount-v1");
        var questions=root.getAsJsonObject("questions");
        var action=questions.getAsJsonObject("action");
        action.addProperty("instructions","Choose IDLE or STORE independently using your actual food goal, needs, resources and results. STORE agrees only to your simultaneously selected amount_STORE, not the maximum offeredUnits. IDLE refuses all transfer regardless of that hypothetical amount. No option has a default priority; quantity alone never grants permission. Original execution_checks and all real personal costs still apply.");
        action.getAsJsonObject("criteria").addProperty("STORE","Donate your independently selected positive amount_STORE of this offered food to the public store, retaining the rest. There is no wage or guaranteed repayment; another resident's pickup and eating are separate. The offered_units is only the largest allowed amount, not a preset donation.");
        var amount=new JsonObject();amount.addProperty("type","choice");
        amount.addProperty("instructions","Assuming hypothetically that you choose STORE, independently choose one exact positive donation quantity from this complete offered set. Answer even if your separate action is IDLE; this amount has no permission effect by itself. Use your own needs, food goal and retained real food; no quantity is recommended. Existing private seed and current meal protections are already reflected in the offered maximum, so do not subtract them twice.");
        var quantities=new JsonObject();var candidates=new LinkedHashSet<String>();
        for(int units=1;units<=work.offeredUnits();units++){
            String key="UNITS_"+units;candidates.add(key);
            quantities.addProperty(key,"Donate "+units+" of the offered "+work.foodItem()+", leaving "+(work.personalFoodPortions()-units)
                    +" currently usable meal portions if fully transferred. The public store gains at most "+units+" items; actual movement remains subject to execution checks. No future harvest, pickup, meal or return is guaranteed.");
        }
        amount.add("criteria",quantities);questions.add("amount_STORE",amount);
        return evaluate(root.toString(),bytes->{
            var decision=parseBusinessChoice(bytes,Set.of("IDLE","STORE"),Map.of("STORE",Set.copyOf(candidates)));
            var selected=decision.action();var probabilities=new EnumMap<Action,Double>(Action.class);
            selected.probabilities().forEach((key,value)->probabilities.put(Action.valueOf(key),value));
            return new JevAnswer(Action.valueOf(selected.choice()),selected.confidence(),probabilities,selected.model(),selected.inputTokens(),selected.outputTokens(),decision.quantities().get("STORE"));
        });
    }

    private static JsonElement personalFoodPlan(dev.zyzy.jev.city.ResidentFoodPlanState.View plan) {
        if(plan==null)return JsonNull.INSTANCE;
        var value=new JsonObject();value.addProperty("goal",plan.goal());value.addProperty("revision",plan.revision());
        var history=new JsonArray();for(var result:plan.recentResults()){var row=new JsonObject();row.addProperty("tick",result.tick());row.addProperty("action",result.action());row.addProperty("result",result.result());history.add(row);}value.add("recent_results",history);
        value.addProperty("meaning","A revisable personal preference, not consent to any concrete action. Each task still needs your independent choice.");return value;
    }
    private static JsonElement hunger(dev.zyzy.jev.city.ResidentHungerObservation value) {
        return value==null?JsonNull.INSTANCE:new Gson().toJsonTree(value.facts());
    }
    String requestJson(dev.zyzy.jev.ai.VillagerSuccessionObservation o){
        var gson=new GsonBuilder().serializeNulls().create();var root=new JsonObject();root.addProperty("model",model);
        var state=new JsonObject();state.addProperty("schema","villager-succession-v1");state.add("publicInvitation",gson.toJsonTree(o.invitation()));state.addProperty("onsiteReading",o.onsite());
        state.addProperty("ownHealthHp",o.health());state.addProperty("ownMaxHealthHp",o.maxHealth());state.addProperty("ownMealPending",o.mealPending());
        if(o.onsite())state.addProperty("officeTerms","Voluntarily become this city's public chief. Use fresh lawful local observations and independently plan public operations. No promised wage, assets, income, private property transfer, old chief memory or old work permission. Appointment grants only this public office, never compulsory work or guaranteed resources.");
        root.add("state",state);var criteria=new JsonObject();
        for(var a:o.allowedActions())criteria.addProperty(a.name(),switch(a){case ACCEPT_LEADERSHIP->"Accept only this complete current public office read here, not any work/trade.";case DECLINE_LEADERSHIP->"Decline this nomination; no appointment, movement or resources.";case GO_PUBLIC_POINT->"Voluntarily visit this known public address to read full terms; travel is not acceptance.";default->"WAIT; neither travel nor accept office.";});
        var action=new JsonObject();action.addProperty("type","choice");action.add("criteria",criteria);action.addProperty("instructions","Decide independently. Nomination is not willingness. GO or arrival is not acceptance; only a separate fresh onsite ACCEPT_LEADERSHIP accepts full office. IDLE and decline remain optional. Do not infer wealth, resources or political support, or promise future production.");
        var questions=new JsonObject();questions.add("action",action);root.add("questions",questions);return gson.toJson(root);
    }

    String requestJson(dev.zyzy.jev.ai.VillagerPrivateSeedObservation o) {
        var root=new JsonObject();root.addProperty("model",model);var state=new JsonObject();
        state.addProperty("schema","villager-private-seed-meal-v1");state.addProperty("health_ratio",o.health()/o.maxHealth());
        state.addProperty("current_action",o.currentAction().name());
        state.add("hunger",hunger(o.hunger()));state.addProperty("current_meal_pending",true);state.addProperty("ordinary_consumable_portions",0);
        state.add("private_reserves",new Gson().toJsonTree(o.privateReserves()));state.add("personal_food_plan",personalFoodPlan(o.foodPlan()));
        state.addProperty("rules","Exactly one selected private carrot or potato is one meal. The default planting reserve remains unchanged after this one choice. Eating it loses that private planting resource; future crops, income and food are unknown. Public and company cargo are ineligible."
                +(o.ownWorkContinues()?" Your existing own commute continues under its original WORK deadline while you decide; this choice grants no work permission and does not prevent its normal completion or safety cancellation.":""));
        root.add("state",state);var criteria=new JsonObject();
        if(o.allowedActions().contains(Action.EAT_PRIVATE_CARROT_RESERVE))criteria.addProperty("EAT_PRIVATE_CARROT_RESERVE","Consume exactly your one captured private carrot reserve for the current meal, losing that planting resource.");
        if(o.allowedActions().contains(Action.EAT_PRIVATE_POTATO_RESERVE))criteria.addProperty("EAT_PRIVATE_POTATO_RESERVE","Consume exactly your one captured private potato reserve for the current meal, losing that planting resource.");
        criteria.addProperty("KEEP_PRIVATE_RESERVE","Keep these planting resources; no meal, healing or new food is supplied.");criteria.addProperty("IDLE","Wait without consuming or promising any resource.");
        var action=new JsonObject();action.addProperty("type","choice");action.add("criteria",criteria);
        action.addProperty("instructions","Choose independently among all listed options. There is no default or preferred choice. FEED_SELF or another personal goal does not authorize this meal. Only an explicit selected consumption action can authorize its exact one private item for this current pending meal; KEEP and IDLE change nothing. Do not infer future harvests or obligations.");
        var questions=new JsonObject();questions.add("action",action);root.add("questions",questions);return new GsonBuilder().serializeNulls().create().toJson(root);
    }
    String requestJson(VillagerFoodPlanObservation o) {
        var root=new JsonObject();root.addProperty("model",model);var state=new JsonObject();
        state.addProperty("schema","villager-food-plan-v1");state.addProperty("health_ratio",o.health()/o.maxHealth());
        state.add("hunger",hunger(o.hunger()));state.addProperty("current_meal_pending",o.pendingMeal());state.addProperty("personal_food_portions",o.personalFoodPortions());
        var materials=new JsonObject();o.carriedMaterials().forEach(materials::addProperty);state.add("carried_materials",materials);
        state.add("personal_food_plan",personalFoodPlan(o.foodPlan()));state.add("heard_chief_request",heardChiefRequest(o.heardChiefRequest(),o.tick(),Action.REST));
        state.addProperty("food_rules","One eligible carrot, potato, beetroot or bread supplies one meal. Wheat needs a separate 3-wheat BAKE batch; seeds and poisonous potatoes are not food. Consumable portions exclude protected planting and cargo. Unknown harvest output remains unknown.");root.add("state",state);
        var criteria=new JsonObject();criteria.addProperty("FEED_SELF","Aim to meet your own currently due meal using feasible later choices.");criteria.addProperty("BUILD_RESERVE","Aim to keep food for your own future meals using feasible later choices.");criteria.addProperty("CONTRIBUTE","Aim to contribute to public food needs you actually know, at the real personal cost of later choices.");criteria.addProperty("REST","Keep ordinary activities without currently pursuing extra food work; you can revise this preference later.");
        var action=new JsonObject();action.addProperty("type","choice");action.addProperty("instructions","Choose your own current food goal from these four equal options using your needs, resources, past plan and actual outcomes. There is no default goal or priority for public benefit. A goal does not authorize movement, harvesting, baking, donation or pickup; later tasks require independent choices. You may keep or revise your previous goal, including REST. Do not invent resources, returns or obligations.");action.add("criteria",criteria);var questions=new JsonObject();questions.add("action",action);root.add("questions",questions);return new GsonBuilder().serializeNulls().create().toJson(root);
    }

    String requestJson(dev.zyzy.jev.ai.VillagerPublicContactObservation o){
        var gson=new GsonBuilder().serializeNulls().create();var root=new JsonObject();root.addProperty("model",model);
        var state=gson.toJsonTree(o.personalFacts()).getAsJsonObject();state.addProperty("schema","villager-public-contact-v1");
        state.add("personal_food_plan",personalFoodPlan(o.foodPlan()));
        var point=new JsonObject();point.addProperty("id","p0");point.addProperty("purpose","public_square");
        point.addProperty("source",dev.zyzy.jev.city.CityRegistryState.PUBLIC_POINT_SOURCE);point.addProperty("noticeVersion",o.noticeVersion());
        point.addProperty("publishedTick",o.publishedTick());point.addProperty("distance",o.distance());point.addProperty("routeFeasibleNow",true);
        point.addProperty("meaning","An institutional address disclosed to members; publication time is not your individual hearing time. No chief presence, food, jobs or service promised.");
        state.add("known_public_point",point);root.add("state",state);
        var criteria=new JsonObject();criteria.addProperty("GO_PUBLIC_POINT","Walk yourself to the known public square to try to find a future communication opportunity; no request, trade or work accepted.");
        criteria.addProperty("IDLE","WAIT: do not make this trip now; no movement, request or resources authorized.");
        var action=new JsonObject();action.addProperty("type","choice");action.add("criteria",criteria);
        action.addProperty("instructions","Independently choose GO_PUBLIC_POINT or WAIT using your own known needs, private resources and outcomes. Both are optional. Your food goal, including REST or FEED_SELF, is a revisable preference, not a command. Income and expense are cumulative recorded settled cash flow, not profit, current cash or future income. The address reveals no distant people, public stock, prices or private wallets. Arrival only permits a fresh local observation and independent ASK_PUBLIC/SEEK_WORK/WAIT decision if communication is actually possible. It accepts no terms, food, purchase, donation or labor. No promised supply or income. Do not invent resources or chief presence.");
        var questions=new JsonObject();questions.add("action",action);root.add("questions",questions);return gson.toJson(root);
    }

    String requestJson(VillagerFoodRequestObservation o) {
        var gson=new GsonBuilder().serializeNulls().create();var root=new JsonObject();root.addProperty("model",model);
        var state=gson.toJsonTree(o.personalFacts()).getAsJsonObject();state.addProperty("schema","villager-public-food-request-v1");
        state.add("personal_food_plan",personalFoodPlan(o.foodPlan()));root.add("state",state);
        var criteria=new JsonObject();
        criteria.addProperty("ASK_PUBLIC","Tell the visible chief you want to hear a public-food quote, including if stock is empty; not a purchase or payment.");
        criteria.addProperty("SEEK_WORK","Tell the visible chief you want to hear work terms; not acceptance of any job, wage or obligation.");
        criteria.addProperty("IDLE","WAIT: express neither request now and continue ordinary activities.");
        var action=new JsonObject();action.addProperty("type","choice");action.add("criteria",criteria);
        action.addProperty("instructions","Independently choose whether to express a food inquiry, seek work, or WAIT. Your food goal is a preference, not consent to work, travel or trade. Only your selected request kind is public; private money, inventory, goal and reasons remain private. No offer, job, food, income or price is promised. The chief may WAIT or choose someone else; later concrete terms require your fresh independent decision. There is no default action, mandated public benefit, automatic donation or food spoilage.");
        var questions=new JsonObject();questions.add("action",action);root.add("questions",questions);return gson.toJson(root);
    }

    private static JsonElement heardChiefRequest(VillagerChiefFoodContext heard, long tick, Action proposed) {
        if (heard == null || tick < heard.capturedTick()) return JsonNull.INSTANCE;
        long age = tick - heard.capturedTick();
        if (age >= 1200 || heard.reportedResidents() > 0 && heard.oldestReportAgeTicks() + age >= 1200)
            return JsonNull.INSTANCE;
        var report = new JsonObject();
        report.addProperty("source", "nearby_city_chief");
        report.addProperty("available", true);
        report.addProperty("captured_tick", heard.capturedTick());
        report.addProperty("age_ticks", age);
        report.addProperty("knowledge_complete", heard.complete());
        report.addProperty("observed_pending_meals", heard.pendingMeals());
        report.addProperty("observed_public_food_portions", heard.publicFoodPortions());
        report.addProperty("unknown_residents", heard.unknownResidents());
        report.addProperty("unknown_public_stores", heard.unknownPublicStores());
        report.addProperty("reported_residents", heard.reportedResidents());
        if (heard.reportedResidents() > 0) report.addProperty("oldest_report_age_ticks", heard.oldestReportAgeTicks() + age);
        else report.add("oldest_report_age_ticks", JsonNull.INSTANCE);
        report.addProperty("purpose", switch (proposed) {
            case FARM -> "Obtain this harvest's net produce in your own inventory; public STORE needs a later independent choice.";
            case BAKE -> "Process your carried wheat into one bread in your own inventory; public STORE needs a later independent choice.";
            case REST -> "Consider your food needs and the chief's past report; no concrete work is being proposed by this planning question.";
            case STORE -> "Donate the offered personal surplus to the public store for possible later independent pickup and meals.";
            default -> throw new IllegalArgumentException("Unsupported chief food request");
        });
        report.addProperty("limits", "This is what the chief observed at captured_tick and told you, not your own observation or current whole-city truth. Unknown is not zero. Public food is not allocated to you. No wage, guaranteed return or execution permission is promised. IDLE remains your independent option; no public-interest priority is imposed.");
        return report;
    }

    String requestJson(VillagerBreadObservation o) {
        JsonObject root = new JsonObject(); root.addProperty("model", model);
        JsonObject state = new JsonObject();
        state.addProperty("schema", "villager-bread-v3");
        state.add("personal_food_plan",personalFoodPlan(o.foodPlan()));
        state.add("heard_chief_request", heardChiefRequest(o.heardChiefRequest(), o.tick(), Action.BAKE));
        state.addProperty("health_ratio", o.health() / o.maxHealth());
        state.addProperty("site_distance", o.siteDistance());
        state.addProperty("carried_wheat", o.carriedWheat());
        state.add("hunger",hunger(o.hunger()));state.addProperty("current_meal_pending", o.pendingMeal());
        state.addProperty("meal_portions_due_now", o.pendingMeal() ? 1 : 0);
        state.add("personal_food_portions", com.google.gson.JsonNull.INSTANCE);
        state.addProperty("meal_rules", "current_meal_pending means one personal meal is already due, not a future prediction. The currently consumable personal food count is not provided in this observation; null is unknown, not zero. Carried wheat is not food. One eligible bread, carrot, potato or beetroot supplies one meal portion under this mod's food clock, after private planting and public-cargo protection. If this batch succeeds, the one ordinary bread enters your inventory and can supply one meal through the separate ordinary food service. BAKE itself does not eat or distribute it.");
        JsonObject recipe = new JsonObject();
        recipe.addProperty("input_item", "minecraft:wheat"); recipe.addProperty("input_units", 3);
        recipe.addProperty("output_item", "minecraft:bread"); recipe.addProperty("output_units", 1);
        recipe.addProperty("input_source", "carried_inventory");
        recipe.addProperty("output_destination", "worker_inventory");
        state.add("recipe", recipe);
        JsonArray allowed = new JsonArray(); allowed.add("IDLE"); allowed.add("BAKE");
        state.add("allowed_actions", allowed); root.add("state", state);
        JsonObject criteria = new JsonObject();
        criteria.addProperty("IDLE", "Independently decline this optional single batch; no processing or transfer is authorized.");
        criteria.addProperty("BAKE", "Independently accept exactly one batch using 3 wheat from your bound original carried inventory slots to make 1 ordinary bread in your inventory at your own composter worksite. Carried wheat is a raw count and may include protected cargo, not proof of ownership. Java validates the exact materials, ownership, components, worksite, route, schedule, danger and whole-batch capacity before any change. No ingredients or bread are dropped on overflow. This permission does not authorize STORE, FARM, wages, automatic consumption, seed composting or another batch; each later task needs new consent.");
        state.add("execution_checks",criteria.get("BAKE"));
        criteria.addProperty("IDLE","Keep your carried wheat and continue ordinary activities. This offered batch stays undone; wheat alone is not a meal, so any due meal needs an existing eligible food or a later independent choice. You retain the ability to revise your food goal.");
        criteria.addProperty("BAKE","Use 3 of your carried wheat at your own worksite to make 1 ordinary bread in your inventory. That bread can supply one meal through the separate food service if eligible. This does not authorize STORE, a wage or another batch. The bound materials and full-batch capacity must still be valid.");
        JsonObject action = new JsonObject(); action.addProperty("type", "choice");
        action.addProperty("instructions", "Choose BAKE or IDLE using your personal food goal, actual needs, known materials, travel and past results. The goal and chief request are not consent. Consider both options with state.recipe and state.execution_checks; neither has a default priority. Unknown food, returns and other residents' assets remain unknown.");
        action.add("criteria", criteria);
        JsonObject questions = new JsonObject(); questions.add("action", action); root.add("questions", questions);
        return new GsonBuilder().serializeNulls().create().toJson(root);
    }

    String requestJson(VillagerPublicWorkObservation o) {
        JsonObject root = new JsonObject(); root.addProperty("model", model);
        JsonObject state = new JsonObject();
        state.addProperty("schema", VILLAGER_PUBLIC_WORK_QUESTION_VERSION);
        state.add("personal_food_plan",personalFoodPlan(o.foodPlan()));
        state.addProperty("health_ratio", o.health() / o.maxHealth());
        state.addProperty("proposed_action", o.proposedAction().name());
        state.add("heard_chief_request", heardChiefRequest(o.heardChiefRequest(), o.tick(), o.proposedAction()));
        state.addProperty("site_distance", o.siteDistance());
        state.addProperty("personal_carrots", o.personalCarrots());
        state.addProperty("food_item", o.foodItem());
        state.addProperty("personal_food_portions", o.personalFoodPortions());
        state.addProperty("transferable_units", o.cropWork() == null ? o.transferableUnits() : null);
        state.addProperty("planting_reserve", o.plantingReserve());
        state.add("hunger",hunger(o.hunger()));state.addProperty("current_meal_pending", o.pendingMeal());
        state.addProperty("meal_portions_due_now", o.pendingMeal() ? 1 : 0);
        state.addProperty("meal_rules", "current_meal_pending means one personal meal is already due, not a future prediction. personal_food_portions is your currently consumable food after private planting and public-cargo protection, not the village food supply. One eligible carrot, potato, beetroot or bread provides one meal portion under this mod's food clock; wheat, seeds and poisonous potatoes are not food. Farmers retain up to one private carrot and one private potato as planting reserves; protected public cargo cannot be eaten. The ordinary food service consumes an eligible portion separately; choosing this work does not itself eat a meal.");
        state.addProperty("offered_units", o.cropWork() == null ? o.offeredUnits() : null);
        if (o.cropWork() != null) {
            var crop = o.cropWork();
            JsonObject work = new JsonObject();
            work.addProperty("crop", crop.crop().id());
            work.addProperty("produce_item", crop.produceItem());
            work.addProperty("planting_item", crop.plantingItem());
            work.addProperty("carried_produce_items", crop.carriedProduceItems());
            work.addProperty("carried_planting_items", crop.carriedPlantingItems());
            work.addProperty("planting_source", "actual_harvest_drops");
            work.addProperty("planting_units", 1);
            work.add("gross_yield", com.google.gson.JsonNull.INSTANCE);
            work.add("net_yield", com.google.gson.JsonNull.INSTANCE);
            work.addProperty("net_destination", "worker_inventory");
            work.addProperty("food_use", switch (crop.crop()) {
                case CARROT -> "Each eligible remaining carrot can provide one meal portion after protection of up to one private planting reserve; the actual remaining quantity is unknown.";
                case POTATO -> "Each eligible remaining potato can provide one meal portion after protection of up to one private planting reserve; poisonous potatoes are not food. The actual remaining quantity is unknown.";
                case BEETROOT -> "Each eligible remaining beetroot can provide one meal portion; beetroot seeds are not food. The actual remaining quantity is unknown.";
                case WHEAT -> "Wheat and wheat seeds are not food. A separate BAKE proposal and your independent consent can process 3 wheat into 1 bread in your inventory; FARM does not authorize that batch or guarantee enough wheat.";
            });
            state.add("crop_work", work);
        }
        JsonArray allowed = new JsonArray();
        for (Action candidate : EnumSet.copyOf(o.allowedActions())) allowed.add(candidate.name());
        state.add("allowed_actions", allowed); root.add("state", state);
        JsonObject criteria = new JsonObject();
        criteria.addProperty("IDLE", "Decline this concrete optional public work offer. No work or inventory transfer is authorized by this choice.");
        if (o.cropWork() != null)
            criteria.addProperty("FARM", "Voluntarily accept harvesting this exact registered crop once to obtain the net drops in your inventory. Gross and net yield are unknown, not zero; offered_units and transferable_units are null because this is not a transport offer. Replant using one actual matching planting_item from this harvest's drops, never a carried private seed or invented seed. If the actual drops contain no planting item or all remaining drops do not fit, Java makes no crop or inventory change; it does not draw loot again under this permission. All remaining drops, including seeds and any poisonous-potato byproduct, enter your inventory. Use crop_work.food_use to distinguish directly usable produce from seeds and wheat needing separate processing. Carried crop counts are raw facts and may include protected cargo, not proof of ownership or movable surplus; personal_food_portions excludes protected food. This permission does not authorize STORE, transfer ownership, wages or predicted profit; a later STORE requires a new proposal and your independent consent. Java rechecks the exact crop, permissions, schedule, danger and route.");
        else if (o.proposedAction() == Action.FARM)
            criteria.addProperty("FARM", "Voluntarily accept this concrete public carrot harvest and replanting offer. One carried carrot is needed as planting seed. Harvest yield is unknown; offered_units=0 does not predict zero harvest. Java rechecks the exact offered crop, permissions, schedule and route before work.");
        else criteria.addProperty("STORE", "Voluntarily accept a donation of up to offered_units of the exact food_item from your offered stack into the registered public store. This reduces your carried stock for public availability, with no wage or guaranteed repayment, future pickup or other personal return. Moving it does not itself feed another resident; that resident must independently collect and consume food later. personal_carrots is the legacy carried carrot-only count, possibly including protected cargo, not proof of ownership or movable surplus. personal_food_portions counts all four supported foods after planting and public-cargo protection. transferable_units is this offered stack's available quantity after also retaining at most one pending meal across all foods; do not subtract that meal again. Actual moved units may be lower because Java rechecks this exact original stack, components, stock and storage capacity. Never substitute another food or stack. This is a transfer, not new production, a wage or profit.");
        JsonObject executionChecks=new JsonObject();
        for(var entry:criteria.entrySet())if(!entry.getKey().equals("IDLE"))executionChecks.add(entry.getKey(),entry.getValue());
        executionChecks.addProperty("common","The concrete choice is independent of your food goal and the chief's request. Java checks the same offer, timing, personal facts, permissions and arrival conditions; refusal never creates a replacement task. Unknown yield is not zero or a promise.");
        state.add("execution_checks",executionChecks);
        criteria.addProperty("IDLE","Continue ordinary activities and keep your current stock. This offered food task remains undone, so any current meal remains due unless the separate food service can eat an existing eligible portion. Choosing this does not arrange another worker or promise later food.");
        if(o.proposedAction()==Action.FARM)criteria.addProperty("FARM",o.cropWork()!=null
                ?"Harvest this crop once, spend one matching planting item from the actual drops on replanting, and keep the remaining real drops in your inventory. Quantity is unknown. Food use depends on the crop; wheat needs separate BAKE. This does not authorize STORE or promise wages."
                :"Harvest this carrot crop once using one carried carrot to replant, and receive the actual harvest under the original public terms. Quantity is unknown. This does not authorize another task or promise wages.");
        else criteria.addProperty("STORE","Make a donation of up to offered_units of this food from your stock to the public store. You retain the already protected pending meal; do not subtract that meal again. There is no wage or guaranteed repayment. This does not itself feed another resident: pickup and eating remain separate choices.");
        JsonObject action = new JsonObject(); action.addProperty("type", "choice");
        action.addProperty("instructions", "Choose IDLE or the offered action using your own current food goal, actual needs, resources, heard request and personal results. The goal and the chief's request do not bind your choice. Consider the cost and possible result shown for each option together with state.execution_checks. No option has a default priority; unknown resources or returns remain unknown.");
        action.add("criteria", criteria);
        JsonObject questions = new JsonObject(); questions.add("action", action); root.add("questions", questions);
        return new GsonBuilder().serializeNulls().create().toJson(root);
    }

    String requestJson(VillagerFoodObservation o) {
        JsonObject root=new JsonObject();root.addProperty("model",model);
        JsonObject state=new JsonObject();state.addProperty("schema","villager-food-v1");
        state.add("personal_food_plan",personalFoodPlan(o.foodPlan()));
        state.addProperty("health_ratio",o.health()/o.maxHealth());state.add("hunger",hunger(o.hunger()));state.addProperty("current_meal_pending",true);
        state.addProperty("needed_carrots",o.foodItem().equals("minecraft:carrot")?o.needed():0);
        state.addProperty("visible_registered_carrots",o.visibleCarrots());
        state.addProperty("food_item",o.foodItem());state.addProperty("needed_food_items",o.needed());
        state.addProperty("visible_registered_food_items",o.visibleFoodItems());
        state.addProperty("barrel_distance",o.barrelDistance());state.addProperty("reachable_registered_barrel",true);
        JsonArray allowed=new JsonArray();allowed.add("IDLE");allowed.add("FETCH_FOOD");state.add("allowed_actions",allowed);
        root.add("state",state);
        JsonObject criteria=new JsonObject();
        criteria.addProperty("FETCH_FOOD","Walk to the visible, reachable, own-city registered barrel and collect only this exact food_item offer for the current meal and, for carrots or potatoes, any missing independent planting reserve. needed_food_items is the real missing quantity, not reduced to the offered stock. visible_registered_food_items is this concrete offered stack's quantity, not the whole barrel; visible_registered_carrots is the same stack quantity only for a carrot offer and is zero otherwise. Actual moved quantity may be lower than needed_food_items. Java rechecks the original container, stack, components, quantity, permission, path, danger and inventory; never authorize a replacement food or container. Your current food goal is a preference, not permission for this pickup.");
        criteria.addProperty("IDLE","Defer this optional pickup and leave the meal pending. Do not create food or consume a planting reserve.");
        state.add("execution_checks",criteria.get("FETCH_FOOD"));
        criteria.addProperty("IDLE","Leave this offered public stack untouched and continue ordinary activities. Your meal remains pending until an eligible portion is actually available and eaten. This choice preserves the stock for others and does not arrange replacement food for you.");
        criteria.addProperty("FETCH_FOOD","Travel to the offered public barrel and collect up to the real missing quantity of this food from the bound stack. Keep any required separate planting reserve; an eligible portion can then satisfy your meal through the food service. Actual receipt may be smaller if stock or capacity limits it.");
        JsonObject action=new JsonObject();action.addProperty("type","choice");
        action.addProperty("instructions","Choose only IDLE or FETCH_FOOD for this hungry villager using the bounded local report. Never invent coordinates, containers, items, commands or other residents.");
        action.add("criteria",criteria);JsonObject questions=new JsonObject();questions.add("action",action);root.add("questions",questions);
        return new GsonBuilder().serializeNulls().create().toJson(root);
    }

    String requestJson(VillagerChildPickupObservation o) {
        JsonObject root = new JsonObject(); root.addProperty("model", model);
        JsonObject state = new JsonObject();
        state.addProperty("schema", VILLAGER_CHILD_PICKUP_QUESTION_VERSION);
        state.addProperty("health_ratio", o.health() / o.maxHealth());
        state.addProperty("carried_carrots", o.carriedCarrots());
        state.addProperty("needed_carrots", o.needed());
        JsonArray candidates = new JsonArray();
        JsonObject criteria = new JsonObject();
        criteria.addProperty("IDLE", "Defer this optional pickup. Leave the existing items untouched.");
        for (var candidate : o.candidates()) {
            JsonObject item = new JsonObject();
            item.addProperty("slot", candidate.slot());
            item.addProperty("item_id", candidate.itemId());
            item.addProperty("count", candidate.count());
            item.addProperty("distance", candidate.distance());
            candidates.add(item);
            criteria.addProperty(VillagerChildPickupObservation.actionForSlot(candidate.slot()).name(),
                    "Choose the existing whole item stack in candidate slot " + candidate.slot()
                            + ". Java rechecks this exact local offer, capacity, distance, lifecycle and transfer permission.");
        }
        state.add("candidates", candidates);
        JsonArray allowed = new JsonArray();
        for (Action candidate : EnumSet.copyOf(o.allowedActions())) allowed.add(candidate.name());
        state.add("allowed_actions", allowed); root.add("state", state);
        JsonObject action = new JsonObject(); action.addProperty("type", "choice");
        action.addProperty("instructions", "Choose one offered PICKUP_CHILD slot or IDLE using only this local report. "
                + "Consider health, carried food, need, stack counts and distances. Slots identify different existing "
                + "objects even when their item facts match. Choose a specific slot yourself; IDLE is a valid decision "
                + "to defer. This is a whole-stack transfer, not a request for an invented quantity. Java owns execution "
                + "and rejects expired or changed offers. Never invent items, identities, coordinates, prices or commands.");
        action.add("criteria", criteria);
        JsonObject questions = new JsonObject(); questions.add("action", action); root.add("questions", questions);
        return new GsonBuilder().serializeNulls().create().toJson(root);
    }

    String requestJson(VillagerChildApproachObservation o) {
        JsonObject root = new JsonObject(); root.addProperty("model", model);
        JsonObject state = new JsonObject();
        state.addProperty("schema", VILLAGER_CHILD_APPROACH_QUESTION_VERSION);
        state.addProperty("health_ratio", o.health() / o.maxHealth());
        state.addProperty("carried_carrots", o.carriedCarrots());
        state.addProperty("needed_carrots", o.needed());
        JsonArray candidates = new JsonArray();
        JsonObject criteria = new JsonObject();
        criteria.addProperty("IDLE", "Defer optional approach and leave the existing items untouched.");
        for (var candidate : o.candidates()) {
            JsonObject item = new JsonObject();
            item.addProperty("slot", candidate.slot());
            item.addProperty("item_id", candidate.itemId());
            item.addProperty("count", candidate.count());
            item.addProperty("distance", candidate.distance());
            candidates.add(item);
            criteria.addProperty(VillagerChildApproachObservation.actionForSlot(candidate.slot()).name(),
                    "Approach only the existing visible food object in candidate slot " + candidate.slot()
                            + ". Java rechecks this exact local offer and path. This grants navigation only, not pickup or transfer.");
        }
        state.add("candidates", candidates);
        JsonArray allowed = new JsonArray();
        for (Action candidate : EnumSet.copyOf(o.allowedActions())) allowed.add(candidate.name());
        state.add("allowed_actions", allowed); root.add("state", state);
        JsonObject action = new JsonObject(); action.addProperty("type", "choice");
        action.addProperty("instructions", "Choose one offered APPROACH_CHILD slot or IDLE using only this local report. "
                + "Consider health, carried food, need, stack counts and distances. Slots identify different existing "
                + "objects even when their item facts match. Choose a specific slot yourself; IDLE is a valid decision "
                + "to defer. This authorizes approach only, not pickup, inventory changes or transfer. After arrival, "
                + "a fresh observation and separate model choice are required for pickup. Java owns navigation and "
                + "rejects expired or changed offers. Never invent items, identities, coordinates, prices or commands.");
        action.add("criteria", criteria);
        JsonObject questions = new JsonObject(); questions.add("action", action); root.add("questions", questions);
        return new GsonBuilder().serializeNulls().create().toJson(root);
    }

    private JevChoiceAnswer parseChoice(byte[] bytes, Set<String> candidates) throws IOException {
        JsonObject root = responseRoot(bytes);
        // Provider-declared valid usage survives a rejected answer; no raw response is retained.
        long[] usage = validUsage(root);
        try {
            String actualModel = string(root.get("model"), "model-mismatch");
            if (!model.equals(actualModel)) throw protocol("model-mismatch");
            JsonObject answer = object(object(root.get("answers"), "response-shape").get("action"), "response-shape");
            return choiceAnswer(answer, candidates, actualModel, usage);
        } catch (JevFailure rejected) { throw usage == null ? rejected : rejected.withUsage(usage[0], usage[1]); }
    }
    private JevAmountDecision parseAmountChoice(byte[] bytes, Set<String> candidates) throws IOException {
        JsonObject root = responseRoot(bytes);
        long[] usage = validUsage(root);
        try {
            String actualModel = string(root.get("model"), "model-mismatch");
            if (!model.equals(actualModel)) throw protocol("model-mismatch");
            JsonObject answers = object(root.get("answers"), "response-shape");
            if (!answers.keySet().equals(Set.of("approval", "quantity"))) throw protocol("response-shape");
            JevChoiceAnswer approval = choiceAnswer(object(answers.get("approval"), "response-shape"),
                    Set.of("PROCEED", "WAIT"), actualModel, usage);
            JevChoiceAnswer quantity = choiceAnswer(object(answers.get("quantity"), "response-shape"),
                    candidates, actualModel, usage);
            return new JevAmountDecision(approval, quantity);
        } catch (JevFailure rejected) { throw usage == null ? rejected : rejected.withUsage(usage[0], usage[1]); }
    }
    private JevBusinessDecision parseBusinessChoice(byte[] bytes,Set<String> actionCandidates,
                                                   Map<String,Set<String>> quantityCandidates) throws IOException {
        JsonObject root=responseRoot(bytes);long[] usage=validUsage(root);
        try {
            String actualModel=string(root.get("model"),"model-mismatch");
            if(!model.equals(actualModel))throw protocol("model-mismatch");
            JsonObject answers=object(root.get("answers"),"response-shape");
            var expected=new HashSet<String>();expected.add("action");
            for(String operation:quantityCandidates.keySet())expected.add("amount_"+operation);
            if(!answers.keySet().equals(expected))throw protocol("response-shape");
            JevChoiceAnswer action=choiceAnswer(object(answers.get("action"),"response-shape"),actionCandidates,actualModel,usage);
            var quantities=new LinkedHashMap<String,JevChoiceAnswer>();
            for(var entry:quantityCandidates.entrySet())quantities.put(entry.getKey(),
                    choiceAnswer(object(answers.get("amount_"+entry.getKey()),"response-shape"),entry.getValue(),actualModel,usage));
            return new JevBusinessDecision(action,quantities);
        }catch(JevFailure rejected){throw usage==null?rejected:rejected.withUsage(usage[0],usage[1]);}
    }
    private static JsonObject responseRoot(byte[] bytes) throws IOException {
        JsonObject root;
        try {
            String text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
            JsonReader reader = new JsonReader(new StringReader(text)); reader.setLenient(false);
            root = readJson(reader, 0).getAsJsonObject();
            if (reader.peek() != JsonToken.END_DOCUMENT) throw protocol("invalid-json");
        } catch (IOException | RuntimeException ignored) { throw protocol("invalid-json"); }
        return root;
    }
    private static JevChoiceAnswer choiceAnswer(JsonObject answer, Set<String> candidates,
                                               String actualModel, long[] usage) {
            if (!"choice".equals(string(answer.get("type"), "choice-type"))) throw protocol("choice-type");
            String action = string(answer.get("choice"), "unoffered-choice");
            if (!candidates.contains(action)) throw protocol("unoffered-choice");
            double confidence = probability(answer.get("confidence"), "confidence");
            JsonObject values = object(answer.get("probabilities"), "probability-keys");
            if (!values.keySet().equals(candidates)) throw protocol("probability-keys");
            Map<String, Double> probabilities = new LinkedHashMap<>();
            for (String candidate : candidates) probabilities.put(candidate, probability(values.get(candidate), "probability-value"));
            double total = probabilities.values().stream().mapToDouble(Double::doubleValue).sum();
            // The live 63-option response totalled 0.99. Allow a small serialization drift;
            // preserve the provider's numbers and chosen action rather than manufacture a choice.
            if (Math.abs(total - 1) > 0.02 + 1e-12)
                throw new JevFailure("PROTOCOL", 0, false, "probability-total", null, null, total, values.size());
            if (usage == null) throw protocol("usage");
            return new JevChoiceAnswer(action, confidence, probabilities, actualModel, usage[0], usage[1]);
    }
    private static JevFailure protocol(String diagnostic) {
        return new JevFailure("PROTOCOL", 0, false, diagnostic, null, null, null, null);
    }
    private static JsonObject object(JsonElement value, String diagnostic) {
        if (value == null || !value.isJsonObject()) throw protocol(diagnostic);
        return value.getAsJsonObject();
    }
    private static long[] validUsage(JsonObject root) {
        try {
            var usage = object(root.get("usage"), "usage");
            return new long[]{tokens(usage.get("input_tokens")), tokens(usage.get("output_tokens"))};
        } catch (RuntimeException invalid) { return null; }
    }
    private static JsonElement readJson(JsonReader reader, int depth) throws IOException {
        if (depth > 16) throw failure("PROTOCOL", false);
        return switch (reader.peek()) {
            case BEGIN_OBJECT -> {
                JsonObject object = new JsonObject(); reader.beginObject();
                while (reader.hasNext()) {
                    String name = reader.nextName();
                    if (object.has(name)) throw failure("PROTOCOL", false);
                    object.add(name, readJson(reader, depth + 1));
                }
                reader.endObject(); yield object;
            }
            case BEGIN_ARRAY -> {
                JsonArray array = new JsonArray(); reader.beginArray();
                while (reader.hasNext()) array.add(readJson(reader, depth + 1));
                reader.endArray(); yield array;
            }
            case STRING -> new JsonPrimitive(reader.nextString());
            case NUMBER -> new JsonPrimitive(new java.math.BigDecimal(reader.nextString()));
            case BOOLEAN -> new JsonPrimitive(reader.nextBoolean());
            case NULL -> { reader.nextNull(); yield JsonNull.INSTANCE; }
            default -> throw failure("PROTOCOL", false);
        };
    }
    private static String string(JsonElement value, String diagnostic) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) throw protocol(diagnostic);
        return value.getAsString();
    }
    private static double probability(JsonElement value, String diagnostic) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) throw protocol(diagnostic);
        double number = value.getAsDouble();
        if (!Double.isFinite(number) || number < 0 || number > 1) throw protocol(diagnostic);
        return number;
    }
    private static long tokens(JsonElement value) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) throw failure("PROTOCOL", false);
        long number = value.getAsBigDecimal().longValueExact();
        if (number < 0) throw failure("PROTOCOL", false);
        return number;
    }
    private static JevFailure statusFailure(HttpResponse<byte[]> response) {
        int status = response.statusCode();
        String category = switch (status) { case 401, 403 -> "AUTH"; case 400, 404, 422 -> "CONFIG";
            case 429 -> "RATE_LIMIT"; case 529 -> "OVERLOADED"; default -> status >= 500 ? "SERVER" : "PROTOCOL"; };
        long retry = 0;
        String header = response.headers().firstValue("Retry-After").orElse("");
        try { retry = Math.multiplyExact(Long.parseLong(header), 1000); }
        catch (Exception ignored) {
            try { retry = Duration.between(Instant.now(), ZonedDateTime.parse(header, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant()).toMillis(); }
            catch (Exception alsoIgnored) { /* Missing or invalid header: coordinator applies its own backoff. */ }
        }
        JevFailure rejected = new JevFailure(category, retry, Set.of("RATE_LIMIT", "OVERLOADED", "SERVER").contains(category),
                "http-status", null, null, null, null);
        try {
            long[] usage = validUsage(responseRoot(response.body()));
            if (usage != null) return rejected.withUsage(usage[0], usage[1]);
        } catch (IOException | RuntimeException ignored) {
            // A non-200 status remains the reason for rejection even with an invalid body.
        }
        return rejected;
    }
    private static JevFailure classify(Throwable error) {
        while ((error instanceof CompletionException || error instanceof ExecutionException) && error.getCause() != null) error = error.getCause();
        if (error instanceof JevFailure known) return known;
        if (error instanceof HttpTimeoutException) return failure("TIMEOUT", true);
        if (error instanceof CancellationException) return failure("CANCELLED", false);
        return failure("NETWORK", true);
    }
    private static JevFailure failure(String category, boolean retryable) { return new JevFailure(category, 0, retryable); }
    @Override public void close() {
        if (!closed.compareAndSet(false, true)) return;
        for (CompletableFuture<?> future : active) future.completeExceptionally(failure("CANCELLED", false));
        client.shutdownNow(); timer.shutdownNow(); executor.shutdownNow();
    }

    private static final class LimitedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final CompletableFuture<byte[]> result = new CompletableFuture<>();
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private final java.util.function.IntConsumer completedBytes;
        private Flow.Subscription subscription;
        LimitedBody(java.util.function.IntConsumer completedBytes) { this.completedBytes = completedBytes; }
        @Override public CompletionStage<byte[]> getBody() { return result; }
        @Override public synchronized void onSubscribe(Flow.Subscription incoming) {
            if (subscription != null || result.isDone()) { incoming.cancel(); return; }
            subscription = incoming; incoming.request(1);
        }
        @Override public synchronized void onNext(List<ByteBuffer> items) {
            if (result.isDone()) return;
            for (ByteBuffer item : items) {
                if (item.remaining() > 65536 - bytes.size()) {
                    result.completeExceptionally(failure("OVERSIZE", false)); subscription.cancel(); return;
                }
                byte[] chunk = new byte[item.remaining()]; item.get(chunk); bytes.writeBytes(chunk);
            }
            subscription.request(1);
        }
        @Override public synchronized void onError(Throwable error) { result.completeExceptionally(classify(error)); }
        @Override public synchronized void onComplete() {
            if (result.isDone()) return;
            completedBytes.accept(bytes.size());
            result.complete(bytes.toByteArray());
        }
        synchronized void abort() {
            result.completeExceptionally(failure("CANCELLED", false));
            if (subscription != null) subscription.cancel();
        }
    }
}
