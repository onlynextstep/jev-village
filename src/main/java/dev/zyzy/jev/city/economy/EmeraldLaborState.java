package dev.zyzy.jev.city.economy;

import java.util.*;
import dev.zyzy.jev.city.CityRegistryState.City;
import dev.zyzy.jev.village.LaborSnapshot.SeedSource;
import net.minecraft.datafixer.DataFixTypes;
import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.PersistentState;

/** Finite current-save labor obligations; quantities are receipts, never spendable money. */
public final class EmeraldLaborState extends PersistentState {
    private static final String ID = "jev_emerald_labor_v1";
    private static final Type<EmeraldLaborState> TYPE = new Type<>(EmeraldLaborState::new,
            EmeraldLaborState::fromNbt, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);
    public static final int MAX_CONTRACTS = 64;
    public static final long OBSERVATION_TTL = 1200;
    public enum AssetKind { FIELD, TREASURY }
    /** A past local observation, never a live inventory, route or work authorization. */
    public record AssetObservation(UUID city, UUID chief, AssetKind kind, BlockPos site, BlockPos observer,
            long tick, String scope, String block, int cropAge, boolean farmland, UUID account,
            long emeralds, int carrots, long income, long expense) {
        public AssetObservation {
            if(city==null||chief==null||kind==null||site==null||observer==null||tick<0||tick>Long.MAX_VALUE-OBSERVATION_TTL
                    ||scope==null||scope.isEmpty()||scope.length()>16384||block==null||block.length()>128
                    ||cropAge< -1||cropAge>7||emeralds<0||carrots<0||carrots>1728||income<0||expense<0
                    ||kind==AssetKind.TREASURY&&account==null||kind==AssetKind.FIELD&&account!=null)
                throw new IllegalArgumentException("economy-invalid-asset-observation");
            site=site.toImmutable();observer=observer.toImmutable();
        }
        public boolean fresh(long now){return now>=tick&&now-tick<OBSERVATION_TTL;}
        /** Temporal eligibility only; caller still checks identity, latest facts and permissions. */
        public boolean canProposeAt(long now){return now>=tick;}
        public boolean matureCarrots(){return kind==AssetKind.FIELD&&block.equals("minecraft:carrots")&&cropAge==7&&farmland;}
        private AssetObservation withScope(String nextScope) {
            return new AssetObservation(city, chief, kind, site, observer, tick, nextScope,
                    block, cropAge, farmland, account, emeralds, carrots, income, expense);
        }
        public Map<String,Object> view(long now){
            var v=new LinkedHashMap<String,Object>();v.put("source","chief-visible-nearby-world");
            v.put("observedTick",tick);v.put("ageTicks",now>=tick?now-tick:null);v.put("position",position(site));
            v.put("observerPosition",position(observer));v.put("currentState","unknown");v.put("withinTimeWindow",fresh(now));
            v.put("seen",kind==AssetKind.FIELD?Map.of("block",block,"age",cropAge,"farmland",farmland)
                    :Map.of("emeralds",emeralds,"carrots",carrots));return Collections.unmodifiableMap(v);
        }
        public static Map<String,Integer> position(BlockPos p){return Map.of("x",p.getX(),"y",p.getY(),"z",p.getZ());}
    }
    private record AssetKey(UUID city,AssetKind kind,BlockPos site) { }
    private final LinkedHashMap<AssetKey,AssetObservation> observations=new LinkedHashMap<>();
    // Existing registry revision is only a boot-local invalidation hint, never saved/reconstructed authority.
    private final Map<UUID,Long> observationRevisions=new HashMap<>();
    public List<AssetObservation> observations(){return List.copyOf(observations.values());}
    public AssetObservation observation(UUID city,AssetKind kind,BlockPos site){return observations.get(new AssetKey(city,kind,site));}
    /** Only the server's actual sight capture calls this; reads never renew a fact. */
    public void remember(AssetObservation o){
        var key=new AssetKey(o.city(),o.kind(),o.site());var old=observations.get(key);
        if(old!=null&&old.tick()>=o.tick())return;
        if(old==null&&(observations.keySet().stream().map(AssetKey::city).distinct().count()>=16
                &&observations.keySet().stream().noneMatch(k->k.city().equals(o.city()))
                ||observations.keySet().stream().filter(k->k.city().equals(o.city())&&k.kind()==o.kind()).count()
                    >=(o.kind()==AssetKind.FIELD?32:8)))return;
        observations.put(key,o);markDirty();
    }
    public void forgetObservation(UUID city,AssetKind kind,BlockPos site){
        if(observations.remove(new AssetKey(city,kind,site))!=null)markDirty();
    }
    static String assetObservationScope(City city) {
        return scope(city, "asset-sight-v2");
    }

    /** Existing announcement authority remains bound to the full original charter and roster. */
    static String noticeScope(City city) {
        return scope(city, city.residents().entrySet().stream().sorted(Map.Entry.comparingByKey()).toList().toString());
    }

    private static String scope(City city, String membership) {
        return city.center()+":"+city.radius()+":"+city.foodEnabled()+":"+city.leader()+":"+membership+":"
                +city.barrels().stream().sorted(Comparator.comparingLong(BlockPos::asLong)).toList()+":"
                +city.carrotPlots().stream().sorted(Comparator.comparingLong(BlockPos::asLong)).toList()+":"+city.exclusions();
    }

    String retainAssetObservationScope(City city, long registryRevision) {
        String scope = assetObservationScope(city);
        var previous = observationRevisions.put(city.id(), registryRevision);
        // Registry revisions start at zero each boot. A first nonzero revision already records a change.
        boolean revisionChanged = previous == null ? registryRevision != 0 : previous != registryRevision;
        String legacyScope = previous == null && !revisionChanged ? noticeScope(city) : null;
        boolean changed = false;
        for (var entries = observations.entrySet().iterator(); entries.hasNext();) {
            var entry = entries.next();
            var observation = entry.getValue();
            if (!observation.city().equals(city.id())) continue;
            if (revisionChanged || !observation.chief().equals(city.leader())) {
                entries.remove();
            } else if (observation.scope().equals(scope)) {
                continue;
            } else if (observation.scope().equals(legacyScope)) {
                entry.setValue(observation.withScope(scope));
            } else {
                entries.remove();
            }
            changed = true;
        }
        if (changed) markDirty();
        return scope;
    }
    public enum Stage { OFFERED, HARVESTING, DELIVERY, OWED, PAID, DECLINED, CANCELLED }
    public record Contract(UUID id, UUID city, UUID chief, UUID worker, UUID treasury, UUID wallet,
            BlockPos crop, BlockPos store, int wage, long created, Stage stage,
            int produced, int delivered, String outcome, SeedSource seedSource) {
        public Contract(UUID id,UUID city,UUID chief,UUID worker,UUID treasury,UUID wallet,BlockPos crop,BlockPos store,
                int wage,long created,Stage stage,int produced,int delivered,String outcome){
            this(id,city,chief,worker,treasury,wallet,crop,store,wage,created,stage,produced,delivered,outcome,SeedSource.PRIVATE_SEED);
        }
        public Contract {
            if (id == null || city == null || chief == null || worker == null || treasury == null || wallet == null
                    || crop == null || store == null || wage < 1 || wage > 64 || created < 0 || stage == null
                    || produced < 0 || produced > 64 || delivered < 0 || delivered > Math.max(0, produced - 1)
                    || seedSource==null || outcome == null || !outcome.matches("[a-z-]{1,64}"))
                throw new IllegalArgumentException("economy-invalid-labor-contract");
            if (stage==Stage.DELIVERY&&produced<=1 || (stage == Stage.OWED || stage == Stage.PAID) && produced < (seedSource==SeedSource.HARVEST_YIELD?1:2)
                    || (stage == Stage.OWED || stage == Stage.PAID) && delivered != produced - 1)
                throw new IllegalArgumentException("economy-labor-unearned-wage");
            crop = crop.toImmutable(); store = store.toImmutable();
        }
        public int netProduced() { return Math.max(0, produced - 1); }
        public int remaining() { return netProduced() - delivered; }
        public boolean terminal() { return stage == Stage.PAID || stage == Stage.DECLINED || stage == Stage.CANCELLED; }
        public Contract phase(Stage next, int harvest, int stored, String reason) {
            return new Contract(id, city, chief, worker, treasury, wallet, crop, store, wage, created,
                    next, harvest, stored, outcome.startsWith("admin-")&&!reason.startsWith("admin-")?"admin-"+reason:reason,seedSource);
        }
        public Map<String,Object> view() {
            var result = new LinkedHashMap<String,Object>();
            result.put("id", id.toString()); result.put("city", city.toString()); result.put("worker", worker.toString());
            result.put("stage", stage.name()); result.put("wage", wage); result.put("grossHarvest", produced);
            result.put("createdTick", created);result.put("seedSource",seedSource.name());
            result.put("plantingConsumed", produced > 0 ? 1 : 0); result.put("netNewCarrots", netProduced());
            result.put("delivered", delivered); result.put("outcome", outcome);
            if(outcome.startsWith("admin-")){result.put("decisionProvider","admin-test");result.put("economicReceipt",false);}
            return result;
        }
    }
    private final Set<UUID> enabled = new HashSet<>();
    private final Map<UUID,Long> next = new HashMap<>();
    private final LinkedHashMap<UUID,Contract> contracts = new LinkedHashMap<>();
    private final LinkedHashMap<UUID,PublicLaborNotice> notices=new LinkedHashMap<>();
    private record NoticeOrigin(UUID notice,long version) { }
    private final Map<UUID,NoticeOrigin> noticeContracts=new HashMap<>();
    private final List<PublicLaborNotice.Receipt> noticeReceipts=new ArrayList<>();
    public PublicLaborNotice notice(UUID city){return notices.get(city);}
    public boolean noticeContract(UUID contract){return noticeContracts.containsKey(contract);}
    public void publishNotice(PublicLaborNotice next,PublicLaborNotice expected){
        if(!enabled(next.city())||!Objects.equals(notices.get(next.city()),expected)
                ||next.status()!=PublicLaborNotice.Status.OPEN||next.version()!=(expected==null?1:Math.addExact(expected.version(),1)))
            throw new IllegalStateException("economy-public-notice-changed");
        if(expected==null&&notices.size()>=dev.zyzy.jev.city.CityRegistryState.MAX_CITIES)throw new IllegalStateException("economy-public-notice-capacity");
        notices.put(next.city(),next);recordNoticeReceipt(new PublicLaborNotice.Receipt(next.city(),next.chief(),null,next.id(),next.version(),next.publishedTick(),expected!=null&&expected.status()==PublicLaborNotice.Status.OPEN?"REPLACE":"PUBLISH","POSTED"));markDirty();
    }
    public void finishNotice(PublicLaborNotice expected,PublicLaborNotice.Status status,long now){
        if(!Objects.equals(notices.get(expected.city()),expected))throw new IllegalStateException("economy-public-notice-changed");
        notices.put(expected.city(),expected.finish(status));recordNoticeReceipt(new PublicLaborNotice.Receipt(expected.city(),expected.chief(),null,expected.id(),expected.version(),now,
                status==PublicLaborNotice.Status.EXPIRED?"EXPIRE":status==PublicLaborNotice.Status.WITHDRAWN?"WITHDRAW":"INVALIDATE",status.name()));markDirty();
    }
    /** Exact accepted terms and a unique current posting; the caller supplies live world legality. */
    public void claimNotice(PublicLaborNotice expected,Contract contract,long now){
        if(!enabled(expected.city())||!Objects.equals(notices.get(expected.city()),expected)||!expected.open(now)||cityBusy(expected.city()))
            throw new IllegalStateException("economy-public-notice-unavailable");
        if(!contract.city().equals(expected.city())||!contract.chief().equals(expected.chief())||!contract.treasury().equals(expected.treasury())
                ||!contract.crop().equals(expected.crop())||!contract.store().equals(expected.store())||contract.wage()!=expected.wage()
                ||contract.seedSource()!=expected.seedSource()||contract.stage()!=Stage.OFFERED||contract.created()!=now||contract.produced()!=0||contract.delivered()!=0)
            throw new IllegalArgumentException("economy-public-notice-terms-changed");
        put(contract);noticeContracts.put(contract.id(),new NoticeOrigin(expected.id(),expected.version()));
        notices.put(expected.city(),expected.finish(PublicLaborNotice.Status.CLAIMED));
        recordNoticeReceipt(new PublicLaborNotice.Receipt(expected.city(),expected.chief(),contract.worker(),expected.id(),expected.version(),now,"APPLY","CLAIMED"));markDirty();
    }
    public void recordNoticeReceipt(PublicLaborNotice.Receipt receipt){
        var own=noticeReceipts.stream().filter(r->r.city().equals(receipt.city())).toList();
        if(own.size()>=64)noticeReceipts.remove(own.getFirst());
        if(own.isEmpty()&&noticeReceipts.stream().map(PublicLaborNotice.Receipt::city).distinct().count()>=dev.zyzy.jev.city.CityRegistryState.MAX_CITIES){
            var oldestCity=noticeReceipts.getFirst().city();noticeReceipts.removeIf(r->r.city().equals(oldestCity));
        }
        noticeReceipts.add(receipt);markDirty();
    }
    public List<Map<String,Object>> recentNoticeReceipts(UUID city,UUID chief,UUID worker,long now){
        var own=noticeReceipts.stream().filter(r->r.city().equals(city)&&r.chief().equals(chief)&&r.tick()<=now
                &&(worker==null?!r.action().equals("WAIT")&&!r.action().equals("READ"):worker.equals(r.worker()))).toList();
        return own.stream().skip(Math.max(0,own.size()-(worker==null?8:4))).map(PublicLaborNotice.Receipt::view).toList();
    }
    /** Terminal ordinary-save food receipts only; never an in-flight grant permission. */
    public record FoodGrant(UUID id,UUID city,UUID chief,UUID recipient,int carrots,long tick,String outcome) {
        public FoodGrant {
            if(id==null||city==null||chief==null||recipient==null||carrots<1||carrots>64||tick<0
                    ||!Set.of("DELIVERED","DECLINED","WAIT","CANCELLED").contains(outcome))throw new IllegalArgumentException("economy-invalid-food-grant");
        }
        public Map<String,Object> view(){return Map.of("id",id.toString(),"city",city.toString(),"chief",chief.toString(),
                "recipient",recipient.toString(),"carrots",carrots,"tick",tick,"outcome",outcome,"operation","GRANT",
                "movedCarrots",outcome.equals("DELIVERED")?carrots:0);}
        public Map<String,Object> publicView(){return Map.of("id",id.toString(),"resident",dev.zyzy.jev.city.CityFoodWorkFeedback.residentAlias(city,recipient),
                "carrots",carrots,"tick",tick,"outcome",outcome,"operation","GRANT");}
    }
    private final LinkedHashMap<UUID,FoodGrant> grants=new LinkedHashMap<>();
    public FoodGrant grant(UUID id){return grants.get(id);}
    public List<FoodGrant> grants(UUID city){return grants.values().stream().filter(g->g.city().equals(city)).toList();}
    public void recordGrant(FoodGrant grant){
        var previous=grants.get(grant.id());if(previous!=null){if(!previous.equals(grant))throw new IllegalArgumentException("economy-grant-id-conflict");return;}
        if(grants.size()>=64)grants.remove(grants.keySet().iterator().next());grants.put(grant.id(),grant);
        if(grant.outcome().equals("DELIVERED"))observations.values().removeIf(o->o.city().equals(grant.city())&&o.kind()==AssetKind.TREASURY);
        markDirty();
    }
    /** Publicly expressed intent and public observation only; never private deliberation or permission. */
    public record PublicRequest(UUID id,UUID city,UUID resident,String kind,long tick,String response,long responseTick,
                                int carrots,int price,String result,long mealTick) {
        public PublicRequest(UUID id,UUID city,UUID resident,String kind,long tick,String response,long responseTick) {
            this(id,city,resident,kind,tick,response,responseTick,0,0,"unknown",-1);
        }
        boolean open() {
            return mealTick<0 && "ASK_PUBLIC".equals(kind) && !Set.of("TRADED","GRANTED","ATE").contains(response);
        }
        public PublicRequest {
            if(id==null||city==null||resident==null||!Set.of("ASK_PUBLIC","SEEK_WORK").contains(kind)
                    ||tick<0||!Set.of("UNOBSERVED","WAIT","PLANNED","QUOTED","GRANT_OFFER","DECLINED","FAILED","TRADED","GRANTED","ATE").contains(response)
                    ||carrots<0||carrots>64||price<0||price>128||result==null||!result.matches("[a-z-]{1,64}")
                    ||responseTick< -1||responseTick>=0&&responseTick<tick||mealTick< -1||mealTick>=0&&mealTick<tick)
                throw new IllegalArgumentException("economy-public-food-request");
        }
        public Map<String,Object> publicView(){
            var view=new LinkedHashMap<String,Object>();
            view.put("id",id.toString());
            view.put("resident",dev.zyzy.jev.city.CityFoodWorkFeedback.residentAlias(city,resident));
            view.put("kind",kind);view.put("tick",tick);view.put("response",response);view.put("responseTick",responseTick);
            if(mealTick>=0)view.put("mealTick",mealTick);
            return Collections.unmodifiableMap(view);
        }
    }
    /** The chief's own valid proposal stopped before a contract or worker question existed. */
    public record UndeliveredProposal(UUID id,UUID city,UUID chief,UUID worker,SeedSource seedSource,
                                      int wage,long captureTick,long resultTick) {
        public UndeliveredProposal {
            if(id==null||city==null||chief==null||worker==null||seedSource==null||wage<1||wage>64
                    ||captureTick<0||resultTick<captureTick)
                throw new IllegalArgumentException("economy-invalid-undelivered-proposal");
        }
        public Map<String,Object> view(){
            var row=new LinkedHashMap<String,Object>();row.put("localResultId",id.toString());
            row.put("resident",dev.zyzy.jev.city.CityFoodWorkFeedback.residentAlias(city,worker));
            row.put("action",seedSource==SeedSource.HARVEST_YIELD?"OFFER_YIELD":"OFFER");
            row.put("seedSource",seedSource.name());row.put("wage",wage);row.put("captureTick",captureTick);row.put("resultTick",resultTick);
            row.put("result","NOT_DELIVERED");row.put("reason","proposal-conditions-changed");row.put("workerReply","not-requested");
            row.put("contractCreated",false);row.put("workPerformed",0);row.put("deliveredCarrots",0);row.put("paidEmeralds",0);
            return Collections.unmodifiableMap(row);
        }
    }
    private final LinkedHashMap<UUID,UndeliveredProposal> undeliveredProposals=new LinkedHashMap<>();
    public void recordUndeliveredProposal(UndeliveredProposal result){
        var previous=undeliveredProposals.get(result.id());
        if(previous!=null){if(!previous.equals(result))throw new IllegalArgumentException("economy-undelivered-proposal-id-conflict");return;}
        var cityRows=undeliveredProposals.values().stream().filter(r->r.city().equals(result.city())).toList();
        if(cityRows.isEmpty()&&undeliveredProposals.values().stream().map(UndeliveredProposal::city).distinct().count()>=dev.zyzy.jev.city.CityRegistryState.MAX_CITIES){
            var oldestCity=undeliveredProposals.values().iterator().next().city();
            undeliveredProposals.values().removeIf(r->r.city().equals(oldestCity));
        }
        if(cityRows.size()>=8)undeliveredProposals.remove(cityRows.getFirst().id());
        undeliveredProposals.put(result.id(),result);markDirty();
    }
    /** A bounded personal history, never current eligibility, a contract or worker refusal. */
    public List<Map<String,Object>> recentUndeliveredProposals(UUID city,UUID chief,long now){
        return undeliveredProposals.values().stream().filter(r->r.city().equals(city)&&r.chief().equals(chief)&&r.resultTick()<=now)
                .map(UndeliveredProposal::view).toList();
    }
    private final LinkedHashMap<UUID,PublicRequest> requests=new LinkedHashMap<>();
    public PublicRequest publicRequest(UUID id){return requests.get(id);}
    public List<PublicRequest> publicRequests(UUID city){return requests.values().stream().filter(r->r.city().equals(city)).toList();}
    /** One ordinary input-window position per city, never an eligibility or model permit. */
    private final Map<UUID,UUID> candidateStarts=new HashMap<>();
    public List<UUID> candidateOrder(UUID city,List<UUID> registeredOwners){
        var owners=List.copyOf(registeredOwners);if(owners.isEmpty())return owners;
        var cursor=candidateStarts.get(city);int start=cursor==null?-1:owners.indexOf(cursor);if(start<0)start=0;
        var ordered=new ArrayList<UUID>(owners.size());ordered.addAll(owners.subList(start,owners.size()));ordered.addAll(owners.subList(0,start));
        return List.copyOf(ordered);
    }
    /** This records a reserved snapshot, not an actual HTTP send or the model seeing it. */
    public void candidateWindowReserved(UUID city,List<UUID> capturedOrder){
        if(capturedOrder.isEmpty())return;
        candidateStart(city,capturedOrder.get(8%capturedOrder.size()));
    }
    private void candidateStart(UUID city,UUID owner){
        if(city==null||owner==null||candidateStarts.size()>=dev.zyzy.jev.city.CityRegistryState.MAX_CITIES&&!candidateStarts.containsKey(city))
            throw new IllegalArgumentException("economy-public-candidate-capacity");
        candidateStarts.put(city,owner);markDirty();
    }
    /** Past actual expressions are not current visibility, job eligibility or consent. */
    public List<PublicRequest> latestRequests(UUID city,List<UUID> orderedOwners){
        var latest=latestRequestsByResident(city);
        var selected=new ArrayList<PublicRequest>();for(var owner:orderedOwners){var request=latest.get(owner);if(request!=null)selected.add(request);if(selected.size()==8)break;}
        return List.copyOf(selected);
    }
    /** A new actual expression may be beyond this wire page; old superseded IDs are not new facts. */
    public boolean hasUncapturedLatestRequest(UUID city,List<UUID> orderedOwners,Set<UUID> uncaptured){
        var latest=latestRequestsByResident(city);
        return orderedOwners.stream().map(latest::get).filter(Objects::nonNull).anyMatch(r->uncaptured.contains(r.id()));
    }
    private Map<UUID,PublicRequest> latestRequestsByResident(UUID city){
        var latest=new HashMap<UUID,PublicRequest>();for(var request:publicRequests(city))latest.put(request.resident(),request);return latest;
    }
    static UUID capturedAsk(List<PublicRequest> window, UUID owner,long now) {
        return window.stream().filter(r->r.resident().equals(owner)&&r.open()&&r.tick()<=now&&r.responseTick()<=now
                && now-r.tick()<dev.zyzy.jev.city.ResidentFoodState.DAY_TICKS)
                .map(PublicRequest::id).findFirst().orElse(null);
    }
    private Map<UUID,PublicRequest> foodByResident(UUID city) {
        var latest=new LinkedHashMap<UUID,PublicRequest>();
        for(var request:publicRequests(city))
            if(request.kind().equals("ASK_PUBLIC"))latest.put(request.resident(),request);
        return latest;
    }

    /** Only this resident's latest actual expression. No inferred consent or permission on reload. */
    public PublicRequest foodRequest(UUID city,UUID owner,long now) {
        var request=foodByResident(city).get(owner);
        return request!=null && request.kind().equals("ASK_PUBLIC") && request.tick()<=now
                && request.responseTick()<=now && request.mealTick()<=now && now-request.tick()<dev.zyzy.jev.city.ResidentFoodState.DAY_TICKS ? request:null;
    }

    public boolean foodOutcome(UUID id,UUID city,UUID owner,long now,String stage,int carrots,int price,String result) {
        if(id==null)return false;
        var r=foodRequest(city,owner,now);
        if(r==null||!id.equals(r.id())||r.mealTick()>=0||"ATE".equals(r.response())||!r.open()&&!"ATE".equals(stage))return false;
        // A later meal does not identify the source of the food. Keep the independent trade/grant receipt.
        if("ATE".equals(stage))requests.put(id,new PublicRequest(id,city,owner,r.kind(),r.tick(),
                r.response(),r.responseTick(),r.carrots(),r.price(),r.result(),now));
        else requests.put(id,new PublicRequest(id,city,owner,r.kind(),r.tick(),stage,now,carrots,price,result,-1));
        markDirty();
        return true;
    }

    private List<PublicRequest> currentFood(UUID city,long now) {
        return foodByResident(city).values().stream()
                .filter(r->"ASK_PUBLIC".equals(r.kind()) && r.tick()<=now && r.responseTick()<=now
                        && now-r.tick()<dev.zyzy.jev.city.ResidentFoodState.DAY_TICKS)
                .map(r->r.mealTick()>now?new PublicRequest(r.id(),r.city(),r.resident(),r.kind(),r.tick(),
                        r.response(),r.responseTick(),r.carrots(),r.price(),r.result(),-1):r)
                .sorted(Comparator.comparingLong((PublicRequest r)->Math.max(r.mealTick(),Math.max(r.tick(),r.responseTick()))).reversed()
                        .thenComparing(PublicRequest::id)).toList();
    }

    /** Pin only the two pages actually shown, including food requests followed by a separate job inquiry. */
    List<PublicRequest> capturedPage(UUID city,List<PublicRequest> requests,long now) {
        return java.util.stream.Stream.concat(requests.stream(),currentFood(city,now).stream().limit(4))
                .distinct().toList();
    }

    /** Public history for one game day. Never sends private balances or infers a missing food report. */
    public Map<String,Object> foodAccess(UUID city,long now,int deferred,dev.zyzy.jev.city.CityFoodDemand demand) {
        var current=currentFood(city,now);
        var view=new LinkedHashMap<String,Object>();
        view.put("activeFoodRequests",(int)current.stream().filter(PublicRequest::open).count());
        view.put("deferredResidents",deferred);
        view.put("recent",current.stream().limit(4).map(r->Map.of(
                "resident",dev.zyzy.jev.city.CityFoodWorkFeedback.residentAlias(city,r.resident()),
                "askedAt",r.tick(),"tick",Math.max(r.tick(),r.responseTick()),
                "stage",r.response().equals("UNOBSERVED")?"ASKED":r.response(),
                "carrots",r.carrots(),"price",r.price(),"result",r.result(),"mealTick",r.mealTick())).toList());
        if(demand!=null&&demand.complete()){
            view.put("adultsPerDay",demand.adultResidents());
            view.put("publicMeals",demand.publicFoodPortions());
            if(demand.minimumUncoveredMeals()!=null)view.put("uncoveredToday",demand.minimumUncoveredMeals());
        }
        return Collections.unmodifiableMap(view);
    }

    public PublicRequest express(UUID city,UUID resident,String kind,long tick){
        if(!enabled(city))throw new IllegalArgumentException("economy-public-request-disabled");
        var request=new PublicRequest(UUID.randomUUID(),city,resident,kind,tick,"UNOBSERVED",-1);
        var history=publicRequests(city);if(history.size()>=64){
            record Interest(UUID resident,String kind) { }
            var newest=new HashMap<Interest,UUID>();
            for(var previous:history)newest.put(new Interest(previous.resident(),previous.kind()),previous.id());
            newest.put(new Interest(resident,kind),request.id());
            var oldestDuplicate=history.stream().filter(r->!r.id().equals(newest.get(new Interest(r.resident(),r.kind()))))
                    .findFirst().orElseGet(()->history.stream().filter(r->!r.open()).findFirst().orElse(history.getFirst()));
            requests.remove(oldestDuplicate.id());
        }
        requests.put(request.id(),request);reviewAfterSettlement(city,tick);markDirty();return request;
    }
    public void observedRequests(List<UUID> ids,String response,long tick){
        for(var id:ids){var r=requests.get(id);if(r!=null&&r.mealTick()<0&&r.responseTick()<0&&!(r.kind().equals("ASK_PUBLIC")&&response.equals("PLANNED")))
            requests.put(id,new PublicRequest(r.id(),r.city(),r.resident(),r.kind(),r.tick(),response,tick));}
        markDirty();
    }
    public static EmeraldLaborState lookup(ServerWorld world) { return world.getPersistentStateManager().get(TYPE, ID); }
    public static EmeraldLaborState get(ServerWorld world) { return world.getPersistentStateManager().getOrCreate(TYPE, ID); }
    public boolean enabled(UUID city) { return enabled.contains(city); }
    public boolean anyEnabled() { return !enabled.isEmpty(); }
    public void enable(UUID city, boolean on) {
        if (on && !enabled.contains(city) && enabled.size() >= dev.zyzy.jev.city.CityRegistryState.MAX_CITIES)
            throw new IllegalStateException("economy-city-capacity");
        if (on) enabled.add(city); else enabled.remove(city); markDirty();
    }
    public long next(UUID city) { return next.getOrDefault(city, 0L); }
    public void defer(UUID city, long tick) {
        if (tick < 0 || next.size() >= dev.zyzy.jev.city.CityRegistryState.MAX_CITIES && !next.containsKey(city))
            throw new IllegalArgumentException("economy-labor-cooldown-capacity");
        next.put(city, tick); markDirty();
    }
    public enum FoodTrigger {
        ARRIVED(20), UNAVAILABLE(100), DEFERRED(80), OUTSTANDING(600);
        final long delay;
        FoodTrigger(long delay){this.delay=delay;}
    }
    /** Bring forward the next fresh question. No permit, automatic retry of an action or transfer. */
    public void reviewFood(UUID city,long tick,FoodTrigger cause) {
        if(enabled(city))defer(city,Math.min(next(city),Math.addExact(tick,cause.delay)));
    }

    /** A real settlement or voluntarily expressed request opens observation, never an order. */
    public void reviewAfterSettlement(UUID city,long tick) {
        if(tick<0)throw new IllegalArgumentException("economy-labor-review-tick");
        if(enabled(city))defer(city,Math.min(next(city),Math.addExact(tick,20)));
    }
    /** A worker reply ends only this offer. The next planning turn may choose entirely different terms. */
    void finishUnservedWork(Contract offer,String outcome,long now) {
        if(offer==null||offer.stage()!=Stage.OFFERED||!offer.equals(contract(offer.id())))return;
        put(offer.phase(Stage.DECLINED,0,0,outcome));
        reviewFood(offer.city(),now,FoodTrigger.OUTSTANDING);
    }
    public Contract contract(UUID id) { return contracts.get(id); }
    public List<Contract> contracts() { return List.copyOf(contracts.values()); }
    /** Actual unpaid public work only; this observation neither pays nor creates spendable credit. */
    public Map<String,Object> ownEarnedWages(UUID city,UUID worker) {
        var owed=contracts.values().stream().filter(c->c.city().equals(city)&&c.worker().equals(worker)&&c.stage()==Stage.OWED).toList();
        var view=new LinkedHashMap<String,Object>();view.put("totalEmeralds",owed.stream().mapToLong(Contract::wage).sum());
        view.put("contractCount",owed.size());view.put("spendable",false);
        view.put("meaning","Earned public wages awaiting actual payment under the original conditions; not cash, not settled income, not spendable, and no permission to move or collect.");
        view.put("records",owed.stream().skip(Math.max(0,owed.size()-8)).map(EmeraldLaborState::ownLaborRecord).toList());
        return Collections.unmodifiableMap(view);
    }
    public List<Map<String,Object>> recentOwnLabor(UUID city,UUID worker) {
        var own=contracts.values().stream().filter(c->c.city().equals(city)&&c.worker().equals(worker)&&(c.terminal()||c.stage()==Stage.OWED)).toList();
        return own.stream().skip(Math.max(0,own.size()-8)).map(EmeraldLaborState::ownLaborRecord).toList();
    }
    private static Map<String,Object> ownLaborRecord(Contract c) {
        var row=new LinkedHashMap<String,Object>();row.put("contract",c.id().toString());row.put("wage",c.wage());row.put("stage",c.stage().name());
        row.put("grossHarvest",c.produced());row.put("plantingConsumed",c.produced()>0?1:0);row.put("netNewCarrots",c.netProduced());
        row.put("delivered",c.delivered());row.put("outcome",c.outcome());row.put("seedSource",c.seedSource().name());
        row.put("completionTick",null);return Collections.unmodifiableMap(row);
    }
    /** Existing in-transit obligations protect physical default cargo, not a second inventory. */
    public int publicCargo(UUID city, UUID worker) {
        return contracts.values().stream().filter(c->c.city().equals(city)&&c.worker().equals(worker)
                &&c.stage()==Stage.DELIVERY).mapToInt(Contract::remaining).sum();
    }
    public static int publicCargo(ServerWorld world,UUID city,UUID worker) {
        var state=lookup(world);return (state==null?0:state.publicCargo(city,worker))
                + EmeraldEnterpriseProduction.cargo(world,worker);
    }
    public boolean cityBusy(UUID city) { return contracts.values().stream().anyMatch(c -> c.city().equals(city)
            && (c.stage()==Stage.OFFERED || c.stage()==Stage.HARVESTING || c.stage()==Stage.DELIVERY)); }
    public void put(Contract contract) {
        if (!contracts.containsKey(contract.id()) && contracts.size() >= MAX_CONTRACTS) {
            var oldest = contracts.values().stream().filter(Contract::terminal).findFirst().orElse(null);
            if (oldest == null) throw new IllegalStateException("economy-labor-contract-capacity");
            contracts.remove(oldest.id());
            noticeContracts.remove(oldest.id());
        }
        contracts.put(contract.id(), contract); markDirty();
    }
    /** The controller's transient route cannot be replayed as proof after loading. */
    public void resumed() {
        for(var r:List.copyOf(requests.values())){
            if(!r.open()||!("QUOTED".equals(r.response())||"GRANT_OFFER".equals(r.response())))continue;
            requests.put(r.id(),new PublicRequest(r.id(),r.city(),r.resident(),r.kind(),r.tick(),
                    "FAILED",r.responseTick(),r.carrots(),r.price(),"interrupted",-1));
            markDirty();
        }
        for (var c : contracts()) if (c.stage() == Stage.OFFERED || c.stage() == Stage.HARVESTING)
            put(c.phase(Stage.CANCELLED, c.produced(), c.delivered(), "interrupted"));
    }
    static EmeraldLaborState fromNbt(NbtCompound n, RegistryWrapper.WrapperLookup ignored) {
        if (n.getInt("schema") != 1) throw new IllegalArgumentException("economy-labor-schema");
        var state = new EmeraldLaborState();
        var cities = n.getList("cities", NbtElement.INT_ARRAY_TYPE);
        var due = n.getList("next", NbtElement.COMPOUND_TYPE);
        var rows = n.getList("contracts", NbtElement.COMPOUND_TYPE);
        if (cities.size() > dev.zyzy.jev.city.CityRegistryState.MAX_CITIES
                || due.size() > dev.zyzy.jev.city.CityRegistryState.MAX_CITIES || rows.size() > MAX_CONTRACTS)
            throw new IllegalArgumentException("economy-labor-capacity");
        for (var city : cities) state.enabled.add(NbtHelper.toUuid(city));
        for (var entry : due) { var row = (NbtCompound)entry; state.defer(row.getUuid("city"), row.getLong("tick")); }
        for (var entry : rows) {
            var r = (NbtCompound)entry;
            var c = new Contract(r.getUuid("id"), r.getUuid("city"), r.getUuid("chief"), r.getUuid("worker"),
                    r.getUuid("treasury"), r.getUuid("wallet"), BlockPos.fromLong(r.getLong("crop")),
                    BlockPos.fromLong(r.getLong("store")), r.getInt("wage"), r.getLong("created"),
                    Stage.valueOf(r.getString("stage")), r.getInt("produced"), r.getInt("delivered"), r.getString("outcome"),
                    r.contains("seedSource")?SeedSource.valueOf(r.getString("seedSource")):SeedSource.PRIVATE_SEED);
            if (state.contracts.putIfAbsent(c.id(), c) != null) throw new IllegalArgumentException("economy-labor-duplicate");
        }
        var publicRows=n.getList("publicRequests",NbtElement.COMPOUND_TYPE);
        if(publicRows.size()>dev.zyzy.jev.city.CityRegistryState.MAX_CITIES*64)throw new IllegalArgumentException("economy-public-request-capacity");
        for(var entry:publicRows){var r=(NbtCompound)entry;
            var request=new PublicRequest(r.getUuid("id"),r.getUuid("city"),r.getUuid("resident"),r.getString("kind"),
                    r.getLong("tick"),r.getString("response"),r.getLong("responseTick"),
                    r.getInt("carrots"),r.getInt("price"),r.contains("result")?r.getString("result"):"unknown",r.contains("mealTick")?r.getLong("mealTick"):-1);
            if(state.requests.putIfAbsent(request.id(),request)!=null||state.publicRequests(request.city()).size()>64)
                throw new IllegalArgumentException("economy-public-request-capacity");
        }
        var starts=n.getList("candidateStarts",NbtElement.COMPOUND_TYPE);
        if(starts.size()>dev.zyzy.jev.city.CityRegistryState.MAX_CITIES)throw new IllegalArgumentException("economy-public-candidate-capacity");
        for(var entry:starts){var row=(NbtCompound)entry;var city=row.getUuid("city");if(state.candidateStarts.containsKey(city))throw new IllegalArgumentException("economy-public-candidate-duplicate");state.candidateStart(city,row.getUuid("owner"));}
        var grantRows=n.getList("foodGrants",NbtElement.COMPOUND_TYPE);
        if(grantRows.size()>64)throw new IllegalArgumentException("economy-food-grant-capacity");
        for(var entry:grantRows){var r=(NbtCompound)entry;var g=new FoodGrant(r.getUuid("id"),r.getUuid("city"),r.getUuid("chief"),
                r.getUuid("recipient"),r.getInt("carrots"),r.getLong("tick"),r.getString("outcome"));
            if(state.grants.putIfAbsent(g.id(),g)!=null)throw new IllegalArgumentException("economy-grant-id-conflict");}
        // Optional observation damage means unknown; it must not erase otherwise valid obligations.
        var seen=n.getList("assetObservations",NbtElement.COMPOUND_TYPE);
        if(seen.size()<=16*40)for(var element:seen){
            try{
                var r=(NbtCompound)element;
                if(!r.containsUuid("city")||!r.containsUuid("chief"))throw new IllegalArgumentException("economy-invalid-asset-observation");
                for(var key:List.of("kind","scope","block"))if(!r.contains(key,NbtElement.STRING_TYPE))throw new IllegalArgumentException("economy-invalid-asset-observation");
                for(var key:List.of("site","observer","tick","emeralds","income","expense"))if(!r.contains(key,NbtElement.LONG_TYPE))throw new IllegalArgumentException("economy-invalid-asset-observation");
                if(!r.contains("age",NbtElement.INT_TYPE)||!r.contains("carrots",NbtElement.INT_TYPE)||!r.contains("farmland",NbtElement.BYTE_TYPE))
                    throw new IllegalArgumentException("economy-invalid-asset-observation");
                var o=new AssetObservation(r.getUuid("city"),r.getUuid("chief"),AssetKind.valueOf(r.getString("kind")),
                        BlockPos.fromLong(r.getLong("site")),BlockPos.fromLong(r.getLong("observer")),r.getLong("tick"),
                        r.getString("scope"),r.getString("block"),r.getInt("age"),r.getBoolean("farmland"),
                        r.containsUuid("account")?r.getUuid("account"):null,r.getLong("emeralds"),r.getInt("carrots"),r.getLong("income"),r.getLong("expense"));
                state.remember(o);
            }catch(RuntimeException invalidObservation){ /* No executable fact is reconstructed from malformed optional data. */ }
        }
        var proposals=n.getList("undeliveredProposals",NbtElement.COMPOUND_TYPE);
        if(proposals.size()<=dev.zyzy.jev.city.CityRegistryState.MAX_CITIES*8)for(var element:proposals){
            try{
                var r=(NbtCompound)element;
                for(var key:List.of("id","city","chief","worker"))if(!r.containsUuid(key))throw new IllegalArgumentException("economy-invalid-undelivered-proposal");
                if(!r.contains("seedSource",NbtElement.STRING_TYPE)||!r.contains("wage",NbtElement.INT_TYPE)
                        ||!r.contains("captureTick",NbtElement.LONG_TYPE)||!r.contains("resultTick",NbtElement.LONG_TYPE))
                    throw new IllegalArgumentException("economy-invalid-undelivered-proposal");
                state.recordUndeliveredProposal(new UndeliveredProposal(r.getUuid("id"),r.getUuid("city"),r.getUuid("chief"),r.getUuid("worker"),
                        SeedSource.valueOf(r.getString("seedSource")),r.getInt("wage"),r.getLong("captureTick"),r.getLong("resultTick")));
            }catch(RuntimeException invalidOptionalResult){ /* Damaged optional memory never discards valid contracts. */ }
        }
        var notices=n.getList("publicLaborNotices",NbtElement.COMPOUND_TYPE);
        if(notices.size()<=dev.zyzy.jev.city.CityRegistryState.MAX_CITIES)for(var item:notices){
            try{var notice=PublicLaborNotice.read((NbtCompound)item);state.notices.putIfAbsent(notice.city(),notice);}
            catch(RuntimeException invalidOptionalNotice){ /* Unknown posting cannot authorize new work. */ }
        }
        var origins=n.getList("noticeContracts",NbtElement.COMPOUND_TYPE);
        if(origins.size()<=MAX_CONTRACTS)for(var item:origins){var row=(NbtCompound)item;
            if(row.containsUuid("contract")&&row.containsUuid("notice")&&row.contains("version",4)&&row.getLong("version")>0&&state.contracts.containsKey(row.getUuid("contract")))
                state.noticeContracts.put(row.getUuid("contract"),new NoticeOrigin(row.getUuid("notice"),row.getLong("version")));
        }
        var results=n.getList("noticeResults",NbtElement.COMPOUND_TYPE);
        if(results.size()<=dev.zyzy.jev.city.CityRegistryState.MAX_CITIES*64)for(var item:results){
            try{state.recordNoticeReceipt(PublicLaborNotice.Receipt.read((NbtCompound)item));}catch(RuntimeException invalidOptionalResult){ }
        }
        return state;
    }
    @Override public NbtCompound writeNbt(NbtCompound n, RegistryWrapper.WrapperLookup ignored) {
        n.putInt("schema", 1); var cities = new NbtList(); var due = new NbtList(); var rows = new NbtList();
        enabled.forEach(c -> cities.add(NbtHelper.fromUuid(c)));
        next.forEach((c,t) -> { var r = new NbtCompound(); r.putUuid("city",c); r.putLong("tick",t); due.add(r); });
        contracts.values().forEach(c -> {
            var r = new NbtCompound(); r.putUuid("id",c.id()); r.putUuid("city",c.city()); r.putUuid("chief",c.chief());
            r.putUuid("worker",c.worker()); r.putUuid("treasury",c.treasury()); r.putUuid("wallet",c.wallet());
            r.putLong("crop",c.crop().asLong()); r.putLong("store",c.store().asLong()); r.putInt("wage",c.wage());
            r.putLong("created",c.created()); r.putString("stage",c.stage().name()); r.putInt("produced",c.produced());
            r.putInt("delivered",c.delivered()); r.putString("outcome",c.outcome());r.putString("seedSource",c.seedSource().name()); rows.add(r);
        });
        var publicRows=new NbtList();for(var r:requests.values()){
            var row=new NbtCompound();row.putUuid("id",r.id());row.putUuid("city",r.city());row.putUuid("resident",r.resident());
            row.putString("kind",r.kind());row.putLong("tick",r.tick());row.putString("response",r.response());row.putLong("responseTick",r.responseTick());
            row.putInt("carrots",r.carrots());row.putInt("price",r.price());row.putString("result",r.result());if(r.mealTick()>=0)row.putLong("mealTick",r.mealTick());publicRows.add(row);
        }
        var proposalRows=new NbtList();for(var r:undeliveredProposals.values()){
            var row=new NbtCompound();row.putUuid("id",r.id());row.putUuid("city",r.city());row.putUuid("chief",r.chief());row.putUuid("worker",r.worker());
            row.putString("seedSource",r.seedSource().name());row.putInt("wage",r.wage());row.putLong("captureTick",r.captureTick());row.putLong("resultTick",r.resultTick());proposalRows.add(row);
        }n.put("undeliveredProposals",proposalRows);
        var grantRows=new NbtList();for(var g:grants.values()){var r=new NbtCompound();r.putUuid("id",g.id());r.putUuid("city",g.city());
            r.putUuid("chief",g.chief());r.putUuid("recipient",g.recipient());r.putInt("carrots",g.carrots());r.putLong("tick",g.tick());r.putString("outcome",g.outcome());grantRows.add(r);}
        var starts=new NbtList();candidateStarts.forEach((city,owner)->{var row=new NbtCompound();row.putUuid("city",city);row.putUuid("owner",owner);starts.add(row);});n.put("candidateStarts",starts);
        var seen=new NbtList();for(var o:observations.values()){
            var r=new NbtCompound();r.putUuid("city",o.city());r.putUuid("chief",o.chief());r.putString("kind",o.kind().name());
            r.putLong("site",o.site().asLong());r.putLong("observer",o.observer().asLong());r.putLong("tick",o.tick());r.putString("scope",o.scope());
            r.putString("block",o.block());r.putInt("age",o.cropAge());r.putBoolean("farmland",o.farmland());if(o.account()!=null)r.putUuid("account",o.account());
            r.putLong("emeralds",o.emeralds());r.putInt("carrots",o.carrots());r.putLong("income",o.income());r.putLong("expense",o.expense());seen.add(r);
        }n.put("assetObservations",seen);
        n.put("foodGrants",grantRows);
        var postings=new NbtList();notices.values().forEach(notice->postings.add(notice.write()));n.put("publicLaborNotices",postings);
        var origins=new NbtList();noticeContracts.forEach((contract,origin)->{var row=new NbtCompound();row.putUuid("contract",contract);row.putUuid("notice",origin.notice());row.putLong("version",origin.version());origins.add(row);});n.put("noticeContracts",origins);
        var results=new NbtList();noticeReceipts.forEach(r->results.add(r.write()));n.put("noticeResults",results);
        n.put("publicRequests",publicRows);n.put("cities",cities); n.put("next",due); n.put("contracts",rows); return n;
    }
}
