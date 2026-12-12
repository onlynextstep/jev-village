package dev.zyzy.jev.city.economy;

import dev.zyzy.jev.village.LaborSnapshot.SeedSource;

import dev.zyzy.jev.city.*;
import dev.zyzy.jev.debug.VillagerDebugAccess;
import dev.zyzy.jev.debug.LaborCandidateTrace;
import dev.zyzy.jev.network.*;
import dev.zyzy.jev.village.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.inventory.*;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;
import static dev.zyzy.jev.city.economy.EmeraldAccountRegistryState.*;
import static dev.zyzy.jev.city.economy.EmeraldLaborState.*;

/** Chief proposes real production/sales, residents consent, Java fulfills finite contracts. */
public final class EmeraldLaborService {
    public static final String SCHEMA = "emerald-labor-production-sales-v1";
    private static final Map<MinecraftServer, EmeraldLaborService> SERVICES = new IdentityHashMap<>();
    // Four planning opportunities per game day leave room for meals/growth between decisions.
    // This schedules ordinary questions; actual local observation has its own bounded cadence.
    private static final long THINK_TICKS = ResidentFoodState.DAY_TICKS / 4;
    private final MinecraftServer server;
    private final Map<UUID,LiveObservation> liveObservations=new HashMap<>();
    private final Set<UUID> routes = new HashSet<>();
    // Only requests actually expressed this boot may open a no-candidates observation.
    private final Set<UUID> unobservedRequests = new HashSet<>();
    private final ArrayDeque<Map<String,Object>> events = new ArrayDeque<>();
    private long eventSequence;
    private ChiefPending chiefPending;
    private WorkerPending workerPending;
    private ReviewPending reviewPending;
    private GrantPending grantPending;
    private SurveyPending surveyPending;
    private NoticeApplication noticeApplication;
    private final EmeraldPublicProcurement procurement=new EmeraldPublicProcurement();
    private String lastError = "none";
    private boolean closed, resumed;
    /** Boot-only sight comparison and one attempted early review, never a job or a saved permission. */
    static final class LiveObservation {
        private record Key(AssetKind kind,BlockPos site) { }
        private final UUID chief;private final long epoch;private final String scope;
        private final Map<Key,AssetObservation> seen=new HashMap<>();
        // One outcome, tied to this incumbent and charter scope. A visit grants no remote sight.
        private long visitTick=-1;
        private String visitPurpose,visitResult;
        void fieldVisit(long tick,String purpose,String result) {
            visitTick=tick;
            visitPurpose=purpose;
            visitResult=result;
        }
        Map<String,Object> recentFieldVisit(long now){
            if(visitTick<0||now<visitTick||now-visitTick>=ResidentFoodState.DAY_TICKS)return Map.of();
            return Map.of("tick",visitTick,"purpose",visitPurpose,"result",visitResult);
        }
        private long lastSample=-1,revision,consumed,earlyAt=Long.MAX_VALUE;private int cursor;
        LiveObservation(UUID chief,long epoch,String scope){this.chief=chief;this.epoch=epoch;this.scope=scope;}
        boolean matches(UUID chief,long epoch,String scope){return this.chief.equals(chief)&&this.epoch==epoch&&this.scope.equals(scope);}
        void sample(long now,List<BlockPos> plots,Runnable treasury,java.util.function.Consumer<BlockPos> field){
            if(lastSample>=0&&(now<lastSample||now-lastSample<40))return;
            if(plots.size()>32)throw new IllegalArgumentException("economy-observation-plot-capacity");
            lastSample=now;int size=plots.size(),count=Math.min(4,size),start=size==0?0:Math.floorMod(cursor,size);
            cursor=size==0?0:(start+count)%size;
            treasury.run();for(int i=0;i<count;i++)field.accept(plots.get((start+i)%size));
        }
        void observed(AssetObservation next){
            if(!chief.equals(next.chief())||!scope.equals(next.scope()))return;
            var key=new Key(next.kind(),next.site());var old=seen.get(key);
            if(old!=null&&next.tick()<=old.tick()||old==null&&seen.size()>=40)return;
            seen.put(key,next);
            boolean positive=next.kind()==AssetKind.FIELD?next.matureCarrots()&&(old==null||!old.matureCarrots()):
                    next.emeralds()>0&&(old==null||!Objects.equals(old.account(),next.account())||next.emeralds()>old.emeralds())
                    ||next.carrots()>0&&(old==null||!Objects.equals(old.account(),next.account())||next.carrots()>old.carrots());
            if(positive){revision++;earlyAt=Math.min(earlyAt,next.tick()>Long.MAX_VALUE-20?Long.MAX_VALUE:next.tick()+20);}
        }
        boolean due(long now,long normalDue){return now>=normalDue||revision>consumed&&now>=earlyAt;}
        long revision(){return revision;}
        void attempted(long captured){consumed=Math.max(consumed,Math.min(captured,revision));if(consumed==revision)earlyAt=Long.MAX_VALUE;}
    }
    private record LaborEvidence(AssetObservation field,AssetObservation treasury,SeedSource seedSource) { }
    private record Farm(VillagerEntity worker, Account wallet, AssetObservation privateCrop, AssetObservation yieldCrop,AssetObservation treasury) { }
    private record NoticePosting(AssetObservation field,AssetObservation funds,SeedSource seedSource) { }
    private record NoticeCapture(CityRegistryState.PublicPointNotice point,PublicLaborNotice current,List<NoticePosting> options,UUID localProposal,String scope) { }
    /** This request is the worker's own actual point reading, never a fabricated chief/direct candidate. */
    private record NoticeApplication(ServerWorld world,VillagerEntity worker,Account wallet,PublicLaborNotice notice,long epoch,
            long tick,EmeraldDecisionService.Request request,List<ItemStack> carried,String review,boolean canApply) { }
    static Map<String,Object> laborTimeContext(long timeOfDay){
        int daytime=(int)Math.floorMod(timeOfDay,24000L);
        return Map.of("daytime",daytime,"defaultAdultPhase",net.minecraft.entity.ai.brain.Schedule.VILLAGER_DEFAULT.getActivityForTime(daytime).getId(),
                "meaning","Default adult schedule only; not individual readiness, a rejection cause or future work. Empty workers are not refusal.");
    }
    private static EmeraldPaymentState.Totals treasuryTotals(ServerWorld world,Account treasury){
        var history=EmeraldPaymentState.lookup(world);return history==null?new EmeraldPaymentState.Totals(0,0):history.totals(treasury.accountId());
    }
    /** Current public facts require actual local sight before any inventory read, including snapshot comparisons. */
    static boolean canObserveTreasury(ServerWorld world,VillagerEntity chief,Account treasury){
        var cities=CityRegistryState.lookup(world);var accounts=EmeraldAccountRegistryState.lookup(world);
        var city=cities==null||chief==null?null:cities.residentOwner(chief.getUuid());
        return city!=null&&cities.writable()&&accounts!=null&&accounts.writable()&&treasury!=null&&treasury.kind()==Kind.TREASURY
                &&world.getRegistryKey().equals(net.minecraft.world.World.OVERWORLD)&&city.id().equals(treasury.cityId())
                &&treasury.equals(accounts.treasury(city.id()))&&city.foodEnabled()&&chief.getUuid().equals(city.leader())
                &&Boolean.TRUE.equals(city.residents().get(chief.getUuid()))&&chief.getWorld()==world&&world.getEntity(chief.getUuid())==chief
                &&CityFoodScope.leaderAvailable(chief)&&chief.getCommandTags().contains(VillageChiefService.CHIEF_TAG)
                &&city.contains(chief.getBlockPos())&&city.barrels().contains(treasury.barrelPos())&&city.allowsEdit(treasury.barrelPos())
                &&world.isChunkLoaded(treasury.barrelPos())&&chief.getPos().squaredDistanceTo(Vec3d.ofCenter(treasury.barrelPos()))<=24*24
                &&CityFoodScope.visible(world,chief,treasury.barrelPos());
    }
    private static Inventory observedTreasuryInventory(ServerWorld world,VillagerEntity chief,Account treasury){
        if(!canObserveTreasury(world,chief,treasury))throw new IllegalStateException("economy-chief-observation-expired");
        return EmeraldAccountService.paymentInventory(world,treasury);
    }
    private static AssetObservation fieldSight(ServerWorld world,CityRegistryState.City city,VillagerEntity chief,BlockPos pos,String scope){
        if(!city.allowsEdit(pos)||!world.isChunkLoaded(pos)||chief.getPos().squaredDistanceTo(Vec3d.ofCenter(pos))>24*24||!CityFoodScope.visible(world,chief,pos))return null;
        var view=new LoadedBlockView(world);var crop=view.getBlockState(pos);var soil=view.getBlockState(pos.down());if(!view.complete())return null;
        int age=crop.isOf(net.minecraft.block.Blocks.CARROTS)?crop.get(net.minecraft.block.CropBlock.AGE):-1;
        return new AssetObservation(city.id(),chief.getUuid(),AssetKind.FIELD,pos,chief.getBlockPos(),world.getTime(),scope,
                net.minecraft.registry.Registries.BLOCK.getId(crop.getBlock()).toString(),age,soil.isOf(net.minecraft.block.Blocks.FARMLAND),null,0,0,0,0);
    }
    private static AssetObservation treasurySight(ServerWorld world,CityRegistryState.City city,VillagerEntity chief,Account treasury,Inventory stock,String scope){
        if(stock==null||!canObserveTreasury(world,chief,treasury))return null;
        var totals=treasuryTotals(world,treasury);
        return new AssetObservation(city.id(),chief.getUuid(),AssetKind.TREASURY,treasury.barrelPos(),chief.getBlockPos(),world.getTime(),scope,
                "minecraft:barrel",-1,false,treasury.accountId(),EmeraldAccountService.countEmeralds(stock).emeraldCount(),ResidentFoodState.carrots(stock),totals.income(),totals.expense());
    }
    static void rememberObserved(EmeraldLaborState state,LiveObservation live,AssetObservation sight){
        if(sight==null)return;state.remember(sight);
        if(sight.equals(state.observation(sight.city(),sight.kind(),sight.site())))live.observed(sight);
    }
    private LiveObservation observationFor(ServerWorld world,CityRegistryState.City city,VillagerEntity chief,EmeraldLaborState state){
        var cities=CityRegistryState.lookup(world);long epoch=cities.knowledgeEpoch(city.id());
        String scope=state.retainAssetObservationScope(city,epoch);
        liveObservations.keySet().removeIf(id->cities.all().stream().noneMatch(c->c.id().equals(id)));
        var live=liveObservations.get(city.id());
        if(live==null||!live.matches(chief.getUuid(),epoch,scope)){live=new LiveObservation(chief.getUuid(),epoch,scope);liveObservations.put(city.id(),live);}
        return live;
    }
    /** Local sight may refresh during a question cooldown, never during a frozen/sprint world. */
    private void observeNearby(ServerWorld world,VillagerEntity chief){
        if(closed||!world.getServer().isOnThread()||world!=server.getOverworld()||!server.getTickManager().shouldTick()||server.getTickManager().isSprinting()
                ||chief.getWorld()!=world||world.getEntity(chief.getUuid())!=chief||!CityFoodScope.leaderAvailable(chief)||!chief.getCommandTags().contains(VillageChiefService.CHIEF_TAG))return;
        var cities=CityRegistryState.lookup(world);var state=EmeraldLaborState.lookup(world);var accounts=EmeraldAccountRegistryState.lookup(world);
        var city=cities==null?null:cities.residentOwner(chief.getUuid());
        if(cities==null||!cities.writable()||state==null||accounts==null||!accounts.writable()||city==null||!city.foodEnabled()||!state.enabled(city.id())
                ||!chief.getUuid().equals(city.leader())||!Boolean.TRUE.equals(city.residents().get(chief.getUuid()))||!city.contains(chief.getBlockPos()))return;
        var treasury=accounts.treasury(city.id());if(treasury==null)return;
        var live=observationFor(world,city,chief,state);String scope=live.scope;
        live.sample(world.getTime(),city.carrotPlots().stream().sorted(Comparator.comparingLong(BlockPos::asLong)).toList(),
                ()->{var stock=canObserveTreasury(world,chief,treasury)?observedTreasuryInventory(world,chief,treasury):null;rememberObserved(state,live,treasurySight(world,city,chief,treasury,stock,scope));},
                pos->rememberObserved(state,live,fieldSight(world,city,chief,pos,scope)));
    }
    /** Full planning still recaptures all currently visible original assets under the same guards. */
    private static void observeAssets(ServerWorld world,CityRegistryState.City city,VillagerEntity chief,Account treasury,Inventory stock,LiveObservation live){
        var state=EmeraldLaborState.get(world);String scope=live.scope;
        for(var pos:city.carrotPlots())rememberObserved(state,live,fieldSight(world,city,chief,pos,scope));
        rememberObserved(state,live,treasurySight(world,city,chief,treasury,stock,scope));
    }
    private static boolean validObservedAsset(ServerWorld world,CityRegistryState.City city,Account treasury,AssetObservation o){
        if(o==null||city==null||!o.canProposeAt(world.getTime())||!o.city().equals(city.id())||!o.chief().equals(city.leader())
                ||!o.scope().equals(assetObservationScope(city))||!city.allowsEdit(o.site()))return false;
        if(o.kind()==AssetKind.FIELD)return city.carrotPlots().contains(o.site());
        var totals=treasuryTotals(world,treasury);
        return o.site().equals(treasury.barrelPos())&&Objects.equals(o.account(),treasury.accountId())&&city.barrels().contains(o.site())
                &&o.income()==totals.income()&&o.expense()==totals.expense();
    }
    private static boolean sameObservedFacts(AssetObservation a,AssetObservation b){
        return b!=null&&a.kind()==b.kind()&&a.site().equals(b.site())&&a.scope().equals(b.scope())&&a.chief().equals(b.chief())
                &&a.block().equals(b.block())&&a.cropAge()==b.cropAge()&&a.farmland()==b.farmland()
                &&Objects.equals(a.account(),b.account())&&a.emeralds()==b.emeralds()&&a.carrots()==b.carrots()
                &&a.income()==b.income()&&a.expense()==b.expense();
    }
    private static boolean validEvidence(ServerWorld world,UUID cityId,Account treasury,LaborEvidence e){
        var cities=CityRegistryState.lookup(world);var city=cities==null?null:cities.all().stream().filter(c->c.id().equals(cityId)).findFirst().orElse(null);
        var state=EmeraldLaborState.lookup(world);
        return e!=null&&state!=null&&validObservedAsset(world,city,treasury,e.field())&&e.field().matureCarrots()
                &&validObservedAsset(world,city,treasury,e.treasury())&&e.treasury().emeralds()>0
                &&sameObservedFacts(e.field(),state.observation(cityId,AssetKind.FIELD,e.field().site()))
                &&sameObservedFacts(e.treasury(),state.observation(cityId,AssetKind.TREASURY,e.treasury().site()));
    }
    private static int observedWageLimit(ServerWorld world,UUID city,AssetObservation funds){
        long owed=EmeraldLaborState.get(world).contracts().stream().filter(c->c.city().equals(city)&&c.stage()==Stage.OWED).mapToLong(Contract::wage).sum();
        return funds==null?0:(int)Math.min(64,Math.max(0,funds.emeralds()-owed));
    }
    private static Map<String,Object> candidateTerms(ServerWorld world,Farm farm){
        return EmeraldLaborChoices.observedOfferTerms(farm.worker().getPos(),farm.privateCrop(),farm.yieldCrop(),farm.treasury(),world.getTime());
    }
    private record ChiefPending(ServerWorld world,long epoch,UUID city, VillagerEntity chief, Account treasury, List<Farm> farms,
            List<VillagerEntity> buyers,List<VillagerEntity> recipients, long tick, long started, List<ItemStack> stock,
            CompletableFuture<LaborAnswer> answer,List<PublicRequest> publicRequests,List<CityChiefSurvey.Target> surveys,boolean stockObserved,NoticeCapture notices) { }
    private static final class SurveyPending {
        final UUID token;final ServerWorld world;final UUID city;final VillagerEntity chief;final long epoch;
        final CityChiefSurvey.Target target;final long until;boolean movementRecorded;
        SurveyPending(ChiefPending p,UUID token,CityChiefSurvey.Target target){
            this.token=token;world=p.world();city=p.city();chief=p.chief();epoch=p.epoch();this.target=target;until=world.getTime()+600;
        }
    }
    private enum Step { TRAVEL_CHOICE, APPROACH, REPLY, SALE_LOT, SALE_PRICE }
    /** Mutable protocol cursor belongs solely to the server thread; HTTP receives frozen data. */
    private static final class WorkerPending {
        final UUID city, contract;
        final UUID purchaseToken = UUID.randomUUID();
        final VillagerEntity chief, worker;
        final Account treasury, wallet;
        final List<ItemStack> carried, stored;
        final LaborEvidence evidence;
        final long laborEpoch;
        final long openedTick, openedAt;
        final int originalCarrots, originalPrice;
        int carrots, price, wage;
        Step step = Step.REPLY;
        boolean navigationProbe, interactionProbe, bidPublished, counterAgreed, remoteCounter, travelUnavailableReported;
        long tick, started;
        UUID decisionRequestId, foodRequest;
        Map<String,String> options = Map.of(), bids = Map.of(), lots = Map.of();
        CompletableFuture<JevChoiceAnswer> answer;
        WorkerPending(UUID city, VillagerEntity chief, VillagerEntity worker, Account treasury,
                Account wallet, UUID contract, int carrots, int price, int wage, long tick,
                List<ItemStack> carried, List<ItemStack> stored) {
            this(city,chief,worker,treasury,wallet,contract,carrots,price,wage,tick,carried,stored,null);
        }
        WorkerPending(UUID city,VillagerEntity chief,VillagerEntity worker,Account treasury,Account wallet,UUID contract,
                int carrots,int price,int wage,long tick,List<ItemStack> carried,List<ItemStack> stored,LaborEvidence evidence){
            this.evidence=evidence;this.laborEpoch=evidence==null?-1:CityRegistryState.get((ServerWorld)chief.getWorld()).knowledgeEpoch(city);
            this.city=city;this.chief=chief;this.worker=worker;this.treasury=treasury;this.wallet=wallet;
            this.contract=contract;this.carrots=carrots;this.price=price;this.wage=wage;
            this.originalCarrots=carrots;this.originalPrice=price;this.openedTick=tick;this.openedAt=System.nanoTime();
            this.carried=carried;this.stored=stored;
        }
    }
    private static final class ReviewPending {
        final WorkerPending proposal;
        final LaborSnapshot.Review terms;
        CompletableFuture<LaborAnswer> answer;
        long tick, started;
        ReviewPending(WorkerPending proposal, LaborSnapshot.Review terms) {this.proposal=proposal;this.terms=terms;}
    }
    /** Independent consent and navigation token; never serialized as permission or a purchase. */
    private static final class GrantPending {
        final UUID id=UUID.randomUUID(),city;final VillagerEntity chief,recipient;final Account treasury,wallet;
        final int carrots;final long openedTick,openedAt;final List<ItemStack> stored,carried;
        Step phase;boolean routed;long tick,started;UUID decisionRequestId,foodRequest;Map<String,String> options=Map.of();CompletableFuture<JevChoiceAnswer> answer;
        GrantPending(ServerWorld world,UUID city,VillagerEntity chief,VillagerEntity recipient,Account treasury,Account wallet,int carrots){
            this.city=city;this.chief=chief;this.recipient=recipient;this.treasury=treasury;this.wallet=wallet;this.carrots=carrots;
            openedTick=world.getTime();openedAt=System.nanoTime();stored=image(observedTreasuryInventory(world,chief,treasury));
            carried=image(EmeraldAccountService.paymentInventory(world,wallet));phase=recipient.getPos().squaredDistanceTo(Vec3d.ofCenter(treasury.barrelPos()))>16?Step.TRAVEL_CHOICE:Step.REPLY;
        }
    }
    private EmeraldLaborService(MinecraftServer server) { this.server=server; }
    private static EmeraldLaborService get(MinecraftServer server) {
        return SERVICES.computeIfAbsent(server, EmeraldLaborService::new);
    }
    public static boolean enabled(ServerWorld world, UUID city) {
        var state = EmeraldLaborState.lookup(world); return state != null && state.enabled(city);
    }
    /** Same actor survey/contact boundary: reservation is not HTTP/consent; others remain free to work. */
    public static boolean actorSurveyBusy(ServerWorld world,UUID actor){
        return surveyBusy(world,actor,false);
    }
    private static boolean surveyBusy(ServerWorld world,UUID actor,boolean preview){
        if(dev.zyzy.jev.city.WoodMaterialWork.busy(world,actor)||dev.zyzy.jev.city.WoodToolWork.busy(world,actor)||EmeraldWoodMarket.actorConversationBusy(world,actor))return true;
        var service=SERVICES.get(world.getServer());
        if(service!=null&&(service.surveyPending!=null&&service.surveyPending.world==world&&service.surveyPending.chief.getUuid().equals(actor)
                ||service.chiefPending!=null&&service.chiefPending.world()==world&&!service.chiefPending.surveys().isEmpty()&&service.chiefPending.chief().getUuid().equals(actor)))return true;
        return world.getEntity(actor) instanceof VillagerEntity v&&(((VillagerDebugAccess)v).jev$chiefSurveyActive()||(preview?((VillagerDebugAccess)v).jev$publicContactActive():((VillagerDebugAccess)v).jev$publicContactBusy()));
    }
    private static boolean privateConversationBusy(ServerWorld world,UUID actor){
        return dev.zyzy.jev.city.CityLeaderSuccession.busy(world,actor)||dev.zyzy.jev.city.WoodToolWork.busy(world,actor)||otherPrivateConversationBusy(world,actor);
    }
    private static boolean otherPrivateConversationBusy(ServerWorld world,UUID actor){
        return EmeraldTreasuryPurchaseService.actorConversationBusy(world,actor)||EmeraldWoodMarket.actorConversationBusy(world,actor)||originalPrivateConversationBusy(world,actor);
    }
    private static boolean originalPrivateConversationBusy(ServerWorld world,UUID actor){
        return EmeraldEnterpriseInquiry.actorConversationBusy(world,actor)||EmeraldEnterpriseService.actorConversationBusy(world,actor)
                ||EmeraldEnterpriseMarket.actorConversationBusy(world,actor)||EmeraldMarketService.actorConversationBusy(world,actor);
    }
    public static boolean canProcure(ServerWorld world,EmeraldEnterpriseState.Enterprise enterprise){
        thread(world);var s=get(world.getServer());
        return !EmeraldTreasuryPurchaseService.actorConversationBusy(world,enterprise.operatorId())&&!s.closed&&!s.procurement.active()&&s.chiefPending==null&&s.workerPending==null&&s.reviewPending==null&&s.grantPending==null&&s.surveyPending==null
                &&!actorSurveyBusy(world,enterprise.operatorId())&&VillageChiefService.get(world.getServer()).availableLabor()&&EmeraldPublicProcurement.opportunity(world,enterprise);
    }
    static Map<String,Object> requestProcurement(ServerWorld world,EmeraldEnterpriseState.Enterprise enterprise,UUID request,long tick,long nanos){
        thread(world);if(!canProcure(world,enterprise))return Map.of("status","not-requested","reason","opportunity-unavailable");
        return get(world.getServer()).procurement.begin(world,enterprise,request,tick,nanos);
    }
    static boolean briefFoodQuestion(CompletableFuture<?> answer,long tick,long now,long started,long nanos) {
        return answer!=null&&!answer.isDone()&&EmeraldEnterpriseMarket.answerCurrent(tick,now,started,nanos);
    }
    /** Preserve sight only for an actual speaker waiting for a reply. Never bind a candidate list or a walk. */
    public static boolean awaitingFoodReply(ServerWorld world,VillagerEntity actor) {
        var s=SERVICES.get(world.getServer());
        if(s==null||s.closed||world.getEntity(actor.getUuid())!=actor)return false;
        long now=world.getTime(),nanos=System.nanoTime();
        var chief=s.chiefPending;
        if(chief!=null&&chief.chief()==actor&&chief.world()==world&&chief.stockObserved()
                &&(!chief.buyers().isEmpty()||!chief.recipients().isEmpty()))
            return briefFoodQuestion(chief.answer(),chief.tick(),now,chief.started(),nanos);
        var grant=s.grantPending;
        if(grant!=null&&grant.phase!=Step.APPROACH&&(grant.chief==actor||grant.recipient==actor))
            return briefFoodQuestion(grant.answer,grant.tick,now,grant.started,nanos);
        var sale=purchaseProposal(s);
        if(sale==null||sale.contract!=null||sale.navigationProbe||sale.step==Step.APPROACH
                ||(sale.chief!=actor&&sale.worker!=actor))return false;
        var review=s.reviewPending;
        return review!=null&&review.proposal==sale
                ? briefFoodQuestion(review.answer,review.tick,now,review.started,nanos)
                : briefFoodQuestion(sale.answer,sale.tick,now,sale.started,nanos);
    }
    /** Actual public parties only: an unselected snapshot candidate has no reservation. */
    public static boolean actorConversationBusy(ServerWorld world,UUID actor){
        if(EmeraldTreasuryPurchaseService.actorConversationBusy(world,actor)||dev.zyzy.jev.city.CityLeaderSuccession.busy(world,actor))return true;
        var s=SERVICES.get(world.getServer());if(s==null||s.closed)return false;
        if(noticeChoiceBusy(world,actor)||s.procurement.owns(actor)||s.chiefPending!=null&&s.chiefPending.world()==world&&s.chiefPending.chief().getUuid().equals(actor))return true;
        var p=s.workerPending!=null?s.workerPending:s.reviewPending==null?null:s.reviewPending.proposal;
        if(p!=null&&(p.chief.getUuid().equals(actor)||p.worker.getUuid().equals(actor)))return true;
        var g=s.grantPending;return g!=null&&(g.chief.getUuid().equals(actor)||g.recipient.getUuid().equals(actor));
    }
    static boolean actorUnavailableForPrivateConversation(ServerWorld world,UUID actor){
        if(actorConversationBusy(world,actor)||actorSurveyBusy(world,actor))return true;
        return world.getEntity(actor) instanceof VillagerEntity v&&((VillagerDebugAccess)v).jev$personalFoodChoiceBusy();
    }
    static void requirePrivateConversationAvailable(ServerWorld world,UUID... actors){
        for(var actor:actors)if(noticeChoiceBusy(world,actor)||privateConversationBusy(world,actor))throw new IllegalStateException("economy-actor-private-conversation-busy");
    }
    /** Deliberation cannot compete with this actor's existing public proposal or physical work. */
    public static boolean personalChoiceAvailable(ServerWorld world,UUID actor) {
        return !dev.zyzy.jev.city.CityLeaderSuccession.busy(world,actor)&&!dev.zyzy.jev.city.WoodToolWork.busy(world,actor)&&woodToolChoiceAvailable(world,actor);
    }
    /** The role's own reservation is allowed; all preexisting public/private obligations still exclude it. */
    public static boolean successionChoiceAvailable(ServerWorld world,UUID actor){return !dev.zyzy.jev.city.WoodToolWork.busy(world,actor)&&!otherPrivateConversationBusy(world,actor)&&publicChoiceAvailable(world,actor);}
    /** B1 continues its own exact pending choice; all other public/private reservations still apply. */
    public static boolean woodToolChoiceAvailable(ServerWorld world,UUID actor) {
        return !dev.zyzy.jev.city.CityLeaderSuccession.busy(world,actor)&&!otherPrivateConversationBusy(world,actor)&&publicChoiceAvailable(world,actor);
    }
    static boolean woodMarketChoiceAvailable(ServerWorld world,UUID actor,UUID token){
        return !EmeraldTreasuryPurchaseService.actorConversationBusy(world,actor)&&!dev.zyzy.jev.city.CityLeaderSuccession.busy(world,actor)&&!dev.zyzy.jev.city.WoodToolWork.busy(world,actor)&&!originalPrivateConversationBusy(world,actor)
                &&(!EmeraldWoodMarket.actorConversationBusy(world,actor)||EmeraldWoodMarket.owns(world,actor,token))&&publicChoiceAvailable(world,actor);
    }
    /** This offer owns only its two actual actors; do not reject its own reservation. */
    static boolean treasuryPurchaseChoiceAvailable(ServerWorld world,UUID actor){
        return !dev.zyzy.jev.city.CityLeaderSuccession.busy(world,actor)&&!dev.zyzy.jev.city.WoodMaterialWork.busy(world,actor)
                &&!dev.zyzy.jev.city.WoodToolWork.busy(world,actor)&&!EmeraldWoodMarket.actorConversationBusy(world,actor)
                &&!originalPrivateConversationBusy(world,actor)&&publicChoiceAvailableWithoutTreasuryPurchase(world,actor);
    }
    static boolean publicChoiceAvailable(ServerWorld world,UUID actor){return !EmeraldTreasuryPurchaseService.actorConversationBusy(world,actor)&&publicChoiceAvailableWithoutTreasuryPurchase(world,actor);}
    private static boolean publicChoiceAvailableWithoutTreasuryPurchase(ServerWorld world,UUID actor){
        var service=SERVICES.get(world.getServer());
        if(service!=null){
            if(noticeChoiceBusy(world,actor))return false;
            if(service.procurement.owns(actor))return false;
            if(service.surveyPending!=null&&service.surveyPending.chief.getUuid().equals(actor))return false;
            var grant=service.grantPending;
            if(grant!=null&&(grant.recipient.getUuid().equals(actor)||grant.chief.getUuid().equals(actor)))return false;
            var chief=service.chiefPending;
            if(chief!=null&&chief.chief().getUuid().equals(actor))return false;
            var proposal=service.workerPending!=null?service.workerPending:service.reviewPending==null?null:service.reviewPending.proposal;
            if(proposal!=null&&(proposal.worker.getUuid().equals(actor)||proposal.chief.getUuid().equals(actor)))return false;
        }
        var state=EmeraldLaborState.lookup(world);
        return state==null||state.contracts().stream().noneMatch(c->c.worker().equals(actor)
                &&(c.stage()==Stage.OFFERED||c.stage()==Stage.HARVESTING||c.stage()==Stage.DELIVERY));
    }
    public static boolean noticeChoiceBusy(ServerWorld world,UUID actor){
        var service=SERVICES.get(world.getServer());return service!=null&&!service.closed&&service.noticeApplication!=null
                &&service.noticeApplication.world()==world&&service.noticeApplication.worker().getUuid().equals(actor);
    }
    private static boolean atKnownPublicPoint(ServerWorld world,VillagerEntity actor,CityRegistryState.PublicPointNotice point){
        var registry=CityRegistryState.lookup(world);var city=registry==null?null:registry.residentOwner(actor.getUuid());
        return point!=null&&registry!=null&&city!=null&&point.equals(registry.knownPublicPoint(actor.getUuid()))
                &&point.publishedTick()<=world.getTime()&&world.getEntity(actor.getUuid())==actor&&actor.getWorld()==world
                &&CityFoodScope.leaderAvailable(actor)&&city.contains(actor.getBlockPos())&&city.allowsEdit(point.point())
                &&world.isChunkLoaded(point.point())&&world.getWorldBorder().contains(point.point())
                &&actor.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(point.point()))<=4&&CityFoodScope.visible(world,actor,point.point());
    }
    private static NoticeCapture captureNoticePosting(ServerWorld world,CityRegistryState.City city,VillagerEntity chief,Account treasury,AssetObservation funding){
        var registry=CityRegistryState.get(world);var point=registry.knownPublicPoint(chief.getUuid());
        if(!atKnownPublicPoint(world,chief,point))return null;
        var state=EmeraldLaborState.get(world);var current=state.notice(city.id());var options=new ArrayList<NoticePosting>();
        if(validObservedAsset(world,city,treasury,funding)&&observedWageLimit(world,city.id(),funding)>0){
            for(var crop:city.carrotPlots()){
                var field=state.observation(city.id(),AssetKind.FIELD,crop);
                if(validObservedAsset(world,city,treasury,field)&&field.matureCarrots())for(var source:SeedSource.values())options.add(new NoticePosting(field,funding,source));
            }
        }
        return new NoticeCapture(point,current,List.copyOf(options),UUID.randomUUID(),noticeScope(city));
    }
    private static boolean noticeBinding(ServerWorld world,PublicLaborNotice notice){
        var registry=CityRegistryState.lookup(world);var city=registry==null?null:registry.all().stream().filter(c->c.id().equals(notice.city())).findFirst().orElse(null);
        var accounts=EmeraldAccountRegistryState.lookup(world);var treasury=accounts==null?null:accounts.treasury(notice.city());
        var point=registry==null?null:registry.knownPublicPoint(notice.chief());var chief=world.getEntity(notice.chief());
        return city!=null&&registry.writable()&&enabled(world,city.id())&&notice.chief().equals(city.leader())
                &&chief instanceof VillagerEntity leader&&leader.isAlive()&&!leader.isRemoved()&&!leader.isBaby()&&city.contains(leader.getBlockPos())
                &&Boolean.TRUE.equals(city.residents().get(notice.chief()))&&leader.getCommandTags().contains(VillageChiefService.CHIEF_TAG)
                &&notice.scope().equals(noticeScope(city))&&point!=null&&point.version()==notice.pointVersion()&&point.publishedTick()==notice.pointPublished()
                &&point.point().equals(notice.point())&&point.publishedTick()<=world.getTime()&&treasury!=null&&accounts.writable()
                &&treasury.accountId().equals(notice.treasury())&&treasury.barrelPos().equals(notice.store())
                &&city.carrotPlots().contains(notice.crop())&&city.allowsEdit(notice.crop())&&city.barrels().contains(notice.store())&&city.allowsEdit(notice.store());
    }
    private void applyNoticePosting(ServerWorld world,ChiefPending p,LaborAnswer answer){
        var capture=p.notices();var registry=CityRegistryState.get(world);var city=registry.residentOwner(p.chief().getUuid());
        var state=EmeraldLaborState.get(world);
        if(capture==null||city==null||!capture.scope().equals(noticeScope(city))
                ||!atKnownPublicPoint(world,p.chief(),capture.point())||!Objects.equals(state.notice(p.city()),capture.current()))
            throw new IllegalStateException("economy-public-notice-changed");
        var current=capture.current();var action=answer.action();
        if(action==LaborAnswer.Action.KEEP||action==LaborAnswer.Action.WITHDRAW){
            if(current==null||!current.open(world.getTime())||!noticeBinding(world,current))throw new IllegalStateException("economy-public-notice-changed");
            if(action==LaborAnswer.Action.WITHDRAW)state.finishNotice(current,PublicLaborNotice.Status.WITHDRAWN,world.getTime());
            else state.recordNoticeReceipt(new PublicLaborNotice.Receipt(p.city(),p.chief().getUuid(),null,current.id(),current.version(),world.getTime(),"KEEP","RETAINED"));
        }else{
            if(answer.workerIndex()<0||answer.workerIndex()>=capture.options().size())throw new IllegalStateException("economy-public-notice-changed");
            var selected=capture.options().get(answer.workerIndex());
            if((action==LaborAnswer.Action.REPLACE)!=(current!=null&&current.open(world.getTime()))
                    ||!validEvidence(world,p.city(),p.treasury(),new LaborEvidence(selected.field(),selected.funds(),selected.seedSource()))
                    ||answer.wage()>observedWageLimit(world,p.city(),selected.funds()))throw new IllegalStateException("economy-public-notice-changed");
            var point=capture.point();var next=new PublicLaborNotice(capture.localProposal(),p.city(),p.chief().getUuid(),p.treasury().accountId(),point.point(),point.version(),point.publishedTick(),
                    selected.field().site(),p.treasury().barrelPos(),selected.seedSource(),answer.wage(),current==null?1:Math.addExact(current.version(),1),world.getTime(),Math.addExact(world.getTime(),PublicLaborNotice.LIFETIME),capture.scope(),PublicLaborNotice.Status.OPEN);
            state.publishNotice(next,current);
        }
        event(Map.of("stage","public-notice-chief-result","action",action.name(),"notice",state.notice(p.city()).view(),"decisionProvider","deepseek","economicReceipt",false));
    }
    private static Map<String,Object> noticeOwnFacts(ServerWorld world,VillagerEntity resident,UUID city){
        var accounts=EmeraldAccountRegistryState.lookup(world);var account=accounts==null?null:accounts.personal(resident.getUuid());
        var own=personalContactResources(world,resident);if(account==null||own==null)throw new IllegalStateException("economy-public-notice-person-unavailable");
        var inventory=EmeraldAccountService.paymentInventory(world,account);var food=((ResidentFoodAccess)resident).jev$foodState();
        var plan=((ResidentFoodPlanAccess)resident).jev$foodPlanState();var facts=new LinkedHashMap<String,Object>(own);
        facts.put("healthHp",resident.getHealth());facts.put("maxHealthHp",resident.getMaxHealth());facts.put("mealPending",food.pending());facts.put("mealsConsumed",food.meals());facts.put("missedMeals",food.missed());
        facts.put("carriedCarrots",ResidentFoodState.carrots(inventory));facts.put("profession",net.minecraft.registry.Registries.VILLAGER_PROFESSION.getId(resident.getVillagerData().getProfession()).toString());
        facts.put("personalFoodGoal",city.equals(plan.city())?plan.view().goal():"UNPLANNED");facts.put("personalGoalRevision",city.equals(plan.city())?plan.view().revision():null);
        facts.put("recentOwnLabor",EmeraldLaborState.get(world).recentOwnLabor(city,resident.getUuid()));
        return Collections.unmodifiableMap(facts);
    }
    private static LaborEvidence noticeEvidence(ServerWorld world,PublicLaborNotice notice,Account treasury){
        var state=EmeraldLaborState.get(world);return new LaborEvidence(state.observation(notice.city(),AssetKind.FIELD,notice.crop()),state.observation(notice.city(),AssetKind.TREASURY,notice.store()),notice.seedSource());
    }
    private static boolean noticeCanApply(ServerWorld world,VillagerEntity worker,PublicLaborNotice notice,Account treasury){
        return notice.open(world.getTime())&&noticeBinding(world,notice)&&!worker.getUuid().equals(notice.chief())&&!EmeraldLaborState.get(world).cityBusy(notice.city())
                &&validEvidence(world,notice.city(),treasury,noticeEvidence(world,notice,treasury))
                &&notice.wage()<=availableWage(world,notice.city(),treasury)
                &&((VillagerDebugAccess)worker).jev$canNoticeLaborCommute(notice.city(),notice.chief(),notice.crop(),notice.store(),notice.seedSource());
    }
    private void tickNotices(ServerWorld world,EmeraldLaborState state){
        var registry=CityRegistryState.lookup(world);if(registry==null||!registry.writable())return;
        for(var city:registry.all()){
            var notice=state.notice(city.id());if(notice==null||notice.status()!=PublicLaborNotice.Status.OPEN)continue;
            if(!noticeBinding(world,notice)||world.getTime()<notice.publishedTick())state.finishNotice(notice,PublicLaborNotice.Status.INVALIDATED,world.getTime());
            else if(!notice.open(world.getTime()))state.finishNotice(notice,PublicLaborNotice.Status.EXPIRED,world.getTime());
        }
        if(noticeApplication!=null){pollNoticeApplication(world);return;}
        if(world.getTime()%20!=0||world.getServer().getTickManager().isSprinting()||!EmeraldDecisionService.available(world)||!VillageChiefService.get(server).remoteMode())return;
        var accounts=EmeraldAccountRegistryState.lookup(world);if(accounts==null||!accounts.writable())return;
        for(var city:registry.all()){
            var notice=state.notice(city.id());if(notice==null||!enabled(world,city.id())||!noticeBinding(world,notice))continue;
            var treasury=accounts.treasury(city.id());if(treasury==null)continue;
            for(var wallet:accounts.forCity(city.id())){
                if(wallet.kind()!=Kind.PERSONAL||wallet.ownerId().equals(city.leader())||!(world.getEntity(wallet.ownerId()) instanceof VillagerEntity worker)
                        ||!personalChoiceAvailable(world,worker.getUuid())||((VillagerDebugAccess)worker).jev$personalFoodChoiceBusy()
                        ||!atKnownPublicPoint(world,worker,registry.knownPublicPoint(worker.getUuid()))
                        ||!CityFoodScope.authorized(world,city.id(),notice.chief(),worker,notice.store(),notice.crop()))continue;
                try{
                    boolean canApply=noticeCanApply(world,worker,notice,treasury);var own=noticeOwnFacts(world,worker,city.id());
                    var plan=((ResidentFoodPlanAccess)worker).jev$foodPlanState();
                    var stable=new LinkedHashMap<String,Object>(own);stable.remove("recentOwnLabor");stable.remove("personalGoalRevision");
                    var wages=(Map<?,?>)stable.remove("earnedUnpaidPublicWages");stable.put("earnedUnpaidEmeralds",wages==null?null:wages.get("totalEmeralds"));
                    String review=notice.id()+"/"+notice.version()+"/"+notice.status()+"/"+canApply+"/"+stable;
                    if(!city.id().equals(plan.city())||!plan.needsPublicNotice(review,world.getTime()))continue;
                    var facts=new LinkedHashMap<String,Object>(own);facts.put("schema","public-labor-notice-reading-v1");facts.put("source","PUBLIC_NOTICE");facts.put("notice",notice.view());
                    facts.put("workTerms",LaborSnapshot.workTerms(notice.seedSource()));var hunger=ResidentHungerObservation.capture(world,worker);facts.put("ownHunger",hunger==null?null:hunger.facts());
                    facts.put("recentOwnNoticeResults",state.recentNoticeReceipts(city.id(),notice.chief(),worker.getUuid(),world.getTime()));
                    var options=new LinkedHashMap<String,String>();if(canApply)options.put("APPLY_0","I accept this exact noticeId/version, field/store, seed mode and fixed whole-job Emerald wage, subject to live legality and actual work.");
                    options.put("WAIT","Do not apply; no work, money or goods move.");
                    var request=EmeraldDecisionService.request(world,Collections.unmodifiableMap(facts),Collections.unmodifiableMap(options),
                            "You physically read these public terms at the known point. Decide independently for your needs and assets. APPLY_0 consents only to this complete fixed-price job; it is not earned income or an instruction to work. You may WAIT. Past observations guarantee neither present maturity nor funds; Java rechecks. Public yield is cargo, not your meal; wage requires actual performance, food purchase and eating are separate. No application is required and a technical failure is not your refusal.");
                    if(request==null)return;
                    plan.deferPublicNotice(world.getTime());
                    noticeApplication=new NoticeApplication(world,worker,wallet,notice,registry.knowledgeEpoch(city.id()),world.getTime(),request,image(EmeraldAccountService.paymentInventory(world,wallet)),review,canApply);
                    event(Map.of("stage","public-notice-read-request","source","PUBLIC_NOTICE","notice",notice.id().toString(),"version",notice.version(),"actor",worker.getUuid().toString(),"requestId",request.id().toString(),"choices",options,"decisionProvider","jev","economicReceipt",false));return;
                }catch(RuntimeException unavailable){lastError=safe(unavailable);}
            }
        }
    }
    private void pollNoticeApplication(ServerWorld world){
        var p=noticeApplication;boolean applied=false;
        UUID stagedNoticeContract=null;
        try{
            var state=EmeraldLaborState.get(world);var registry=CityRegistryState.get(world);var notice=p.notice();var worker=p.worker();
            var accounts=EmeraldAccountRegistryState.lookup(world);var treasury=accounts==null?null:accounts.treasury(notice.city());
            if(world!=p.world()||!VillageChiefService.get(server).remoteMode()||!noticeBinding(world,notice)||!Objects.equals(state.notice(notice.city()),notice)
                    ||registry.knowledgeEpoch(notice.city())!=p.epoch()||accounts==null||!p.wallet().equals(accounts.personal(worker.getUuid()))
                    ||!atKnownPublicPoint(world,worker,registry.knownPublicPoint(worker.getUuid()))||((VillagerDebugAccess)worker).jev$personalFoodChoiceBusy()
                    ||privateConversationBusy(world,worker.getUuid())||actorSurveyBusy(world,worker.getUuid())
                    ||world.getTime()<p.tick()||world.getTime()-p.tick()>40||System.nanoTime()-p.request().started()>TimeUnit.SECONDS.toNanos(2)
                    ||!same(EmeraldAccountService.paymentInventory(world,p.wallet()),p.carried()))throw new IllegalStateException("economy-public-notice-reading-changed");
            if(!p.request().answer().isDone())return;
            var answer=p.request().answer().join();
            event(Map.of("stage","public-notice-read-answer","source","PUBLIC_NOTICE","notice",notice.id().toString(),"version",notice.version(),"actor",worker.getUuid().toString(),"requestId",p.request().id().toString(),"choice",answer.choice(),"probabilities",answer.probabilities(),"decisionProvider","jev","economicReceipt",false));
            if("WAIT".equals(answer.choice())){
                ((ResidentFoodPlanAccess)worker).jev$foodPlanState().readPublicNotice(p.review(),world.getTime());
                state.recordNoticeReceipt(new PublicLaborNotice.Receipt(notice.city(),notice.chief(),worker.getUuid(),notice.id(),notice.version(),world.getTime(),"WAIT","WAIT"));
                personalResult(worker,notice.city(),world.getTime(),"PUBLIC_NOTICE","WAIT");noticeApplication=null;return;
            }
            if(!p.canApply()||!"APPLY_0".equals(answer.choice()))throw new IllegalStateException("economy-public-notice-unoffered-choice");
            ((ResidentFoodPlanAccess)worker).jev$foodPlanState().readPublicNotice(p.review(),world.getTime());
            applied=true;
            if(treasury==null||!noticeCanApply(world,worker,notice,treasury))throw new IllegalStateException("economy-public-notice-application-changed");
            var contract=new Contract(UUID.randomUUID(),notice.city(),notice.chief(),worker.getUuid(),notice.treasury(),p.wallet().accountId(),notice.crop(),notice.store(),notice.wage(),world.getTime(),Stage.OFFERED,0,0,"offered",notice.seedSource());
            state.claimNotice(notice,contract,world.getTime());stagedNoticeContract=contract.id();noticeApplication=null;
            startAgreedWork(world,state,contract,worker);
            personalResult(worker,notice.city(),world.getTime(),"PUBLIC_NOTICE",state.contract(contract.id()).stage()==Stage.HARVESTING?"ACCEPTED":"NOT_ESTABLISHED");
            event(Map.of("stage","public-notice-contract","source","PUBLIC_NOTICE","notice",notice.id().toString(),"version",notice.version(),"actor",worker.getUuid().toString(),"requestId",p.request().id().toString(),"contract",state.contract(contract.id()).view(),"decisionProvider","jev","economicReceipt",false));
        }catch(RuntimeException invalid){
            lastError=safe(invalid);p.request().answer().cancel(true);noticeApplication=null;
            var state=EmeraldLaborState.get(world);var staged=stagedNoticeContract==null?null:state.contract(stagedNoticeContract);
            if(staged!=null&&(staged.stage()==Stage.OFFERED||staged.stage()==Stage.HARVESTING&&!routes.contains(staged.id())))
                state.put(staged.phase(Stage.CANCELLED,0,0,"execution-unavailable"));
            var n=p.notice();EmeraldLaborState.get(world).recordNoticeReceipt(new PublicLaborNotice.Receipt(n.city(),n.chief(),p.worker().getUuid(),n.id(),n.version(),world.getTime(),applied?"APPLY":"READ","NOT_ESTABLISHED"));
            personalResult(p.worker(),n.city(),world.getTime(),"PUBLIC_NOTICE","NOT_ESTABLISHED");
            event(Map.of("stage","public-notice-not-established","source","PUBLIC_NOTICE","notice",n.id().toString(),"version",n.version(),"actor",p.worker().getUuid().toString(),"requestId",p.request().id().toString(),"reason","conditions-changed-or-unavailable","decisionProvider","jev","economicReceipt",false));
        }
    }
    /** Own ordinary account only. No chief, treasury inventory, or public-demand lookup. */
    public static Map<String,Object> personalContactResources(ServerWorld world,VillagerEntity resident){
        thread(world);
        try{
            var cities=CityRegistryState.lookup(world);var city=cities==null?null:cities.residentOwner(resident.getUuid());
            var accounts=EmeraldAccountRegistryState.lookup(world);var wallet=accounts==null?null:accounts.personal(resident.getUuid());
            if(resident.getWorld()!=world||world.getEntity(resident.getUuid())!=resident||city==null||wallet==null||!city.id().equals(wallet.cityId()))return null;
            var inventory=EmeraldAccountService.paymentInventory(world,wallet);var flow=EmeraldPersonalCashFlow.observe(world,wallet,resident.getUuid());
            return Map.of("ownEmeralds",EmeraldAccountService.countEmeralds(inventory).emeraldCount(),"income",flow.get("income"),"expense",flow.get("expense"),
                    "earnedUnpaidPublicWages",EmeraldLaborState.get(world).ownEarnedWages(city.id(),resident.getUuid()));
        }catch(RuntimeException unavailable){return null;}
    }
    /** Private request facts; null means there is no current communication opportunity. */
    public static Map<String,Object> personalRequestFacts(ServerWorld world,VillagerEntity resident) {
        thread(world);
        try {
            var registry=CityRegistryState.lookup(world);var city=registry==null?null:registry.residentOwner(resident.getUuid());
            if(city==null||city.leader()==null||!enabled(world,city.id())||!personalChoiceAvailable(world,resident.getUuid())
                    ||!(world.getEntity(city.leader()) instanceof VillagerEntity chief)
                    ||chief.squaredDistanceTo(resident)>24*24||!CityFoodScope.visibleResident(world,resident,chief)
                    ||!CityFoodScope.visibleResident(world,chief,resident))return null;
            var accounts=EmeraldAccountRegistryState.lookup(world);
            var wallet=accounts==null?null:accounts.personal(resident.getUuid());var treasury=accounts==null?null:accounts.treasury(city.id());
            if(wallet==null||treasury==null||!CityFoodScope.authorized(world,city.id(),chief.getUuid(),resident,treasury.barrelPos(),null)
                    ||!canObserveTreasury(world,chief,treasury)||!CityFoodScope.visible(world,resident,treasury.barrelPos()))return null;
            var inventory=EmeraldAccountService.paymentInventory(world,wallet);
            var stock=observedTreasuryInventory(world,chief,treasury);
            int seed=resident.getVillagerData().getProfession()==net.minecraft.village.VillagerProfession.FARMER?1:0;
            int cargo=EmeraldLaborState.publicCargo(world,city.id(),resident.getUuid());
            var consumable=CityFoodItems.consumable(resident.getInventory(),seed,cargo);if(consumable==null)return null;
            var food=((ResidentFoodAccess)resident).jev$foodState();var hunger=ResidentHungerObservation.capture(world,resident);
            var totals=EmeraldPersonalCashFlow.observe(world,wallet,resident.getUuid());
            var facts=new LinkedHashMap<String,Object>();facts.put("ownEmeralds",EmeraldAccountService.countEmeralds(inventory).emeraldCount());
            facts.put("consumableFoodPortions",consumable.total());facts.put("plantingReserve",seed);facts.put("publicCargo",cargo);
            facts.put("publicCarrots",ResidentFoodState.carrots(stock));facts.put("pendingMeal",food.pending());
            facts.put("healthHp",resident.getHealth());facts.put("mealsConsumed",food.meals());
            facts.put("hunger",hunger==null?null:hunger.facts());facts.put("income",totals.get("income"));facts.put("expense",totals.get("expense"));
            facts.put("earnedUnpaidPublicWages",EmeraldLaborState.get(world).ownEarnedWages(city.id(),resident.getUuid()));
            facts.put("cashFlowMeaning",EmeraldPersonalCashFlow.MEANING);facts.put("futureIncomeForecast","unknown");
            var history=EmeraldLaborState.get(world).publicRequests(city.id()).stream().filter(r->r.resident().equals(resident.getUuid())).toList();
            facts.put("publicRequests",history.stream().skip(Math.max(0,history.size()-4))
                    .map(r->Map.of("kind",r.kind(),"response",r.response(),"tick",r.tick())).toList());
            return Collections.unmodifiableMap(facts);
        }catch(RuntimeException unavailable){return null;}
    }
    /** A voluntary visit can bring forward observation, never a purchase or consent. */
    public static void publicPointArrived(ServerWorld world,VillagerEntity resident) {
        thread(world);
        var registry=CityRegistryState.lookup(world);
        var city=registry==null?null:registry.residentOwner(resident.getUuid());
        if(city==null||!enabled(world,city.id())||world.getEntity(resident.getUuid())!=resident
                ||!city.contains(resident.getBlockPos())||registry.knownPublicPoint(resident.getUuid())==null)return;
        EmeraldLaborState.get(world).reviewFood(city.id(),world.getTime(),FoodTrigger.ARRIVED);
        get(world.getServer()).event(Map.of("stage","public-point-arrival","resident",resident.getUuid().toString(),
                "city",city.id().toString(),"economicReceipt",false));
    }
    public static void mealConsumed(ServerWorld world,UUID city,VillagerEntity resident) {
        var state=EmeraldLaborState.lookup(world);
        if(state==null||!state.enabled(city))return;
        var id=resident.getUuid();
        var request=state.foodRequest(city,id,world.getTime());
        var receipt=new LinkedHashMap<String,Object>();
        receipt.put("stage","meal-consumed");
        receipt.put("city",city.toString());
        receipt.put("resident",id.toString());
        receipt.put("meals",((ResidentFoodAccess)resident).jev$foodState().meals());
        if(request!=null&&state.foodOutcome(request.id(),city,id,world.getTime(),"ATE",0,0,"meal-observed"))
            receipt.put("foodRequest",request.id().toString());
        get(world.getServer()).event(receipt);
    }

    public static void expressRequest(ServerWorld world,VillagerEntity resident,UUID city,String kind) {
        thread(world);var registry=CityRegistryState.lookup(world);var owner=registry==null?null:registry.residentOwner(resident.getUuid());
        if(owner==null||!owner.id().equals(city)||personalRequestFacts(world,resident)==null)
            throw new IllegalStateException("economy-public-request-expired");
        var request=EmeraldLaborState.get(world).express(city,resident.getUuid(),kind,world.getTime());
        var service=get(world.getServer());service.unobservedRequests.add(request.id());
        service.unobservedRequests.removeIf(id->EmeraldLaborState.get(world).publicRequest(id)==null);
        service.event(Map.of("stage","resident-request","request",request.publicView(),"decisionProvider","jev","economicReceipt",false));
    }
    public static Map<String,Object> enable(ServerWorld world, String name, boolean on) {
        thread(world); var registry = CityRegistryState.lookup(world);
        var city = registry == null ? null : registry.find(name);
        if (city == null || !registry.writable()
                || on && (!city.foodEnabled() || city.leader() == null))
            throw new IllegalArgumentException("economy-labor-city-chief-required");
        var accounts = EmeraldAccountRegistryState.lookup(world);
        if (on && (accounts == null || !accounts.writable() || accounts.treasury(city.id()) == null))
            throw new IllegalArgumentException("economy-labor-treasury-required");
        EmeraldLaborState.get(world).enable(city.id(), on);
        var service = get(world.getServer());
        if (on) VillageChiefService.get(world.getServer()).mode(true);
        else service.invalidateCity(world, city.id());
        return inspect(world);
    }
    private void invalidateCity(ServerWorld world, UUID city) {
        if(procurement.forCity(city))procurement.finish(world,"city-disabled");
        if (chiefPending != null && chiefPending.city().equals(city)) { chiefPending.answer().cancel(true); chiefPending = null; }
        if (workerPending != null && workerPending.city.equals(city)) { var p=workerPending;workerPending=null;cancelPurchase(p);if(p.answer!=null)p.answer.cancel(true); }
        if (reviewPending != null && reviewPending.proposal.city.equals(city)) { if(reviewPending.answer!=null)reviewPending.answer.cancel(true); cancelPurchase(reviewPending.proposal); reviewPending=null; }
        if(surveyPending!=null&&surveyPending.city.equals(city))finishSurvey("disabled");
        if(grantPending!=null&&grantPending.city.equals(city))finishGrant(world,grantPending,"CANCELLED","disabled");
        var state = EmeraldLaborState.get(world);
        for (var c : state.contracts()) if (c.city().equals(city) && !c.terminal() && c.stage() != Stage.OWED)
            state.put(c.phase(Stage.CANCELLED,c.produced(),c.delivered(),"disabled"));
    }
    public static boolean active(ServerWorld world, UUID id, UUID worker) {
        var state = EmeraldLaborState.lookup(world); var c = state == null ? null : state.contract(id);
        return c != null && state.enabled(c.city()) && c.worker().equals(worker)
                && (c.stage() == Stage.HARVESTING || c.stage() == Stage.DELIVERY);
    }
    /** Walking consent is transient and grants no money/stock access. */
    public static boolean purchaseActive(ServerWorld world, UUID token, UUID worker) {
        var service=SERVICES.get(world.getServer());var p=service==null?null:service.workerPending;
        return service!=null&&!service.closed&&p!=null&&p.contract==null&&p.step==Step.APPROACH
                &&p.purchaseToken.equals(token)&&p.worker.getUuid().equals(worker)&&enabled(world,p.city);
    }
    /** Exact original proposal and deadline, checked before retiring an actor's own commute. */
    public static boolean purchaseActive(ServerWorld world,UUID token,UUID worker,UUID city,UUID chief,BlockPos barrel) {
        if(!purchaseActive(world,token,worker))return false;
        var p=SERVICES.get(world.getServer()).workerPending;
        return p.city.equals(city)&&p.chief.getUuid().equals(chief)&&p.treasury.barrelPos().equals(barrel)
                &&world.getTime()>=p.openedTick&&world.getTime()-p.openedTick<400
                &&System.nanoTime()-p.openedAt<TimeUnit.SECONDS.toNanos(20);
    }
    private static WorkerPending purchaseProposal(EmeraldLaborService service) {
        return service==null?null:service.workerPending!=null?service.workerPending:
                service.reviewPending==null?null:service.reviewPending.proposal;
    }
    /** Arrival permits a bounded conversation, never payment or a renewed trip. */
    public static boolean purchaseInteractionActive(ServerWorld world, UUID token, UUID worker) {
        var service=SERVICES.get(world.getServer());var p=purchaseProposal(service);
        return service!=null&&!service.closed&&p!=null&&p.contract==null
                &&p.purchaseToken.equals(token)&&p.worker.getUuid().equals(worker)&&enabled(world,p.city)
                &&world.getTime()>=p.openedTick&&world.getTime()-p.openedTick<400
                &&System.nanoTime()-p.openedAt<TimeUnit.SECONDS.toNanos(20);
    }
    public static void purchaseInteractionFinished(ServerWorld world, UUID token, UUID worker,
            String result,String diagnostic) {
        thread(world);var service=SERVICES.get(world.getServer());var p=purchaseProposal(service);
        if(p==null||p.contract!=null||!p.purchaseToken.equals(token)||!p.worker.getUuid().equals(worker))return;
        service.purchaseEvent(p,Map.of("stage","purchase-interaction","result",result,"diagnostic",diagnostic,
                "decisionProvider",p.navigationProbe?"admin-test":"jev","economicReceipt",false));
        if("cancelled".equals(result))return;
        service.failProposal(world,p,new IllegalStateException("economy-purchase-interaction-"+diagnostic));
        if(service.workerPending==p)service.workerPending=null;
        if(service.reviewPending!=null&&service.reviewPending.proposal==p)service.reviewPending=null;
    }
    /** Only the default-off OP probe may execute Java navigation without a remote client. */
    public static boolean purchaseModeAllowed(ServerWorld world, UUID city, UUID worker) {
        if (VillageChiefService.get(world.getServer()).remoteMode()) return true;
        var service=SERVICES.get(world.getServer());var p=purchaseProposal(service);
        return service!=null&&!service.closed&&p!=null&&p.navigationProbe&&p.contract==null
                &&p.city.equals(city)&&p.worker.getUuid().equals(worker)&&enabled(world,city);
    }
    public static void purchaseFinished(ServerWorld world, UUID token, UUID worker, String result,
            String diagnostic, long elapsedTicks) {
        thread(world);var service=SERVICES.get(world.getServer());var p=service==null?null:service.workerPending;
        if(p==null||p.contract!=null||p.step!=Step.APPROACH||!p.purchaseToken.equals(token)||!p.worker.getUuid().equals(worker))return;
        service.purchaseEvent(p,Map.of("stage","purchase-navigation","result",result,"diagnostic",diagnostic,
                "elapsedTicks",elapsedTicks,"decisionProvider",p.navigationProbe?"admin-test":"jev","economicReceipt",false));
        if(p.navigationProbe){
            if(p.interactionProbe&&"arrived".equals(result))p.step=Step.REPLY;
            else service.workerPending=null;
            return;
        }
        EmeraldEconomyState.get(world).recordFeedback(p.city,world.getTime(),p.carrots,p.price,
                "arrived".equals(result)?"NAVIGATION_ARRIVED":"NAVIGATION_UNAVAILABLE",quoteOrigin(p));
        if("arrived".equals(result))p.step=Step.REPLY;
        else {service.lastError="economy-purchase-navigation-unavailable";failedSale(world,p);service.workerPending=null;}
    }
    private static void cancelPurchase(WorkerPending p) {
        if(p.contract==null)((VillagerDebugAccess)p.worker).jev$cancelPurchaseApproach(p.purchaseToken);
    }
    /** Package-private, reachable only through the opt-in admin test entry. */
    static Map<String,Object> approachProbe(ServerWorld world, UUID city, VillagerEntity chief,
            VillagerEntity worker, Account treasury, Account wallet, boolean interaction) {
        thread(world);var service=get(world.getServer());
        if(service.closed||service.chiefPending!=null||service.workerPending!=null||service.reviewPending!=null||service.grantPending!=null
                ||!enabled(world,city))
            throw new IllegalStateException("economy-purchase-navigation-unavailable");
        var p=new WorkerPending(city,chief,worker,treasury,wallet,null,1,1,0,world.getTime(),
                image(EmeraldAccountService.paymentInventory(world,wallet)),image(observedTreasuryInventory(world,chief,treasury)));
        p.navigationProbe=true;p.interactionProbe=interaction;p.step=Step.APPROACH;service.workerPending=p;
        try {
            var navigation=worker.getNavigation();
            var beforePath=navigation.getCurrentPath();var beforeTarget=navigation.getTargetPos();
            var debug=(VillagerDebugAccess)worker;
            boolean preview=debug.jev$canPurchaseApproach(city,chief.getUuid(),treasury.barrelPos());
            preview &= debug.jev$canPurchaseApproach(city,chief.getUuid(),treasury.barrelPos());
            boolean pathPreserved=beforePath==navigation.getCurrentPath();
            boolean targetPreserved=java.util.Objects.equals(beforeTarget,navigation.getTargetPos());
            if(!((VillagerDebugAccess)worker).jev$assignPurchaseApproach(p.purchaseToken,p.city,p.chief.getUuid(),treasury.barrelPos()))
                throw new IllegalStateException("economy-purchase-navigation-unavailable");
            return Map.of("decisionProvider","admin-test","economicReceipt",false,"navigationToken",p.purchaseToken.toString(),
                    "previewAvailable",preview,"previewPreservedLivePath",pathPreserved,"previewPreservedLiveTarget",targetPreserved,
                    "hadLivePath",beforePath!=null,"beforeTarget",String.valueOf(beforeTarget));
        } catch (RuntimeException rejected) {
            if(service.workerPending==p)service.workerPending=null;
            cancelPurchase(p);throw rejected;
        }
    }
    /** Called by the existing appointed city chief instead of its legacy food planner. */
    public static void planChief(VillagerEntity chief) {
        if (!(chief.getWorld() instanceof ServerWorld world) || world != world.getServer().getOverworld()) return;
        get(world.getServer()).plan(world, chief);
    }
    // A price can be discussed while a personal food question is in flight. No concurrent consent.
    static boolean quotePreviewAllowed(String busy) {
        return busy==null||"choice.foodPlanOffer".equals(busy)||"choice.foodRequestOffer".equals(busy)
                ||"choice.contactOffer".equals(busy);
    }

    private void plan(ServerWorld world, VillagerEntity chief) {
        if(closed||!world.getServer().getTickManager().shouldTick()||world.getServer().getTickManager().isSprinting())return;
        try{observeNearby(world,chief);}catch(RuntimeException unavailable){lastError=safe(unavailable);}
        if (procurement.active() || chiefPending != null || workerPending != null || reviewPending != null || grantPending != null || !CityFoodScope.leaderAvailable(chief)
                ||((VillagerDebugAccess)chief).jev$personalFoodChoiceBusy()||((VillagerDebugAccess)chief).jev$chiefSurveyActive()||((VillagerDebugAccess)chief).jev$publicContactBusy()
                ||surveyPending!=null&&surveyPending.chief==chief||privateConversationBusy(world,chief.getUuid())) return;
        LiveObservation attempted=null;long attemptedRevision=-1;
        try {
            var cities = CityRegistryState.lookup(world); var city = cities == null ? null : cities.residentOwner(chief.getUuid());
            var state = EmeraldLaborState.lookup(world);
            if (city == null || state == null || !state.enabled(city.id()) || !chief.getUuid().equals(city.leader())
                    || !city.contains(chief.getBlockPos())) return;
            var live=observationFor(world,city,chief,state);
            if(!live.due(world.getTime(),state.next(city.id())))return;
            var chiefService = VillageChiefService.get(world.getServer());
            if (!chiefService.availableLabor()) return;
            var registry = EmeraldAccountRegistryState.lookup(world);
            var treasury = registry == null ? null : registry.treasury(city.id());
            if(treasury==null)return;
            attempted=live;attemptedRevision=live.revision();
            var surveyAccess=(VillagerDebugAccess)chief;
            var surveyCapture=surveyPending==null?surveyAccess.jev$chiefSurveyCapture(city.id()):null;
            var surveys=surveyCapture==null?List.<CityChiefSurvey.Target>of():surveyCapture.targets();
            boolean stockObserved=canObserveTreasury(world,chief,treasury);
            // No remote container read, even for a zero/empty fallback or a stock comparison image.
            var stock=stockObserved?observedTreasuryInventory(world,chief,treasury):null;
            long cash=stockObserved?EmeraldAccountService.countEmeralds(stock).emeraldCount():0;
            int carrots=stockObserved?ResidentFoodState.carrots(stock):0;
            observeAssets(world,city,chief,treasury,stock,live);attemptedRevision=live.revision();
            var funding=state.observation(city.id(),AssetKind.TREASURY,treasury.barrelPos());
            if(!validObservedAsset(world,city,treasury,funding))funding=null;
            long owed=state.contracts().stream().filter(c->c.city().equals(city.id())&&c.stage()==Stage.OWED).mapToLong(Contract::wage).sum();
            int wageLimit = observedWageLimit(world,city.id(),funding);
            int fieldObservationChecks=0,matureObservationChecks=0,commuteChecks=0;
            var farms = new ArrayList<Farm>(); var buyers = new ArrayList<VillagerEntity>();var recipients=new ArrayList<VillagerEntity>();var grantLimits=new ArrayList<Integer>();
            var personalAccounts=registry.forCity(city.id()).stream().filter(a->a.kind()==Kind.PERSONAL).toList();
            var orderedOwners=state.candidateOrder(city.id(),personalAccounts.stream().map(Account::ownerId).toList());
            var byOwner=new HashMap<UUID,Account>();for(var account:personalAccounts)byOwner.put(account.ownerId(),account);
            // Capture only returns of the original short-circuit checks. This is never model input.
            var readinessRows=new ArrayList<Map<String,Object>>();int traversedOwners=0;
            var foodBlocks=new ArrayList<Map<String,Object>>();
            int deferredResidents=0;
            boolean observedResources=stockObserved||funding!=null;
            boolean economyChecked=observedResources;
            boolean economyAvailable=observedResources&&EmeraldDecisionService.available(world);
            if(economyAvailable)for (var owner : orderedOwners) {var account=byOwner.get(owner);traversedOwners++;
                if(account.kind()!=Kind.PERSONAL){candidateReadiness(world,city.id(),treasury.barrelPos(),readinessRows,traversedOwners,owner,"personal-account",true);continue;}
                if(!(world.getEntity(account.ownerId()) instanceof VillagerEntity worker)){candidateReadiness(world,city.id(),treasury.barrelPos(),readinessRows,traversedOwners,owner,"loaded-villager",true);continue;}
                var access=(VillagerDebugAccess)worker;
                String busy=access.jev$personalFoodChoiceBlocker();
                if(busy!=null||actorSurveyBusy(world,owner)){
                    boolean personal=busy!=null;
                    if(((personal&&quotePreviewAllowed(busy))||access.jev$publicContactActive())
                            &&chief.squaredDistanceTo(worker)<=24*24&&CityFoodScope.visibleResident(world,chief,worker))
                        deferredResidents++;
                    if(foodBlocks.size()<16)foodBlocks.add(Map.of("resident",owner.toString(),"guard",personal?busy:"route-or-survey"));
                    if(!personal||!quotePreviewAllowed(busy)||surveyBusy(world,owner,true)){
                        candidateReadiness(world,city.id(),treasury.barrelPos(),readinessRows,traversedOwners,owner,personal?"personal-food-idle":"survey-idle",true);
                        continue;
                    }
                }
                if(privateConversationBusy(world,worker.getUuid())){candidateReadiness(world,city.id(),treasury.barrelPos(),readinessRows,traversedOwners,owner,"private-conversation-idle",true);continue;}
                if(chief.squaredDistanceTo(worker)>24*24){candidateReadiness(world,city.id(),treasury.barrelPos(),readinessRows,traversedOwners,owner,"chief-range",true);continue;}
                if(!CityFoodScope.visibleResident(world,chief,worker)){candidateReadiness(world,city.id(),treasury.barrelPos(),readinessRows,traversedOwners,owner,"visible-resident",true);continue;}
                if(!CityFoodScope.authorized(world,city.id(),chief.getUuid(),worker,treasury.barrelPos(),null)){candidateReadiness(world,city.id(),treasury.barrelPos(),readinessRows,traversedOwners,owner,"authorized",true);continue;}
                var inventory=EmeraldAccountService.paymentInventory(world, account);
                // Labor-only failures must still reach the original buyer and grant checks below.
                if(busy!=null)candidateReadiness(world,city.id(),treasury.barrelPos(),readinessRows,traversedOwners,owner,"personal-food-idle",true);
                else if(worker==chief)candidateReadiness(world,city.id(),treasury.barrelPos(),readinessRows,traversedOwners,owner,"other-worker",true);
                else if(wageLimit<=0)candidateReadiness(world,city.id(),treasury.barrelPos(),readinessRows,traversedOwners,owner,"positive-observed-wage",true);
                else if(state.cityBusy(city.id()))candidateReadiness(world,city.id(),treasury.barrelPos(),readinessRows,traversedOwners,owner,"city-labor-idle",true);
                else if(farms.size()>=8)candidateReadiness(world,city.id(),treasury.barrelPos(),readinessRows,traversedOwners,owner,"farm-window-space",true);
                else {
                    candidateReadiness(world,city.id(),treasury.barrelPos(),readinessRows,traversedOwners,owner,"farm-window-space",false);
                    AssetObservation privateCrop=null,yieldCrop=null;
                    for(var crop:city.carrotPlots()){
                        var seen=state.observation(city.id(),AssetKind.FIELD,crop);
                        fieldObservationChecks++;
                        boolean valid=validObservedAsset(world,city,treasury,seen);
                        if(!valid){LaborCandidateTrace.observed(world,owner,city.id(),crop,treasury.barrelPos(),"field.validObservation",true,valid,null);continue;}
                        boolean mature=seen.matureCarrots();LaborCandidateTrace.observed(world,owner,city.id(),crop,treasury.barrelPos(),"field.matureCarrots",!mature,valid,mature);
                        if(!mature)continue;
                        matureObservationChecks++;
                        if(privateCrop==null){commuteChecks++;if(((VillagerDebugAccess)worker).jev$canLaborCommute(city.id(),chief.getUuid(),crop,treasury.barrelPos(),SeedSource.PRIVATE_SEED))privateCrop=seen;}
                        if(yieldCrop==null){commuteChecks++;if(((VillagerDebugAccess)worker).jev$canLaborCommute(city.id(),chief.getUuid(),crop,treasury.barrelPos(),SeedSource.HARVEST_YIELD))yieldCrop=seen;}
                        if(privateCrop!=null&&yieldCrop!=null)break;
                    }
                    if(privateCrop!=null||yieldCrop!=null)farms.add(new Farm(worker,account,privateCrop,yieldCrop,funding));
                }
                // A distant resident must separately consent to walking, then consent to a trade.
                // Leave active contract cargo alone; final sale still checks live distance/inventory.
                boolean delivering=state.contracts().stream().anyMatch(c->c.worker().equals(worker.getUuid())
                        && (c.stage()==Stage.HARVESTING||c.stage()==Stage.DELIVERY));
                if (carrots > 0 && buyers.size() < 8 && !delivering
                        && worker.getPos().squaredDistanceTo(Vec3d.ofCenter(treasury.barrelPos())) <= 24*24
                        && CityFoodScope.visible(world,worker,treasury.barrelPos())
                        && EmeraldLaborChoices.canBid(inventory)) buyers.add(worker);
                if(carrots>0&&!delivering&&recipients.size()<8&&busy==null){
                    String blocker=previewGrant(world,city.id(),chief,worker,treasury.barrelPos());
                    if(blocker!=null) {
                        if(foodBlocks.size()<16)foodBlocks.add(Map.of("resident",owner.toString(),"grantGuard",blocker));
                        continue;
                    }
                    int max=maxGrant(inventory,stock,Math.min(64,carrots));
                    if(max>0){recipients.add(worker);grantLimits.add(max);}
                }
            }
            var recentRequests=state.latestRequests(city.id(),orderedOwners);
            var noticeCapture=captureNoticePosting(world,city,chief,treasury,funding);
            if (farms.isEmpty() && buyers.isEmpty()&&recipients.isEmpty()&&surveys.isEmpty()&&noticeCapture==null&&!state.hasUncapturedLatestRequest(city.id(),orderedOwners,unobservedRequests)) {
                surveyAccess.jev$commitChiefSurveyCapture(surveyCapture,true);return;
            }
            var obs = new LinkedHashMap<String,Object>(); obs.put("schema",SCHEMA);obs.put("candidateWindow",LaborSnapshot.CANDIDATE_WINDOW_MEANING);
            obs.put("surveyWindow",surveyCapture==null?null:surveyCapture.window().publicView());
            obs.put("recentPublicRequests",recentRequests.stream().map(PublicRequest::publicView).toList());
            obs.put("publicRequestMeaning","Voluntary requests to hear terms only; not consent, jobs, stock, priority, or permission. Legacy PLANNED is not service. QUOTED and GRANT_OFFER require separate agreement. TRADED and GRANTED are deliveries. mealTick records a separate meal of unknown origin when observed.");
            obs.put("stockObserved",stockObserved);obs.put("treasuryEmeralds",stockObserved?cash:null); obs.put("publicCarrots",stockObserved?carrots:null); obs.put("registeredLivingResidents",city.living());
            obs.put("earnedWagesOwed",owed);
            obs.put("lastObservedTreasury",funding==null?null:funding.view(world.getTime()));
            obs.put("conditionalLaborPolicy",EmeraldLaborChoices.observedLaborPolicy());
            obs.put("currentCandidates",Map.of("laborOffer",!farms.isEmpty(),"publicSale",!buyers.isEmpty(),"publicGrant",!recipients.isEmpty(),"survey",!surveys.isEmpty()));
            obs.put("publicSaleCashFlow","SELL: public carrots to consenting buyer; buyer Emeralds to treasury only at settlement. Needs public stock/buyer, not treasury cash/job.");
            obs.put("dayTicks",ResidentFoodState.DAY_TICKS);obs.put("laborTime",laborTimeContext(world.getTimeOfDay()));
            var ownHunger=ResidentHungerObservation.capture(world,chief);
            obs.put("chiefOwnHunger",ownHunger==null?null:Map.of("pendingTicks",ownHunger.pendingEligibleTicks(),"damageInTicks",ownHunger.eligibleTicksUntilDamage(),"difficulty",ownHunger.difficulty().name()));
            obs.put("chiefOwnHealthHp",chief.getHealth());
            obs.put("carrotsPerAdultMeal",1);
            obs.put("publicFoodAccess","Separate voluntary paid purchase or explicit GRANT with recipient consent; WAIT feeds nobody.");
            var grants=state.grants(city.id());obs.put("recentPublicFoodGrants",grants.stream().skip(Math.max(0,grants.size()-8)).map(FoodGrant::publicView).toList());
            var evidence=stockObserved?CityFoodObservation.captureEvidence(world,city,chief):null;
            var demand=evidence==null?null:evidence.demand();
            var foodAccess=new LinkedHashMap<>(state.foodAccess(city.id(),world.getTime(),deferredResidents,demand));
            if(evidence!=null)foodAccess.putAll(evidence.localFoodAccess());
            if(evidence!=null&&evidence.nextMealShortfall()!=null)foodAccess.put("nextMealShortfall",evidence.nextMealShortfall());
            obs.put("foodAccess",foodAccess);
            var previousVisit=live.recentFieldVisit(world.getTime());
            if(!previousVisit.isEmpty())obs.put("lastFieldVisit",previousVisit);
            if(stockObserved){
            var reports=new LinkedHashMap<String,Object>();
            reports.put("complete",demand.complete());reports.put("adultResidents",demand.adultResidents());
            reports.put("unknownResidents",demand.unknownResidents());
            reports.put("reportedConsumableCarrots",demand.personalConsumable());
            reports.put("pendingMeals",demand.pendingMeals());reports.put("oldestReportAgeTicks",demand.oldestReportAge());
            reports.put("publicPortions",demand.publicFoodPortions());
            reports.put("privatePortionsNotAllocated",demand.personalFoodPortions());
            reports.put("pendingWithoutOwnMeal",demand.pendingResidentsWithoutOwnMeal());
            reports.put("minimumUncoveredMeals",demand.minimumUncoveredMeals());
            obs.put("foodReports",reports);
            }else obs.put("foodReports",null);
            obs.put("unfinishedContracts",state.contracts().stream().filter(c->c.city().equals(city.id())&&!c.terminal())
                    .map(c->Map.of("stage",c.stage().name(),"wage",c.wage(),"remainingDelivery",c.remaining())).toList());
            var completed=state.contracts().stream().filter(c->c.city().equals(city.id())&&c.stage()==Stage.PAID).toList();
            obs.put("recentCompletedContracts",completed.stream().skip(Math.max(0,completed.size()-8))
                    .map(c->Map.of("resident",CityFoodWorkFeedback.residentAlias(city.id(),c.worker()),
                            "wage",c.wage(),"grossHarvest",c.produced(),"seedCost",1,"netDelivered",c.delivered(),"seedSource",c.seedSource().name())).toList());
            var recent=state.contracts().stream().filter(c->c.city().equals(city.id())).toList();
            obs.put("recentContractReplies",recent.stream().skip(Math.max(0,recent.size()-8))
                    .map(c->Map.of("resident",CityFoodWorkFeedback.residentAlias(city.id(),c.worker()),
                            "wage",c.wage(),"stage",c.stage().name(),"actuallyDelivered",c.delivered(),"outcome",c.outcome(),"seedSource",c.seedSource().name())).toList());
            obs.put("recentUndeliveredProposals",state.recentUndeliveredProposals(city.id(),chief.getUuid(),world.getTime()));
            obs.put("recentPublicNoticeResults",state.recentNoticeReceipts(city.id(),chief.getUuid(),null,world.getTime()));
            var ownNotice=state.notice(city.id());obs.put("publicLaborNotice",ownNotice!=null&&ownNotice.chief().equals(chief.getUuid())?ownNotice.view():null);
            if(noticeCapture!=null){
                obs.put("noticeAtPoint",true);
                var options=new ArrayList<Map<String,Object>>();for(int i=0;i<noticeCapture.options().size();i++){
                    var option=noticeCapture.options().get(i);options.add(Map.of("id","n"+i,"wageLimit",observedWageLimit(world,city.id(),option.funds()),
                            "seedSource",option.seedSource().name(),"fieldObservation",option.field().view(world.getTime())));
                }obs.put("noticeOptions",List.copyOf(options));
            }
            var money = EmeraldPaymentState.lookup(world); var totals = money == null ? new EmeraldPaymentState.Totals(0,0) : money.totals(treasury.accountId());
            obs.put("treasuryIncome",totals.income()); obs.put("treasuryExpense",totals.expense());
            var market = EmeraldEconomyState.lookup(world);
            obs.put("recentFoodTrades",market == null ? List.of() : market.marketHistory(city.id()));
            obs.put("recentPublicQuoteResponses",market == null ? List.of() : market.marketFeedback(city.id()));
            obs.put("marketSettlementEvidence",(market==null?new EmeraldEconomyState():market).settlementEvidence(city.id()));
            obs.put("farmReport",farmReport(world,city,chief));
            obs.put("futureHarvestForecast","Unknown forecast/yield. Each observed mature plot yields once with one seed cost; damaged soil needs repair.");
            obs.put("farmJob",Map.of("job","harvest and replant one mature carrot plot; deposit only its net new carrots","seedCost",1));
            obs.put("farmCandidates",java.util.stream.IntStream.range(0,farms.size())
                    .mapToObj(i->Map.of("id","f"+i,"distance",chief.distanceTo(farms.get(i).worker()))).toList());
            obs.put("farmCandidateMeaning","Conditional two-leg proposals based on actual past local sight. Current resources unknown; recheck on arrival. Empty is not absent farmers or refusal.");
            var buyerCandidates=new ArrayList<LaborSnapshot.BuyerCandidate>();
            for(int i=0;i<buyers.size();i++) {
                var buyer=buyers.get(i);var nutrition=CityFoodObservation.visibleNutrition(world,city,chief,buyer);
                String workerAlias=null;
                for(int j=0;j<farms.size();j++)if(farms.get(j).worker()==buyer){workerAlias="f"+j;break;}
                buyerCandidates.add(new LaborSnapshot.BuyerCandidate("b"+i,Math.min(64,carrots),
                        nutrition==null?null:new LaborSnapshot.FoodReport(nutrition.consumableCarrots(),nutrition.pendingMeal()),workerAlias,buyer==chief,
                        visibleResident(world,city,chief,buyer)));
            }
            obs.put("recentPublicCarrotPurchases",EmeraldEconomyState.get(world).publicPurchases(city.id()));
            var visibleMeals=new LinkedHashMap<String,Boolean>();
            var people=new LinkedHashSet<VillagerEntity>();
            for(var farm:farms)people.add(farm.worker());
            people.addAll(buyers);
            people.addAll(recipients);
            for(var person:people){
                var food=CityFoodObservation.visibleFoodPortions(world,city,chief,person);
                if(food!=null)visibleMeals.put(CityFoodWorkFeedback.residentAlias(city.id(),person.getUuid()),
                        food.consumableFoodPortions()>0);
            }
            obs.put("hasOwnMeal",Collections.unmodifiableMap(visibleMeals));
            var snapshot = new LaborSnapshot(Collections.unmodifiableMap(obs),
                    java.util.stream.IntStream.range(0,farms.size()).mapToObj(i->new LaborSnapshot.Candidate("f"+i,wageLimit,
                            visibleResident(world,city,chief,farms.get(i).worker()),farms.get(i).privateCrop()!=null,farms.get(i).yieldCrop()!=null,candidateTerms(world,farms.get(i)))).toList(),
                    buyerCandidates,null,java.util.stream.IntStream.range(0,recipients.size())
                            .mapToObj(i->new LaborSnapshot.GrantCandidate("g"+i,grantLimits.get(i),visibleResident(world,city,chief,recipients.get(i)),recipients.get(i)==chief)).toList(),surveys.stream().map(CityChiefSurvey.Target::observation).toList());
            var answer = chiefService.requestLabor(snapshot); if (answer == null) return;
            var displayed=state.capturedPage(city.id(),recentRequests,world.getTime());
            var reviewedRequests=displayed.stream().map(PublicRequest::id).toList();
            chiefPending = new ChiefPending(world,cities.knowledgeEpoch(city.id()),city.id(),chief,treasury,List.copyOf(farms),List.copyOf(buyers),List.copyOf(recipients),world.getTime(),System.nanoTime(),stockObserved?image(stock):null,answer,displayed,List.copyOf(surveys),stockObserved,noticeCapture);
            surveyAccess.jev$commitChiefSurveyCapture(surveyCapture,false);
            state.candidateWindowReserved(city.id(),orderedOwners);
            unobservedRequests.removeAll(reviewedRequests);
            state.defer(city.id(),world.getTime()+THINK_TICKS);
            boolean outstanding=(int)foodAccess.get("activeFoodRequests")>0||demand!=null&&demand.pendingMeals()>0;
            if(deferredResidents>0&&(carrots>0||wageLimit>0))state.reviewFood(city.id(),world.getTime(),FoodTrigger.DEFERRED);
            else if(outstanding||farms.isEmpty()&&wageLimit>0&&matureObservationChecks>0)state.reviewFood(city.id(),world.getTime(),FoodTrigger.OUTSTANDING);
            if(state.hasUncapturedLatestRequest(city.id(),orderedOwners,unobservedRequests))
                state.reviewFood(city.id(),world.getTime(),FoodTrigger.DEFERRED);
            var requested=new LinkedHashMap<String,Object>(Map.of("stage","chief-request","windowStatus","reserved-snapshot-not-http","laborTime",snapshot.observation().get("laborTime"),"farmCandidates",farms.size(),"workers",snapshot.workers(),"buyers",buyers.size(),
                    "grantRecipients",snapshot.recipients(),"surveys",snapshot.surveys(),"stockObserved",stockObserved,"buyerFood",buyerCandidates.stream().map(c->{var view=new LinkedHashMap<String,Object>();
                        view.put("id",c.alias());view.put("self",c.self());view.put("worker",c.workerAlias());view.put("resident",c.resident());
                        view.put("food",c.food()==null?null:Map.of("consumableCarrots",c.food().consumableCarrots(),"pendingMeal",c.food().pendingMeal()));
                        return Collections.unmodifiableMap(view);}).toList()));
            requested.put("lastObservedTreasury",obs.get("lastObservedTreasury"));
            var qualification=new LinkedHashMap<String,Object>();qualification.put("positiveObservedWageAvailable",wageLimit>0);
            qualification.put("fieldObservationChecks",fieldObservationChecks);qualification.put("commuteChecks",commuteChecks);
            qualification.put("matureObservationFound",fieldObservationChecks==0?null:matureObservationChecks>0);
            qualification.put("eligibleCandidates",farms.size());qualification.put("individualFirstFailure","unknown");
            qualification.put("meaning","Captured existing preview results only; unchecked layers are unknown, no candidate is not model refusal.");
            var readiness=new LinkedHashMap<String,Object>();
            readiness.put("scope","operator-only-current-capture");readiness.put("captureTick",chiefPending.tick());
            readiness.put("loop",economyAvailable?"entered":"notEntered");
            readiness.put("outerCheckedThrough",economyChecked?"economic-decisions-available":"observed-stock-or-funding");
            readiness.put("outerResult",economyAvailable?"pass":"blocked");
            readiness.put("outerFirstBlockingGuard",economyAvailable?null:economyChecked?"economic-decisions-available":"observed-stock-or-funding");
            readiness.put("economicAvailability",economyChecked?(economyAvailable?"pass":"blocked"):"notChecked");
            readiness.put("traversed",traversedOwners);readiness.put("retained",readinessRows.size());readiness.put("omitted",traversedOwners-readinessRows.size());
            readiness.put("coverage",!economyAvailable?"notEntered":traversedOwners>readinessRows.size()?"partial":"complete");
            readiness.put("guardOrder",List.of("personal-account","loaded-villager","personal-food-idle","survey-idle","private-conversation-idle",
                    "chief-range","visible-resident","authorized","payment-inventory","other-worker","positive-observed-wage","city-labor-idle","farm-window-space"));
            readiness.put("rows",List.copyOf(readinessRows));
            readiness.put("meaning","Actual checked prefix only; remainingPreField after a block is notChecked. Unrecorded/downstream facts unknown; field entry is not eligibility or permission.");
            qualification.put("candidateReadiness",Collections.unmodifiableMap(readiness));
            requested.put("foodAccess",foodAccess);
            requested.put("foodChecks",List.copyOf(foodBlocks));
            requested.put("laborQualification",Collections.unmodifiableMap(qualification));event(Collections.unmodifiableMap(requested));
        } catch (RuntimeException unavailable) { lastError = safe(unavailable); }
        finally{if(attempted!=null)attempted.attempted(attemptedRevision);}
    }
    private static void candidateReadiness(ServerWorld world,UUID city,BlockPos store,List<Map<String,Object>> rows,int traversed,UUID owner,String guard,boolean blocked){
        LaborCandidateTrace.observed(world,owner,city,null,store,guard,blocked,null,null);
        if(traversed>8)return;
        var row=new LinkedHashMap<String,Object>();row.put("residentId",owner.toString());
        row.put("checkedThrough",guard);row.put("checkedResult",blocked?"blocked":"pass");
        row.put("firstBlockingGuard",blocked?guard:null);row.put("remainingPreField",blocked?"notChecked":"none");
        row.put("fieldPhase",blocked?"notChecked":"entered");row.put("downstreamReadiness","unknown");
        rows.add(Collections.unmodifiableMap(row));
    }
    private static LaborSnapshot.Resident visibleResident(ServerWorld world,CityRegistryState.City city,
            VillagerEntity chief,VillagerEntity resident) {
        if(!CityFoodScope.visibleResident(world,chief,resident))return null;
        var nutrition=CityFoodObservation.visibleNutrition(world,city,chief,resident);
        return new LaborSnapshot.Resident(CityFoodWorkFeedback.residentAlias(city.id(),resident.getUuid()),
                nutrition==null?null:new LaborSnapshot.FoodReport(nutrition.consumableCarrots(),nutrition.pendingMeal()),resident.getHealth());
    }
    public static void tick(MinecraftServer server) {
        if(!server.getTickManager().shouldTick())return;
        var world = server.getOverworld(); var state = EmeraldLaborState.lookup(world); var service = SERVICES.get(server);
        if (service == null && state != null && state.anyEnabled()) service = get(server);
        if (service == null || service.closed) return;
        if (!service.resumed) { service.resumed = true; if (state != null) state.resumed(); }
        service.procurement.poll(world);service.pollSurvey();service.pollChief(world); service.pollWorker(world); service.pollReview(world);service.pollGrant(world);
        if(state!=null)service.tickNotices(world,state);
        if (state != null) service.fulfill(world,state);
    }
    // Preserve the exact request ID that existed at proposal capture. A newer request never
    // inherits an earlier sale, even if made by the same person before the reply arrived.
    private static UUID capturedAsk(ChiefPending p,VillagerEntity person){
        return EmeraldLaborState.capturedAsk(p.publicRequests(),person.getUuid(),p.tick());
    }

    private void pollChief(ServerWorld world) {
        var p = chiefPending; if (p == null || !p.answer().isDone()) return; chiefPending = null;
        UUID stagedContract = null;
        UndeliveredProposal selectedProposal = null;
        LaborAnswer.Action selectedNoticeAction=null;
        VillagerEntity foodTarget=null;
        String foodGuard=null;
        int foodQuantity=0,foodPrice=0;
        try {
            var a = p.answer().join();
            if(a.action()==LaborAnswer.Action.SELL||a.action()==LaborAnswer.Action.GRANT){
                foodTarget=(a.action()==LaborAnswer.Action.SELL?p.buyers():p.recipients()).get(a.workerIndex());
                foodQuantity=a.carrots();
                foodPrice=a.price();
                // Do not replace a resident's own request or route with the chief's proposal.
                // Wait within the original snapshot deadline, then recheck all live facts.
                var access=(VillagerDebugAccess)foodTarget;
                String choice=access.jev$personalFoodChoiceBlocker();
                if(choice!=null||access.jev$publicContactActive()){
                    foodGuard=choice!=null?choice:"contact.active";
                    if(quotePreviewAllowed(choice)&&world.getTime()>=p.tick()&&world.getTime()-p.tick()<180
                            && System.nanoTime()-p.started()<TimeUnit.SECONDS.toNanos(9)
                            && enabled(world,p.city())&&world.getEntity(foodTarget.getUuid())==foodTarget){
                        chiefPending=p;return;
                    }
                    throw new IllegalStateException("economy-recipient-busy");
                }
            }
            var cities=CityRegistryState.lookup(world);var city=cities==null?null:cities.residentOwner(p.chief().getUuid());
            if (world!=p.world()||p.chief().getWorld()!=world||!enabled(world,p.city())||!VillageChiefService.get(server).remoteMode()
                    ||city==null||!city.id().equals(p.city())||!p.chief().getUuid().equals(city.leader())||cities.knowledgeEpoch(p.city())!=p.epoch()
                    ||world.getEntity(p.chief().getUuid()) != p.chief()||((VillagerDebugAccess)p.chief()).jev$personalFoodChoiceBusy()||((VillagerDebugAccess)p.chief()).jev$publicContactBusy()
                    ||privateConversationBusy(world,p.chief().getUuid())
                    || !CityFoodScope.leaderAvailable(p.chief()) || world.getTime() < p.tick() || world.getTime()-p.tick()>200
                    || System.nanoTime()-p.started()>TimeUnit.SECONDS.toNanos(10))
                throw new IllegalStateException("economy-chief-observation-expired");
            event(Map.of("stage","chief-answer","action",a.action().name(),"reason",a.reason(),"model",a.model(),"wage",a.wage(),"carrots",a.carrots(),"price",a.price()));
            EmeraldLaborState.get(world).observedRequests(p.publicRequests().stream().map(PublicRequest::id).toList(),a.action()==LaborAnswer.Action.WAIT?"WAIT":"PLANNED",world.getTime());
            if (a.action() == LaborAnswer.Action.WAIT) return;
            if(a.action()==LaborAnswer.Action.PUBLISH_JOB||a.action()==LaborAnswer.Action.REPLACE||a.action()==LaborAnswer.Action.KEEP||a.action()==LaborAnswer.Action.WITHDRAW){
                selectedNoticeAction=a.action();
                applyNoticePosting(world,p,a);return;
            }
            if(a.action()==LaborAnswer.Action.SURVEY){
                if(surveyPending!=null)throw new IllegalStateException("economy-chief-survey-busy");
                var target=p.surveys().get(a.workerIndex());var token=UUID.randomUUID();
                if(!((VillagerDebugAccess)p.chief()).jev$assignChiefSurvey(p.city(),target,token)){
                    visitResult(world,p.city(),p.chief(),p.epoch(),target.purpose(),"unavailable");
                    throw new IllegalStateException("economy-chief-survey-unavailable");
                }
                surveyPending=new SurveyPending(p,token,target);surveyEvent(surveyPending,"accepted");return;
            }
            boolean laborOffer=a.action()==LaborAnswer.Action.OFFER||a.action()==LaborAnswer.Action.OFFER_YIELD;
            if(!laborOffer){
                if(!p.stockObserved()||!canObserveTreasury(world,p.chief(),p.treasury()))foodGuard="chief-store-observation";
                else if(!same(observedTreasuryInventory(world,p.chief(),p.treasury()),p.stock()))foodGuard="store-changed";
                if(foodGuard!=null)throw new IllegalStateException("economy-chief-observation-expired");
            }
            if(a.action()==LaborAnswer.Action.GRANT){
                var recipient=p.recipients().get(a.workerIndex());var wallet=EmeraldAccountRegistryState.lookup(world).personal(recipient.getUuid());
                requirePrivateConversationAvailable(world,p.chief().getUuid(),recipient.getUuid());
                foodGuard=wallet==null?"missing-account":previewGrant(world,p.city(),p.chief(),recipient,p.treasury().barrelPos());
                if(foodGuard==null&&a.carrots()>maxGrant(EmeraldAccountService.paymentInventory(world,wallet),
                        observedTreasuryInventory(world,p.chief(),p.treasury()),64))foodGuard="grant-capacity";
                if(foodGuard!=null)throw new IllegalStateException("economy-grant-candidate-changed");
                grantPending=new GrantPending(world,p.city(),p.chief(),recipient,p.treasury(),wallet,a.carrots());
                grantPending.foodRequest=capturedAsk(p,recipient);
                event(Map.of("stage","grant-proposal","proposal",grantPending.id.toString(),"recipient",CityFoodWorkFeedback.residentAlias(p.city(),recipient.getUuid()),"carrots",a.carrots(),"decisionProvider","deepseek","economicReceipt",false));
                try { submitGrant(world,grantPending); }
                catch(RuntimeException failed){lastError=safe(failed);finishGrant(world,grantPending,"CANCELLED",lastError);}
                return;
            }
            VillagerEntity worker; Account wallet; UUID contract = null; LaborEvidence evidence=null;
            if (a.action() == LaborAnswer.Action.OFFER || a.action() == LaborAnswer.Action.OFFER_YIELD) {
                var farm = p.farms().get(a.workerIndex()); worker = farm.worker(); wallet = farm.wallet();
                var seedSource=a.action()==LaborAnswer.Action.OFFER_YIELD?SeedSource.HARVEST_YIELD:SeedSource.PRIVATE_SEED;
                var observedCrop=a.action()==LaborAnswer.Action.OFFER_YIELD?farm.yieldCrop():farm.privateCrop();
                if(observedCrop==null)throw new IllegalStateException("economy-labor-seed-mode-unavailable");
                selectedProposal=new UndeliveredProposal(UUID.randomUUID(),p.city(),p.chief().getUuid(),worker.getUuid(),seedSource,a.wage(),p.tick(),world.getTime());
                requirePrivateConversationAvailable(world,p.chief().getUuid(),worker.getUuid());
                evidence=new LaborEvidence(observedCrop,farm.treasury(),seedSource);
                String failedGuard;
                if(!validEvidence(world,p.city(),p.treasury(),evidence))failedGuard="evidence";
                else if(a.wage()>observedWageLimit(world,p.city(),farm.treasury()))failedGuard="fundingLimit";
                else if(!((VillagerDebugAccess)worker).jev$canLaborCommute(p.city(),p.chief().getUuid(),observedCrop.site(),p.treasury().barrelPos(),seedSource))failedGuard="workerQualification";
                else failedGuard=null;
                if(failedGuard!=null){
                    event(Map.of("stage","chief-candidate-unavailable","failedGuard",failedGuard,"candidate","f"+a.workerIndex(),"captureTick",p.tick(),"reason","economy-labor-candidate-changed"));
                    throw new IllegalStateException("economy-labor-candidate-changed");
                }
                contract = UUID.randomUUID();
                stagedContract = contract;
                EmeraldLaborState.get(world).put(new Contract(contract,p.city(),p.chief().getUuid(),worker.getUuid(),p.treasury().accountId(),
                        wallet.accountId(),observedCrop.site(),p.treasury().barrelPos(),a.wage(),world.getTime(),Stage.OFFERED,0,0,"offered",seedSource));
            } else {
                worker = p.buyers().get(a.workerIndex()); wallet = EmeraldAccountRegistryState.lookup(world).personal(worker.getUuid());
                if(wallet==null||!EmeraldLaborChoices.canBid(EmeraldAccountService.paymentInventory(world,wallet))
                        ||actorSurveyBusy(world,worker.getUuid())||!CityFoodScope.visible(world,worker,p.treasury().barrelPos()))
                    throw new IllegalStateException("economy-sale-candidate-changed");
            }
            requestWorker(world,p,worker,wallet,contract,a.carrots(),a.price(),a.wage(),evidence);
        } catch (RuntimeException invalid) {
            lastError = safe(invalid); event(Map.of("stage",lastError.equals("economy-actor-private-conversation-busy")?"chief-invalidated":"chief-wait","reason",lastError));
            if(foodTarget!=null){
                if(workerPending!=null&&workerPending.worker==foodTarget&&workerPending.contract==null){
                    if(workerPending.answer!=null)workerPending.answer.cancel(true);
                    workerPending=null;
                }
                var state=EmeraldLaborState.get(world);
                state.foodOutcome(capturedAsk(p,foodTarget),p.city(),foodTarget.getUuid(),world.getTime(),
                        "FAILED",foodQuantity,foodPrice,switch(lastError){
                            case "economy-sale-travel-unavailable" -> "travel-unavailable";
                            case "economy-sale-no-executable-terms" -> "terms-unavailable";
                            default -> "candidate-unavailable";
                        });
                state.reviewFood(p.city(),world.getTime(),FoodTrigger.UNAVAILABLE);
                event(Map.of("stage","food-proposal-unavailable","action",foodPrice>0?"SELL":"GRANT",
                        "actor",foodTarget.getUuid().toString(),"guard",foodGuard==null?lastError:foodGuard,
                        "captured",p.tick(),"nextReview",state.next(p.city()),"economicReceipt",false));
            }
            if(selectedNoticeAction!=null&&p.notices()!=null){
                var capture=p.notices();var current=capture.current();boolean unpublished=selectedNoticeAction==LaborAnswer.Action.PUBLISH_JOB||selectedNoticeAction==LaborAnswer.Action.REPLACE;
                if(unpublished||current!=null){
                    var receipt=new PublicLaborNotice.Receipt(p.city(),p.chief().getUuid(),null,unpublished?capture.localProposal():current.id(),
                            unpublished?(current==null?1:Math.addExact(current.version(),1)):current.version(),world.getTime(),
                            selectedNoticeAction==LaborAnswer.Action.PUBLISH_JOB?"PUBLISH":selectedNoticeAction.name(),"NOT_ESTABLISHED");
                    EmeraldLaborState.get(world).recordNoticeReceipt(receipt);
                    event(Map.of("stage","public-notice-chief-not-established","result",receipt.view(),"decisionProvider","deepseek","economicReceipt",false));
                }
            }
            if(selectedProposal!=null){
                var state=EmeraldLaborState.get(world);
                if(stagedContract==null||state.contract(stagedContract)==null)state.recordUndeliveredProposal(selectedProposal);
            }
            if (stagedContract != null) { var state=EmeraldLaborState.get(world);var c=state.contract(stagedContract);
                if(c!=null&&c.stage()==Stage.OFFERED) state.put(c.phase(Stage.CANCELLED,0,0,"decision-failed"));
                if(workerPending!=null&&stagedContract.equals(workerPending.contract)) {if(workerPending.answer!=null)workerPending.answer.cancel(true);workerPending=null;} }
        }
    }
    private void surveyEvent(SurveyPending p,String result){surveyEvent(p,result,"none");}
    private void surveyEvent(SurveyPending p,String result,String diagnostic){
        event(Map.of("stage","chief-survey","token",p.token.toString(),"city",p.city.toString(),"result",result,
                "purpose",p.target.purpose(),"diagnostic",diagnostic,"decisionProvider","deepseek","economicReceipt",false));
    }
    private void visitResult(ServerWorld world,UUID city,VillagerEntity chief,long epoch,String purpose,String result) {
        var live=liveObservations.get(city);
        if(closed||live==null||live.epoch!=epoch||!live.chief.equals(chief.getUuid()))return;
        var state=EmeraldLaborState.lookup(world);
        if(state==null||!state.enabled(city))return;
        live.fieldVisit(world.getTime(),purpose,result);
        state.reviewFood(city,world.getTime(),"arrived".equals(result)?FoodTrigger.ARRIVED:FoodTrigger.OUTSTANDING);
    }
    private void finishSurvey(String reason){
        var p=surveyPending;if(p==null)return;
        ((VillagerDebugAccess)p.chief).jev$cancelChiefSurvey(p.token,reason);
        surveyPending=null;
        surveyEvent(p,"cancelled",reason);
        if("unavailable".equals(reason))visitResult(p.world,p.city,p.chief,p.epoch,p.target.purpose(),"unavailable");
    }
    private void pollSurvey(){
        var p=surveyPending;if(p==null)return;var world=p.world;
        var cities=CityRegistryState.lookup(world);var city=cities==null?null:cities.residentOwner(p.chief.getUuid());
        if(!enabled(world,p.city)||!VillageChiefService.get(server).remoteMode()||p.chief.getWorld()!=world
                ||world.getEntity(p.chief.getUuid())!=p.chief||city==null||!city.id().equals(p.city)
                ||!p.chief.getUuid().equals(city.leader())||cities.knowledgeEpoch(p.city)!=p.epoch
                ||!CityFoodScope.leaderAvailable(p.chief)||!cities.writable()||!city.contains(p.chief.getBlockPos())
                ||!city.allowsEdit(p.target.position())||!world.isChunkLoaded(p.target.position())
                ||!world.getWorldBorder().contains(p.target.position())||privateConversationBusy(world,p.chief.getUuid())
                ||((VillagerDebugAccess)p.chief).jev$personalFoodChoiceBusy()){finishSurvey("unavailable");return;}
        var access=(VillagerDebugAccess)p.chief;
        if(world.getTime()>=p.until&&access.jev$chiefSurveyCompletion(p.token)==null)access.jev$cancelChiefSurvey(p.token,"timeout");
        if(!p.movementRecorded&&access.jev$chiefSurveyMoved(p.token)){p.movementRecorded=true;surveyEvent(p,"moving");}
        var completed=access.jev$chiefSurveyCompletion(p.token);
        if(completed==null){if(!access.jev$chiefSurveyActive())finishSurvey("unavailable");return;}
        if(!p.movementRecorded&&completed.moved()){p.movementRecorded=true;surveyEvent(p,"moving");}
        surveyPending=null;
        surveyEvent(p,completed.result().equals("arrived")?"arrived":completed.result().equals("timeout")?"timeout":"cancelled",completed.result());
        visitResult(world,p.city,p.chief,p.epoch,p.target.purpose(),switch(completed.result()){
            case "arrived","timeout" -> completed.result();
            default -> "cancelled";
        });
    }
    private void requestWorker(ServerWorld world, ChiefPending chief, VillagerEntity worker, Account wallet,
            UUID contract, int carrots, int price, int wage,LaborEvidence evidence) {
        requirePrivateConversationAvailable(world,chief.chief().getUuid(),worker.getUuid());
        var p=new WorkerPending(chief.city(),chief.chief(),worker,chief.treasury(),wallet,contract,carrots,price,wage,
                world.getTime(),image(EmeraldAccountService.paymentInventory(world,wallet)),
                contract==null?image(observedTreasuryInventory(world,chief.chief(),chief.treasury())):null,evidence);
        if(contract==null)p.foodRequest=capturedAsk(chief,worker);
        workerPending=p;
        if(contract==null&&worker.getPos().squaredDistanceTo(Vec3d.ofCenter(chief.treasury().barrelPos()))>16)p.step=Step.TRAVEL_CHOICE;
        submitWorker(world,p);
    }
    private static int availableWage(ServerWorld world, WorkerPending p) {
        return availableWage(world,p.city,p.treasury);
    }
    private static int availableWage(ServerWorld world,UUID city,Account treasury){
        long cash=EmeraldAccountService.countEmeralds(EmeraldAccountService.paymentInventory(world,treasury)).emeraldCount();
        long owed=EmeraldLaborState.get(world).contracts().stream().filter(c->c.city().equals(city)&&c.stage()==Stage.OWED).mapToLong(Contract::wage).sum();
        return (int)Math.min(64,Math.max(0,cash-owed));
    }
    private static Map<String,Object> ownObservation(ServerWorld world, WorkerPending p) {
        var carried=EmeraldAccountService.paymentInventory(world,p.wallet);var stock=p.contract==null?observedTreasuryInventory(world,p.chief,p.treasury):null;
        var obs=new LinkedHashMap<String,Object>();obs.put("schema",SCHEMA);obs.put("phase",p.step.name());
        var personalPlan=((ResidentFoodPlanAccess)p.worker).jev$foodPlanState();
        if(p.city.equals(personalPlan.city())){
            var view=personalPlan.view();obs.put("personalFoodPlan",Map.of("goal",view.goal(),"revision",view.revision(),
                    "recentResults",view.recentResults().stream().map(r->Map.of("tick",r.tick(),"action",r.action(),"result",r.result())).toList(),
                    "meaning","Private revisable preference, not permission; choose independently on these concrete terms."));
        }
        obs.put("walletEmeralds",EmeraldAccountService.countEmeralds(carried).emeraldCount());obs.put("carriedCarrots",ResidentFoodState.carrots(carried));
        var food=((ResidentFoodAccess)p.worker).jev$foodState();obs.put("mealPending",food.pending());obs.put("mealsConsumed",food.meals());
        obs.put("missedMeals",food.missed());obs.put("distanceToMarket",Math.sqrt(p.worker.getPos().squaredDistanceTo(Vec3d.ofCenter(p.treasury.barrelPos()))));
        obs.put("ticksUntilNextMeal",food.pending()?0:ResidentFoodState.DAY_TICKS-food.progress());
        int reserve=p.worker.getVillagerData().getProfession()==net.minecraft.village.VillagerProfession.FARMER?1:0;
        obs.put("carrotsPerMeal",1);obs.put("plantingReserve",reserve);
        int publicCargo=EmeraldLaborState.publicCargo(world,p.city,p.worker.getUuid());
        obs.put("publicCargoCarrots",publicCargo);
        obs.put("consumableCarrots",Math.max(0,ResidentFoodState.carrots(carried)-reserve-publicCargo));
        obs.put("ownFoodInventory",EmeraldLaborChoices.ownFoodInventory(carried,reserve,publicCargo));
        obs.putAll(ResidentFoodObservation.facts(world,p.city,p.worker));
        obs.put("mealPendingMeaning","a meal already due; waiting does not buy or distribute public food");
        var ownHunger=ResidentHungerObservation.capture(world,p.worker);
        obs.put("ownHunger",ownHunger==null?null:ownHunger.facts());
        obs.put("healthHp",p.worker.getHealth());obs.put("maxHealthHp",p.worker.getMaxHealth());
        obs.put("counterAccepted",p.counterAgreed);obs.put("futureIncomeForecast","unknown");
        var totals=EmeraldPaymentState.get(world).totals(p.wallet.accountId());obs.put("income",totals.income());obs.put("expense",totals.expense());
        obs.put("earnedUnpaidPublicWages",EmeraldLaborState.get(world).ownEarnedWages(p.city,p.worker.getUuid()));
        obs.put("recentOwnLabor",EmeraldLaborState.get(world).recentOwnLabor(p.city,p.worker.getUuid()));
        obs.put("publicFood",p.contract==null?ResidentFoodState.carrots(stock):null);obs.put("wage",p.wage);obs.put("batchCarrots",p.carrots);obs.put("batchPrice",p.price);
        obs.put("originalCarrots",p.originalCarrots);obs.put("originalPrice",p.originalPrice);
        if(p.contract!=null) {
            var contract=EmeraldLaborState.get(world).contract(p.contract);
            obs.put("publicManualLabor",PublicManualLabor.ownRole(p.worker));
            obs.put("laborTerms",EmeraldLaborChoices.observedLaborTerms(p.wage,p.worker.getPos(),p.evidence.field(),p.evidence.treasury(),contract.seedSource(),world.getTime()));
            if(p.step==Step.REPLY)obs.put("laborTime",laborTimeContext(world.getTimeOfDay()));
        }
        var market=EmeraldEconomyState.lookup(world);obs.put("recentFoodTrades",market==null?List.of():market.marketHistory(p.city));
        return Collections.unmodifiableMap(obs);
    }
    private void submitWorker(ServerWorld world,WorkerPending p) {
        if(world.getServer().getTickManager().isSprinting()||!EmeraldDecisionService.available(world))return;
        var carried=EmeraldAccountService.paymentInventory(world,p.wallet);var stock=p.contract==null?observedTreasuryInventory(world,p.chief,p.treasury):null;
        String instruction;var choices=new LinkedHashMap<String,String>();
        if(p.step==Step.TRAVEL_CHOICE) {
            boolean reachable=((VillagerDebugAccess)p.worker).jev$canPurchaseApproach(p.city,p.chief.getUuid(),p.treasury.barrelPos());
            if(!reachable&&!p.travelUnavailableReported) {
                EmeraldEconomyState.get(world).recordFeedback(p.city,world.getTime(),p.carrots,p.price,"TRAVEL_UNAVAILABLE",quoteOrigin(p));
                p.travelUnavailableReported=true;
            }
            if(p.counterAgreed)choices.putAll(EmeraldLaborChoices.approachOptions(carried,stock,p.carrots,p.price,
                    EmeraldDecisionService.remaining(world),0,reachable));
            else {
                var offered=EmeraldLaborChoices.remoteSaleOptions(carried,stock,p.carrots,p.price,
                        EmeraldDecisionService.remaining(world),VillageChiefService.get(world.getServer()).remainingLabor(),reachable);
                choices.putAll(offered.choices());p.bids=offered.bids();p.lots=offered.lots();
            }
            instruction=EmeraldLaborChoices.purchaseInstruction(true);
        } else if(p.step==Step.REPLY&&p.contract!=null) {
            var offered=EmeraldLaborChoices.wageOptions(p.wage,observedWageLimit(world,p.city,p.evidence.treasury()),
                    EmeraldDecisionService.remaining(world),VillageChiefService.get(world.getServer()).remainingLabor());
            choices.putAll(offered.choices());p.bids=offered.bids();
            instruction=EmeraldLaborChoices.observedLaborInstruction(EmeraldLaborState.get(world).contract(p.contract).seedSource());
        } else if(p.step==Step.REPLY) {
            var offered=EmeraldLaborChoices.saleOptions(carried,stock,p.carrots,p.price,EmeraldDecisionService.remaining(world),p.counterAgreed?0:VillageChiefService.get(world.getServer()).remainingLabor());
            choices.putAll(offered.choices());p.bids=offered.bids();p.lots=offered.lots();
            instruction=EmeraldLaborChoices.purchaseInstruction(false);
        } else if(p.step==Step.SALE_LOT) {
            choices.putAll(p.lots);instruction="Choose a different batch of public carrots you actually want, larger or smaller; choose its total price next. More food for the same whole-batch price proposes a lower unit price, not free goods. This is a proposal requiring the chief's consent, not a purchase yet. Consider food and planting needs and resources; no mandated quantity. WAIT cancels without paying.";
        } else {
            p.bids=EmeraldLaborChoices.saleBids(carried,stock,p.carrots,p.originalPrice,p.carrots!=p.originalCarrots);
            choices.putAll(p.bids);instruction="Choose the exact total integer Emerald price for the proposed batch. The chief may refuse. For a remote counteroffer, acceptance only fixes these terms: you still independently choose walking and a fresh purchase on arrival; no remote payment. A near-market bid consents to this exact trade if the chief accepts. Amounts shown are executable limits, not recommended prices. Consider needs, food, remaining cash, income/expense and actual prior trades. WAIT cancels without moving goods or money.";
        }
        if(p.contract==null&&(p.step==Step.TRAVEL_CHOICE||p.step==Step.REPLY)&&!EmeraldLaborChoices.executableSale(choices))
            throw new IllegalStateException(p.travelUnavailableReported?"economy-sale-travel-unavailable":"economy-sale-no-executable-terms");
        if(choices.isEmpty())throw new IllegalStateException("economy-counter-unavailable");
        choices.putIfAbsent("WAIT","Cancel this negotiation without moving goods or money.");
        var request=EmeraldDecisionService.request(world,ownObservation(world,p),Collections.unmodifiableMap(choices),instruction);
        if(request==null)return;
        p.tick=world.getTime();p.started=request.started();p.options=Collections.unmodifiableMap(choices);p.answer=request.answer();
        p.decisionRequestId=request.id();
    }
    private static void validateProposal(ServerWorld world,WorkerPending p) {
        requirePrivateConversationAvailable(world,p.chief.getUuid(),p.worker.getUuid());
        if(p.contract!=null){
            var state=EmeraldLaborState.lookup(world);var c=state==null?null:state.contract(p.contract);
            if(c==null||c.stage()!=Stage.OFFERED||p.evidence==null||!c.city().equals(p.city)||!c.chief().equals(p.chief.getUuid())
                    ||!c.worker().equals(p.worker.getUuid())||!c.treasury().equals(p.treasury.accountId())||!c.wallet().equals(p.wallet.accountId())
                    ||!c.crop().equals(p.evidence.field().site())||!c.store().equals(p.evidence.treasury().site())||c.seedSource()!=p.evidence.seedSource())
                throw new IllegalStateException("economy-labor-offer-changed");
        }
        if(!enabled(world,p.city)||world.getEntity(p.worker.getUuid())!=p.worker||world.getEntity(p.chief.getUuid())!=p.chief
                ||world.getTime()<p.openedTick||world.getTime()-p.openedTick>400||System.nanoTime()-p.openedAt>TimeUnit.SECONDS.toNanos(20)
                ||!same(EmeraldAccountService.paymentInventory(world,p.wallet),p.carried)
                ||p.contract==null&&!same(observedTreasuryInventory(world,p.chief,p.treasury),p.stored)
                ||p.contract!=null&&(!validEvidence(world,p.city,p.treasury,p.evidence)
                    ||p.laborEpoch!=CityRegistryState.get(world).knowledgeEpoch(p.city))
                ||!CityFoodScope.authorized(world,p.city,p.chief.getUuid(),p.worker,p.treasury.barrelPos(),null)
                ||p.chief.squaredDistanceTo(p.worker)>24*24||!CityFoodScope.visibleResident(world,p.chief,p.worker)
                ||p.contract==null&&!canObserveTreasury(world,p.chief,p.treasury))throw new IllegalStateException("economy-worker-observation-expired");
    }
    private void pollWorker(ServerWorld world) {
        var p=workerPending;if(p==null)return;
        try {
            validateProposal(world,p);
            if(p.step==Step.APPROACH||p.interactionProbe)return;
            if(p.answer==null){submitWorker(world,p);return;}if(!p.answer.isDone())return;
            var a=p.answer.join();
            if(world.getTime()<p.tick||world.getTime()-p.tick>40||System.nanoTime()-p.started>TimeUnit.SECONDS.toNanos(2)||!p.options.containsKey(a.choice()))
                throw new IllegalStateException("economy-worker-observation-expired");
            var answered=Map.<String,Object>of("stage","worker-answer","phase",p.step.name(),"choice",a.choice(),"model",a.model(),"probabilities",a.probabilities());
            if(p.contract==null){
                if(p.step==Step.TRAVEL_CHOICE||p.step==Step.REPLY)
                    EmeraldLaborState.get(world).foodOutcome(p.foodRequest,p.city,p.worker.getUuid(),world.getTime(),
                            "QUOTED",p.carrots,p.price,"buyer-replied");
                purchaseEvent(p,answered);
            }else contractEvent(p,answered);
            p.answer=null;
            if(a.choice().equals("WAIT")||a.choice().equals("DECLINE")) {endProposal(world,p,a.choice().equals("WAIT")?"wait":"declined");workerPending=null;return;}
            if(p.contract!=null&&p.step==Step.REPLY&&p.bids.containsKey(a.choice())) {
                p.wage=Integer.parseInt(a.choice().substring(5));publishCounter(world,p);return;
            }
            if(p.contract==null && (p.step==Step.TRAVEL_CHOICE||p.step==Step.REPLY) && p.bids.containsKey(a.choice())) {
                p.remoteCounter=p.step==Step.TRAVEL_CHOICE;p.price=Integer.parseInt(a.choice().substring(4));
                publishCounter(world,p);return;
            }
            if(p.step==Step.TRAVEL_CHOICE) {
                if(a.choice().equals("COUNTER_QUANTITY")){p.remoteCounter=true;p.step=Step.SALE_LOT;return;}
                if(!a.choice().equals("APPROACH"))throw new IllegalArgumentException("economy-unoffered-choice");
                p.step=Step.APPROACH;
                if(!((VillagerDebugAccess)p.worker).jev$assignPurchaseApproach(p.purchaseToken,p.city,p.chief.getUuid(),p.treasury.barrelPos()))
                    throw new IllegalStateException("economy-purchase-navigation-unavailable");
            } else if(p.step==Step.REPLY) {
                if(a.choice().equals("COUNTER_QUANTITY")){p.step=Step.SALE_LOT;return;}
                if(p.contract!=null&&a.choice().equals("ACCEPT"))acceptWork(world,p);
                else if(p.contract==null&&a.choice().equals("BUY"))settleSale(world,p,p.counterAgreed);
                else throw new IllegalArgumentException("economy-unoffered-choice");
                cancelPurchase(p);workerPending=null;
            } else if(p.step==Step.SALE_LOT) {
                p.carrots=Integer.parseInt(a.choice().substring(8));p.step=Step.SALE_PRICE;
            } else {
                p.price=Integer.parseInt(a.choice().substring(4));
                publishCounter(world,p);
            }
        } catch(RuntimeException invalid) {failProposal(world,p,invalid);workerPending=null;}
    }
    private void publishCounter(ServerWorld world, WorkerPending p) {
        var counter=Map.<String,Object>of("stage","counter-proposed","kind",p.contract!=null?"WAGE":"SALE","wage",p.wage,"carrots",p.carrots,"price",p.price);
        if(p.contract==null){p.bidPublished=true;purchaseEvent(p,counter);}else contractEvent(p,counter);
        if(p.contract==null)EmeraldEconomyState.get(world).recordFeedback(p.city,world.getTime(),p.carrots,p.price,"COUNTER");
        reviewPending=new ReviewPending(p,new LaborSnapshot.Review(p.contract!=null?LaborSnapshot.Kind.WAGE:LaborSnapshot.Kind.SALE,p.wage,p.carrots,p.price,p.contract==null?SeedSource.PRIVATE_SEED:EmeraldLaborState.get(world).contract(p.contract).seedSource()));
        workerPending=null;
    }
    private void pollReview(ServerWorld world) {
        var r=reviewPending;if(r==null)return;var p=r.proposal;
        try {
            validateProposal(world,p);
            if(r.answer==null) {
                var chief=VillageChiefService.get(world.getServer());if(chief.remainingLabor()==0)throw new IllegalStateException("economy-chief-budget-exhausted");
                if(!chief.availableLabor()||world.getServer().getTickManager().isSprinting())return;
                var stock=p.contract==null?observedTreasuryInventory(world,p.chief,p.treasury):null;var obs=new LinkedHashMap<String,Object>();
                obs.put("schema",SCHEMA);obs.put("treasuryEmeralds",p.contract==null?EmeraldAccountService.countEmeralds(stock).emeraldCount():null);obs.put("publicCarrots",p.contract==null?ResidentFoodState.carrots(stock):null);
                if(p.contract!=null)obs.put("laborTerms",EmeraldLaborChoices.observedLaborTerms(p.wage,p.worker.getPos(),p.evidence.field(),p.evidence.treasury(),r.terms.seedSource(),world.getTime()));
                if(p.contract!=null)obs.put("originalWage",EmeraldLaborState.get(world).contract(p.contract).wage());
                if(p.contract!=null)obs.put("laborTime",laborTimeContext(world.getTimeOfDay()));
                obs.put("transactionRole",p.contract==null?"PUBLIC_FOOD_SELLER":"PUBLIC_EMPLOYER");
                obs.put("goodsFlow",p.contract==null?"PUBLIC_BARREL_TO_PRIVATE_BUYER":"NET_HARVEST_TO_PUBLIC_BARREL");
                obs.put("emeraldFlow",p.contract==null?"PRIVATE_BUYER_TO_TREASURY":"TREASURY_TO_WORKER");
                obs.put("originalCarrots",p.originalCarrots);obs.put("originalPrice",p.originalPrice);
                obs.put("recentCompletedContracts",EmeraldLaborState.get(world).contracts().stream().filter(c->c.city().equals(p.city)&&c.stage()==Stage.PAID)
                        .skip(Math.max(0,EmeraldLaborState.get(world).contracts().stream().filter(c->c.city().equals(p.city)&&c.stage()==Stage.PAID).count()-8))
                        .map(c->Map.of("resident",CityFoodWorkFeedback.residentAlias(p.city,c.worker()),
                                "wage",c.wage(),"actualNetDelivered",c.delivered(),"seedSource",c.seedSource().name())).toList());
                var city=CityRegistryState.get(world).residentOwner(p.chief.getUuid());var food=CityFoodObservation.capture(world,city,p.chief);
                obs.put("counterparty",visibleResident(world,city,p.chief,p.worker));
                var ownPortion=CityFoodObservation.visibleFoodPortions(world,city,p.chief,p.worker);
                if(ownPortion!=null)obs.put("counterpartyHasOwnMeal",ownPortion.consumableFoodPortions()>0);
                obs.put("self",p.chief==p.worker);
                if(p.foodRequest!=null){
                    var prior=EmeraldLaborState.get(world).publicRequest(p.foodRequest);
                    if(prior!=null&&prior.resident().equals(p.worker.getUuid())&&prior.city().equals(p.city))
                        obs.put("inquiry",Map.of("askedAt",prior.tick(),"response",prior.response()));
                }
                obs.put("reportedPendingMeals",food.pendingMeals());obs.put("reportedConsumableCarrots",food.personalConsumable());obs.put("foodReportsComplete",food.complete());
                var market=EmeraldEconomyState.lookup(world);obs.put("recentFoodTrades",market==null?List.of():market.marketHistory(p.city));obs.put("recentPublicQuoteResponses",market==null?List.of():market.marketFeedback(p.city));
                obs.put("marketSettlementEvidence",(market==null?new EmeraldEconomyState():market).settlementEvidence(p.city));
                r.answer=chief.requestLabor(new LaborSnapshot(obs,List.of(),List.of(),r.terms));
                if(r.answer!=null){r.tick=world.getTime();r.started=System.nanoTime();}return;
            }
            if(!r.answer.isDone())return;var a=r.answer.join();
            if(world.getTime()<r.tick||world.getTime()-r.tick>200||System.nanoTime()-r.started>TimeUnit.SECONDS.toNanos(10))throw new IllegalStateException("economy-chief-observation-expired");
            var answer=Map.<String,Object>of("stage","counter-chief-answer","action",a.action().name(),"reason",a.reason(),"model",a.model(),"wage",r.terms.wage(),"carrots",r.terms.carrots(),"price",r.terms.price());
            if(p.contract==null)purchaseEvent(p,answer);else contractEvent(p,answer);
            if(a.action()==LaborAnswer.Action.ACCEPT){
                if(p.contract!=null)acceptWork(world,p);
                else if(!p.remoteCounter){settleSale(world,p,true);cancelPurchase(p);}
                else {
                    p.counterAgreed=true;
                    p.step=p.worker.getPos().squaredDistanceTo(Vec3d.ofCenter(p.treasury.barrelPos()))<=16?Step.REPLY:Step.TRAVEL_CHOICE;
                    workerPending=p;
                    EmeraldEconomyState.get(world).recordFeedback(p.city,world.getTime(),p.carrots,p.price,"SELLER_ACCEPTED_TERMS");
                }
            }
            else if(a.action()==LaborAnswer.Action.DECLINE||a.action()==LaborAnswer.Action.WAIT)endProposal(world,p,a.action()==LaborAnswer.Action.WAIT?"chief-wait":"chief-declined");
            else throw new IllegalArgumentException("economy-unoffered-choice");
            reviewPending=null;
        }catch(RuntimeException invalid){failProposal(world,p,invalid);reviewPending=null;}
    }
    private void acceptWork(ServerWorld world,WorkerPending p) {
        var state=EmeraldLaborState.get(world);var c=state.contract(p.contract);
        if(c==null||c.stage()!=Stage.OFFERED||!validEvidence(world,p.city,p.treasury,p.evidence)||p.wage>availableWage(world,p)||!((VillagerDebugAccess)p.worker).jev$canLaborCommute(c.city(),c.chief(),c.crop(),c.store(),c.seedSource()))throw new IllegalStateException("economy-labor-offer-changed");
        if(c.wage()!=p.wage)c=new Contract(c.id(),c.city(),c.chief(),c.worker(),c.treasury(),c.wallet(),c.crop(),c.store(),p.wage,c.created(),c.stage(),c.produced(),c.delivered(),c.outcome(),c.seedSource());
        startAgreedWork(world,state,c,p.worker);
    }
    /** Called only after real DIRECT acceptance or the independently validated PUBLIC_NOTICE APPLY. */
    private void startAgreedWork(ServerWorld world,EmeraldLaborState state,Contract c,VillagerEntity worker){
        var agreed=new Contract(c.id(),c.city(),c.chief(),c.worker(),c.treasury(),c.wallet(),c.crop(),c.store(),c.wage(),world.getTime(),Stage.HARVESTING,0,0,"accepted",c.seedSource());
        state.put(agreed);
        if(((VillagerDebugAccess)worker).jev$assignLaborFarm(c.id(),c.city(),c.chief(),c.crop(),c.store()))routes.add(c.id());
        else state.put(agreed.phase(Stage.CANCELLED,0,0,"execution-unavailable"));
    }
    private void settleSale(ServerWorld world,WorkerPending p,boolean counter) {
        var food=((ResidentFoodAccess)p.worker).jev$foodState();long meals=food.meals();boolean pending=food.pending();
        int reserve=p.worker.getVillagerData().getProfession()==net.minecraft.village.VillagerProfession.FARMER?1:0;
        int consumable=Math.max(0,ResidentFoodState.carrots(p.worker.getInventory())-reserve);
        var result=EmeraldPublicTradeService.trade(world,p.city,p.chief.getUuid(),p.worker.getUuid(),p.wallet.accountId(),p.treasury.accountId(),p.carrots,p.price,UUID.randomUUID(),world.getTime());
        if("traded".equals(result.get("status"))){
            var economy=EmeraldEconomyState.get(world);economy.traded(p.city,world.getTime(),p.carrots,p.price);
            economy.recordFeedback(p.city,world.getTime(),p.carrots,p.price,counter?"SELLER_ACCEPT":"ACCEPT");
            EmeraldLaborState.get(world).forgetObservation(p.city,AssetKind.TREASURY,p.treasury.barrelPos());
            EmeraldLaborState.get(world).reviewAfterSettlement(p.city,world.getTime());
            EmeraldLaborState.get(world).foodOutcome(p.foodRequest,p.city,p.worker.getUuid(),world.getTime(),
                    "TRADED",p.carrots,p.price,"settled");
            personalResult(p.worker,p.city,world.getTime(),"BUY_FOOD","received:"+p.carrots+":paid:"+p.price);
        }
        // Admin diagnostics only; private buyer details are never sent to the chief.
        var recorded=new LinkedHashMap<String,Object>(result);recorded.put("buyerOwner",p.worker.getUuid().toString());
        recorded.put("tick",world.getTime());recorded.put("mealsAtTrade",meals);
        recorded.put("pendingMealAtTrade",pending);recorded.put("consumableBeforeTrade",consumable);purchaseEvent(p,recorded);
    }
    private static void endProposal(ServerWorld world,WorkerPending p,String reason) {
        cancelPurchase(p);
        if(p.contract!=null){
            var state=EmeraldLaborState.get(world);
            state.finishUnservedWork(state.contract(p.contract),reason,world.getTime());
        }
        else {
            // A selected lot without a published price is not a buyer's public bid.
            boolean unpublished=!reason.startsWith("chief-")&&(p.step==Step.SALE_LOT||p.step==Step.SALE_PRICE);
            EmeraldLaborState.get(world).foodOutcome(p.foodRequest,p.city,p.worker.getUuid(),world.getTime(),
                    reason.endsWith("wait")?"WAIT":"DECLINED",unpublished?p.originalCarrots:p.carrots,
                    unpublished?p.originalPrice:p.price,reason.startsWith("chief-")?"seller-counter-response":"buyer-response");
            EmeraldEconomyState.get(world).recordFeedback(p.city,world.getTime(),
                unpublished?p.originalCarrots:p.carrots,unpublished?p.originalPrice:p.price,
                reason.startsWith("chief-")?(reason.endsWith("wait")?"SELLER_WAIT":"SELLER_DECLINE"):
                p.step==Step.TRAVEL_CHOICE?(reason.equals("wait")?"TRAVEL_WAIT":"TRAVEL_DECLINE"):
                (reason.equals("wait")?"WAIT":"DECLINE"),reason.startsWith("chief-")?EmeraldEconomyState.TermsOrigin.BUYER_COUNTER:quoteOrigin(p));
        }
    }
    private static EmeraldEconomyState.TermsOrigin quoteOrigin(WorkerPending p) {
        return p.counterAgreed?EmeraldEconomyState.TermsOrigin.BUYER_COUNTER:EmeraldEconomyState.TermsOrigin.SELLER_QUOTE;
    }
    private static void failedSale(ServerWorld world,WorkerPending p) {
        var state=EmeraldLaborState.get(world);
        state.foodOutcome(p.foodRequest,p.city,p.worker.getUuid(),world.getTime(),"FAILED",
                p.bidPublished?p.carrots:p.originalCarrots,p.bidPublished?p.price:p.originalPrice,"sale-unavailable");
        state.reviewFood(p.city,world.getTime(),FoodTrigger.UNAVAILABLE);
    }
    private void failProposal(ServerWorld world,WorkerPending p,RuntimeException invalid) {
        cancelPurchase(p);
        if(p.answer!=null)p.answer.cancel(true);if(reviewPending!=null&&reviewPending.proposal==p&&reviewPending.answer!=null)reviewPending.answer.cancel(true);
        lastError=safe(invalid);
        var failure=Map.<String,Object>of("stage","worker-wait","reason",lastError,"economicReceipt",false);
        if(p.contract==null)purchaseEvent(p,failure);else contractEvent(p,failure);
        if(p.contract==null&&!p.navigationProbe)failedSale(world,p);
        if(p.contract!=null){var state=EmeraldLaborState.get(world);var c=state.contract(p.contract);if(c!=null&&(c.stage()==Stage.OFFERED||c.stage()==Stage.HARVESTING&&!routes.contains(c.id())))state.put(c.phase(Stage.CANCELLED,0,0,"decision-failed"));}
    }
    private void contractEvent(Contract contract,Map<String,Object> data) {
        if(!contract.outcome().startsWith("admin-")){event(data);return;}
        var marked=new LinkedHashMap<>(data);marked.put("decisionProvider","admin-test");marked.put("economicReceipt",false);event(marked);
    }
    private void fulfill(ServerWorld world, EmeraldLaborState state) {
        for (var c : state.contracts()) {
            if (c.terminal() || !state.enabled(c.city())) continue;
            if (c.stage()==Stage.DELIVERY && world.getTime()-c.created()>PublicManualLabor.DELIVERY_TICKS) {
                routes.remove(c.id());
                state.put(c.phase(Stage.CANCELLED,c.produced(),c.delivered(),"delivery-expired"));
                contractEvent(c,Map.of("stage","delivery-expired","contract",c.id().toString(),"actualDelivered",c.delivered()));continue;
            }
            if (routes.contains(c.id())) continue;
            var cities=CityRegistryState.lookup(world); var city=cities==null?null:cities.all().stream().filter(v->v.id().equals(c.city())).findFirst().orElse(null);
            if (c.stage()==Stage.DELIVERY && city!=null && Boolean.FALSE.equals(city.residents().get(c.worker()))) {
                state.put(c.phase(Stage.CANCELLED,c.produced(),c.delivered(),"worker-dead"));continue;
            }
            if (!(world.getEntity(c.worker()) instanceof VillagerEntity worker)) continue;
            try {
                if (c.stage()==Stage.DELIVERY) {
                    if (!CityFoodScope.authorized(world,c.city(),c.chief(),worker,c.store(),c.crop())) continue;
                    if (((VillagerDebugAccess)worker).jev$assignLaborStore(c.id(),c.city(),c.chief(),c.store(),Math.min(16,c.remaining()))) routes.add(c.id());
                } else if (c.stage()==Stage.OWED && world.getTime()%20==0) {
                    payEarnedWage(world,state,c);
                }
            } catch (RuntimeException unavailable) { lastError = safe(unavailable); }
        }
    }
    /** Complete delivery already brought the worker beside the treasury; do not wait for them to walk away. */
    private void payEarnedWage(ServerWorld world,EmeraldLaborState state,Contract earned) {
        if(earned.stage()!=Stage.OWED)return;
        try {
            var result=EmeraldPaymentService.transfer(world,earned.city(),earned.treasury(),earned.wallet(),earned.wage(),earned.id(),world.getTime());
            if("paid".equals(result.get("status"))||"duplicate".equals(result.get("status"))) {
                state.put(earned.phase(Stage.PAID,earned.produced(),earned.delivered(),"paid"));
                if("paid".equals(result.get("status"))){
                    state.reviewAfterSettlement(earned.city(),world.getTime());
                    if(world.getEntity(earned.worker()) instanceof VillagerEntity resident)
                        personalResult(resident,earned.city(),world.getTime(),"PAID_WORK","wage:"+earned.wage()+":delivered:"+earned.delivered()+":seed:"+earned.seedSource().name());
                }
                contractEvent(earned,Map.of("stage","wage","contract",earned.id().toString(),"result",result));
                lastError="none";
            }
        } catch(RuntimeException unavailable) {lastError=safe(unavailable);}
    }
    public static void harvestFinished(ServerWorld world, UUID id, UUID worker, int produced, String result, boolean startedAtWorksite) {
        thread(world); var service = get(world.getServer()); service.routes.remove(id);
        var state = EmeraldLaborState.lookup(world); var c = state == null ? null : state.contract(id);
        if (c == null || !c.worker().equals(worker) || c.stage()!=Stage.HARVESTING) return;
        if("resources-changed-on-arrival".equals(result))state.forgetObservation(c.city(),AssetKind.FIELD,c.crop());
        if ("harvested".equals(result) && produced>=1 && produced<=64
                &&(produced>1||c.seedSource()==SeedSource.HARVEST_YIELD)) {
            var harvested=c.phase(produced==1?Stage.OWED:Stage.DELIVERY,produced,0,produced==1?"harvested-zero-net":"harvested");
            state.put(harvested);state.forgetObservation(c.city(),AssetKind.FIELD,c.crop());
        }
        else {
            state.put(c.phase(Stage.CANCELLED,Math.max(0,Math.min(64,produced)),0,"harvest-failed"));
            state.reviewFood(c.city(),world.getTime(),FoodTrigger.OUTSTANDING);
        }
        service.contractEvent(c,Map.of("stage","harvest","contract",id.toString(),"actualGross",produced,"result",result,
                "seedSource",c.seedSource().name(),"startedAtWorksite",startedAtWorksite));
        var earned=state.contract(id);service.observeEarnedWork(world,c,earned);
        if(earned.stage()==Stage.OWED)service.payEarnedWage(world,state,earned);
    }
    public static void storeFinished(ServerWorld world, UUID id, UUID worker, int moved, String result) {
        thread(world); var service = get(world.getServer()); service.routes.remove(id);
        var state = EmeraldLaborState.lookup(world); var c = state == null ? null : state.contract(id);
        if (c == null || !c.worker().equals(worker) || c.stage()!=Stage.DELIVERY || moved<0 || moved>c.remaining()) return;
        if(moved>0)state.forgetObservation(c.city(),AssetKind.TREASURY,c.store());
        int total = c.delivered()+moved;
        var updated=c.phase(total==c.netProduced()?Stage.OWED:Stage.DELIVERY,c.produced(),total,moved>0?"stored":"delivery-waiting");
        state.put(updated);
        service.observeEarnedWork(world,c,updated);
        var deliveryEvent = new LinkedHashMap<String,Object>(Map.of("stage","store","contract",id.toString(),
                "actuallyMoved",moved,"total",total,"result",result));
        if (moved > 0 && world.getEntity(worker) instanceof VillagerEntity resident) {
            var scheduled = resident.getBrain().getSchedule().getActivityForTime((int) (world.getTimeOfDay() % 24000L));
            deliveryEvent.put("deliveryActivity", scheduled.getId());
        }
        service.contractEvent(c,deliveryEvent);
        service.payEarnedWage(world,state,updated);
    }
    private void observeEarnedWork(ServerWorld world,Contract before,Contract earned){
        if(world.getEntity(earned.worker()) instanceof VillagerEntity resident)
            recordEarnedWork(((ResidentFoodPlanAccess)resident).jev$foodPlanState(),before,earned,world.getTime());
    }
    static void recordEarnedWork(dev.zyzy.jev.city.ResidentFoodPlanState plan,Contract before,Contract earned,long tick){
        if(before.stage()==Stage.OWED||earned.stage()!=Stage.OWED||!earned.city().equals(plan.city()))return;
        plan.result(tick,"EARNED_WORK","awaiting-payment:wage:"+earned.wage()+":gross:"+earned.produced()+":seed:1:net:"
                +earned.netProduced()+":delivered:"+earned.delivered()+":source:"+earned.seedSource().name(),true);
    }
    private static int maxGrant(Inventory recipient,Inventory store,int upper){
        int max=0;for(int n=1;n<=Math.min(64,upper);n++){if(!EmeraldInventoryTrade.grant(copy(recipient),copy(store),n).delivered())break;max=n;}return max;
    }
    public static boolean grantModeAllowed(ServerWorld world,UUID city,UUID actor){
        return enabled(world,city)&&VillageChiefService.get(world.getServer()).remoteMode();
    }
    public static boolean grantActive(ServerWorld world,UUID token,UUID actor,boolean interaction){
        var service=SERVICES.get(world.getServer());var p=service==null?null:service.grantPending;
        return p!=null&&!service.closed&&p.id.equals(token)&&p.recipient.getUuid().equals(actor)&&grantModeAllowed(world,p.city,actor)
                &&(interaction?p.phase==Step.REPLY:p.phase==Step.APPROACH)&&world.getTime()>=p.openedTick&&world.getTime()-p.openedTick<400
                &&System.nanoTime()-p.openedAt<TimeUnit.SECONDS.toNanos(20);
    }
    /** Travel authorization is bound to the same chief and barrel, never just a matching actor. */
    public static boolean grantActive(ServerWorld world,UUID token,UUID actor,UUID city,UUID chief,BlockPos barrel){
        if(!grantActive(world,token,actor,false))return false;
        var p=SERVICES.get(world.getServer()).grantPending;
        return p.city.equals(city)&&p.chief.getUuid().equals(chief)&&p.treasury.barrelPos().equals(barrel);
    }
    public static void grantNavigationFinished(ServerWorld world,UUID token,UUID actor,String result,String diagnostic){
        thread(world);var service=SERVICES.get(world.getServer());var p=service==null?null:service.grantPending;
        if(p==null||!p.id.equals(token)||!p.recipient.getUuid().equals(actor))return;
        service.grantEvent(p,Map.of("stage","grant-navigation","proposal",p.id.toString(),"result",result,"diagnostic",diagnostic,"economicReceipt",false));
        if(p.phase==Step.APPROACH&&"arrived".equals(result))p.phase=Step.REPLY;
        else service.finishGrant(world,p,"CANCELLED","navigation-"+diagnostic);
    }
    static String grantSightBlocker(boolean seesChief,boolean seesStore){
        if(!seesChief)return "recipient-chief-sight";
        return seesStore?null:"recipient-store-sight";
    }
    private static String grantSightBlocker(ServerWorld world,VillagerEntity chief,VillagerEntity person,BlockPos store){
        return grantSightBlocker(CityFoodScope.visibleResident(world,person,chief),CityFoodScope.visible(world,person,store));
    }
    private static String previewGrant(ServerWorld world,UUID city,VillagerEntity chief,VillagerEntity person,BlockPos store){
        String sight=grantSightBlocker(world,chief,person,store);
        if(sight!=null)return sight;
        return ((VillagerDebugAccess)person).jev$grantApproachBlocker(city,chief.getUuid(),store);
    }
    private void validateGrant(ServerWorld world,GrantPending p){
        requirePrivateConversationAvailable(world,p.chief.getUuid(),p.recipient.getUuid());
        var accounts=EmeraldAccountRegistryState.lookup(world);
        if(accounts==null||!accounts.writable()||!p.wallet.equals(accounts.personal(p.recipient.getUuid()))||!p.treasury.equals(accounts.treasury(p.city)))
            throw new IllegalStateException("economy-grant-account-changed");
        if(!grantModeAllowed(world,p.city,p.recipient.getUuid()))throw new IllegalStateException("economy-grant-mode");
        if(world.getEntity(p.recipient.getUuid())!=p.recipient||world.getEntity(p.chief.getUuid())!=p.chief)
            throw new IllegalStateException("economy-grant-actor-changed");
        if(world.getTime()<p.openedTick||world.getTime()-p.openedTick>=400||System.nanoTime()-p.openedAt>=TimeUnit.SECONDS.toNanos(20))
            throw new IllegalStateException("economy-grant-observation-expired");
        if(!CityFoodScope.authorized(world,p.city,p.chief.getUuid(),p.recipient,p.treasury.barrelPos(),null))
            throw new IllegalStateException("economy-grant-scope");
        if(!CityFoodScope.leaderAvailable(p.recipient))throw new IllegalStateException("economy-grant-recipient-unavailable");
        if(p.chief.squaredDistanceTo(p.recipient)>24*24)throw new IllegalStateException("economy-grant-distance");
        if(!CityFoodScope.visibleResident(world,p.chief,p.recipient))throw new IllegalStateException("economy-grant-chief-recipient-sight");
        if(!canObserveTreasury(world,p.chief,p.treasury))throw new IllegalStateException("economy-grant-chief-store-sight");
        String sight=grantSightBlocker(world,p.chief,p.recipient,p.treasury.barrelPos());
        if(sight!=null)throw new IllegalStateException("economy-grant-"+sight);
        if(!same(observedTreasuryInventory(world,p.chief,p.treasury),p.stored))
            throw new IllegalStateException("economy-grant-stock-changed");
        if(!same(EmeraldAccountService.paymentInventory(world,p.wallet),p.carried))
            throw new IllegalStateException("economy-grant-inventory-changed");
        var access=(VillagerDebugAccess)p.recipient;
        String guard=p.routed?access.jev$personalFoodChoiceBlocker():
                access.jev$grantApproachBlocker(p.city,p.chief.getUuid(),p.treasury.barrelPos());
        if(guard!=null){
            grantEvent(p,Map.of("stage","grant-guard","guard",guard,"economicReceipt",false));
            throw new IllegalStateException("economy-grant-candidate-changed");
        }
    }
    private Map<String,Object> ownGrantObservation(ServerWorld world,GrantPending p){
        int seed=p.recipient.getVillagerData().getProfession()==net.minecraft.village.VillagerProfession.FARMER?1:0;
        int cargo=EmeraldLaborState.publicCargo(world,p.city,p.recipient.getUuid());var portions=CityFoodItems.consumable(p.recipient.getInventory(),seed,cargo);
        var food=((ResidentFoodAccess)p.recipient).jev$foodState();var hunger=ResidentHungerObservation.capture(world,p.recipient);
        return EmeraldPublicFoodGrant.observation(new EmeraldPublicFoodGrant.Observation(p.city,p.phase==Step.TRAVEL_CHOICE,p.carrots,
                ResidentFoodState.carrots(observedTreasuryInventory(world,p.chief,p.treasury)),
                EmeraldAccountService.countEmeralds(EmeraldAccountService.paymentInventory(world,p.wallet)).emeraldCount(),
                portions==null?null:portions.total(),seed,cargo,food.pending(),food.meals(),hunger==null?null:hunger.facts(),p.recipient.getHealth(),
                Math.sqrt(p.recipient.getPos().squaredDistanceTo(Vec3d.ofCenter(p.treasury.barrelPos()))),
                ((ResidentFoodPlanAccess)p.recipient).jev$foodPlanState()));
    }

    private void submitGrant(ServerWorld world,GrantPending p){
        if(world.getServer().getTickManager().isSprinting()||!EmeraldDecisionService.available(world))return;
        boolean remote=p.phase==Step.TRAVEL_CHOICE;
        boolean reachable=!remote||((VillagerDebugAccess)p.recipient).jev$canGrantApproach(p.city,p.chief.getUuid(),p.treasury.barrelPos());
        var options=EmeraldLaborChoices.grantOptions(remote,reachable);
        var request=EmeraldDecisionService.request(world,ownGrantObservation(world,p),options,remote
                ?"Decide independently whether to APPROACH this exact voluntary public-food GRANT, DECLINE or WAIT. APPROACH only walks for a later separate receive decision; no food is received now. No Emerald payment, wage, sale or debt. Your goal/request is not consent. Nothing is required."
                :"Decide independently whether to ACCEPT these exact public carrots, DECLINE or WAIT. ACCEPT receives only this real batch after Java checks; no Emerald payment, wage or debt. Movement/proposal did not transfer food. Future meals still happen naturally, not by this answer. Your goal/request is not consent. Nothing is required.");
        if(request!=null){p.tick=world.getTime();p.started=request.started();p.answer=request.answer();p.options=options;p.decisionRequestId=request.id();}
    }
    private void pollGrant(ServerWorld world){
        var p=grantPending;if(p==null)return;
        try{
            validateGrant(world,p);if(p.phase==Step.APPROACH)return;
            if(p.answer==null){submitGrant(world,p);return;}if(!p.answer.isDone())return;
            var answer=p.answer.join();
            if(world.getTime()<p.tick||world.getTime()-p.tick>40||System.nanoTime()-p.started>TimeUnit.SECONDS.toNanos(2)||!p.options.containsKey(answer.choice()))
                throw new IllegalStateException("economy-grant-answer-expired");
            EmeraldLaborState.get(world).foodOutcome(p.foodRequest,p.city,p.recipient.getUuid(),world.getTime(),
                    "GRANT_OFFER",p.carrots,0,"recipient-replied");
            p.answer=null;grantEvent(p,Map.of("stage","grant-answer","proposal",p.id.toString(),"phase",p.phase.name(),"choice",answer.choice(),"model",answer.model(),"economicReceipt",false));
            if(answer.choice().equals("WAIT")||answer.choice().equals("DECLINE")){finishGrant(world,p,answer.choice().equals("WAIT")?"WAIT":"DECLINED",answer.choice());return;}
            if(p.phase==Step.TRAVEL_CHOICE){
                if(!answer.choice().equals("APPROACH"))throw new IllegalStateException("economy-grant-unoffered-choice");p.phase=Step.APPROACH;
                if(!((VillagerDebugAccess)p.recipient).jev$assignGrantApproach(p.id,p.city,p.chief.getUuid(),p.treasury.barrelPos()))throw new IllegalStateException("economy-grant-navigation-unavailable");
                p.routed=true;return;
            }
            if(p.phase!=Step.REPLY||!answer.choice().equals("ACCEPT")||p.recipient.getPos().squaredDistanceTo(Vec3d.ofCenter(p.treasury.barrelPos()))>16)
                throw new IllegalStateException("economy-grant-endpoints-too-far");
            var receipt=new FoodGrant(p.id,p.city,p.chief.getUuid(),p.recipient.getUuid(),p.carrots,world.getTime(),"DELIVERED");
            var delivered=EmeraldPublicFoodGrant.deliver(EmeraldLaborState.get(world),receipt,EmeraldAccountService.paymentInventory(world,p.wallet),EmeraldAccountService.paymentInventory(world,p.treasury));
            if(!delivered.delivered()&&!delivered.duplicate())throw new IllegalStateException("economy-grant-"+delivered.reason());
            if(delivered.delivered()){personalResult(p.recipient,p.city,world.getTime(),"RECEIVE_PUBLIC_FOOD","carrots:"+delivered.movedCarrots());EmeraldLaborState.get(world).reviewAfterSettlement(p.city,world.getTime());}
            finishGrant(world,p,"DELIVERED",delivered.reason());
        }catch(RuntimeException failed){lastError=safe(failed);finishGrant(world,p,"CANCELLED",lastError);}
    }
    private void finishGrant(ServerWorld world,GrantPending p,String outcome,String reason){
        if(grantPending!=p)return;grantPending=null;if(p.answer!=null)p.answer.cancel(true);
        var state=EmeraldLaborState.get(world);if(state.grant(p.id)==null)state.recordGrant(new FoodGrant(p.id,p.city,p.chief.getUuid(),p.recipient.getUuid(),p.carrots,world.getTime(),outcome));
        if(!closed&&state.enabled(p.city)){
            String stage=switch(outcome){
                case "DELIVERED" -> "GRANTED";
                case "WAIT","DECLINED" -> outcome;
                default -> "FAILED";
            };
            state.foodOutcome(p.foodRequest,p.city,p.recipient.getUuid(),world.getTime(),stage,p.carrots,0,
                    stage.equals("FAILED")?"grant-unavailable":"grant-"+stage.toLowerCase(Locale.ROOT));
            if(stage.equals("FAILED"))state.reviewFood(p.city,world.getTime(),FoodTrigger.UNAVAILABLE);
        }
        ((VillagerDebugAccess)p.recipient).jev$cancelPurchaseApproach(p.id);
        grantEvent(p,Map.of("stage","grant-terminal","proposal",p.id.toString(),"recipient",CityFoodWorkFeedback.residentAlias(p.city,p.recipient.getUuid()),"carrots",p.carrots,"outcome",outcome,"reason",reason,"movedCarrots",outcome.equals("DELIVERED")?p.carrots:0,"movedEmeralds",0));
    }
    private static void personalResult(VillagerEntity resident,UUID city,long tick,String action,String result){
        var plan=((ResidentFoodPlanAccess)resident).jev$foodPlanState();
        if(city.equals(plan.city()))plan.result(tick,action,result,true);
    }
    /** Public nearby plots only. Registration alone is not proof that a field still exists. */
    private static Map<String,Object> farmReport(ServerWorld world, CityRegistryState.City city, VillagerEntity chief) {
        int mature=0,growing=0,empty=0,damaged=0,unknown=0;
        for(var pos:city.carrotPlots()) {
            if(chief.getPos().squaredDistanceTo(Vec3d.ofCenter(pos))>24*24
                    || !world.isChunkLoaded(pos) || !CityFoodScope.visible(world,chief,pos)) {unknown++;continue;}
            var view=new LoadedBlockView(world);var soil=view.getBlockState(pos.down());var crop=view.getBlockState(pos);
            if(!view.complete()) {unknown++;continue;}
            if(!soil.isOf(net.minecraft.block.Blocks.FARMLAND))damaged++;
            else if(!crop.isOf(net.minecraft.block.Blocks.CARROTS))empty++;
            else if(((net.minecraft.block.CropBlock)crop.getBlock()).isMature(crop))mature++;
            else growing++;
        }
        return Map.of("registeredPlots",city.carrotPlots().size(),"observedMature",mature,
                "observedGrowing",growing,"observedEmpty",empty,"observedDamagedSoil",damaged,
                "unknown",unknown,"source","chief-visible-nearby-world","observationTick",world.getTime(),
                "meaning","Current per-plot 24-block sight only; independent of store visibility, unknown is not empty or a forecast.");
    }
    static List<Map<String, Object>> recentEvents(ServerWorld world) {
        thread(world);
        var service = SERVICES.get(world.getServer());
        return service == null ? List.of() : List.copyOf(service.events);
    }

    public static Map<String,Object> inspect(ServerWorld world) {
        thread(world); var service=get(world.getServer()); var state=EmeraldLaborState.lookup(world);
        var view=new LinkedHashMap<String,Object>(); view.put("schema",SCHEMA); view.put("enabled",state!=null&&state.anyEnabled());
        view.put("procurementPending",service.procurement.active());view.put("procurementPhase",service.procurement.phase());
        view.put("chiefPending",service.chiefPending!=null); view.put("workerPending",service.workerPending!=null);
        view.put("reviewPending",service.reviewPending!=null);view.put("grantPending",service.grantPending!=null);
        view.put("surveyPending",service.surveyPending!=null);
        view.put("grantPhase",service.grantPending==null?"none":service.grantPending.phase.name());
        view.put("workerPhase",service.workerPending==null?"none":service.workerPending.step.name());
        var cities=CityRegistryState.lookup(world);
        view.put("farmReports",cities==null?List.of():cities.all().stream()
                .filter(c->c.leader()!=null&&world.getEntity(c.leader()) instanceof VillagerEntity)
                .map(c->Map.of("city",c.id().toString(),"report",farmReport(world,c,(VillagerEntity)world.getEntity(c.leader())))).toList());
        view.put("assetObservations",state==null?List.of():state.observations().stream().map(o->{var v=new LinkedHashMap<String,Object>(o.view(world.getTime()));v.put("city",o.city().toString());v.put("observer",o.chief().toString());v.put("kind",o.kind().name());return v;}).toList());
        view.put("domainError",service.lastError); view.put("contracts",state==null?List.of():state.contracts().stream().map(Contract::view).toList());
        view.put("publicRequests",state==null?List.of():CityRegistryState.get(world).all().stream()
                .flatMap(c->state.publicRequests(c.id()).stream()).map(PublicRequest::publicView).toList());
        view.put("foodGrants",state==null?List.of():CityRegistryState.get(world).all().stream().flatMap(c->state.grants(c.id()).stream()).map(FoodGrant::view).toList());
        view.put("publicLaborNotices",state==null?List.of():CityRegistryState.get(world).all().stream().map(c->state.notice(c.id())).filter(Objects::nonNull).map(PublicLaborNotice::view).toList());
        view.put("publicCarrotPurchases",state==null?List.of():CityRegistryState.get(world).all().stream().flatMap(c->EmeraldEconomyState.get(world).publicPurchases(c.id()).stream()).toList());
        view.put("eventsThisBoot",List.copyOf(service.events)); view.put("jev",EmeraldDecisionService.inspect(world));
        view.put("deepseek",VillageChiefService.get(world.getServer()).laborStatus()); return view;
    }
    /** Diagnostic linkage only; the local decision ID is separate from any payment requestId. */
    private void contractEvent(WorkerPending p,Map<String,Object> event) {
        var linked=new LinkedHashMap<String,Object>(event);
        linked.put("actor",p.worker.getUuid().toString());
        linked.put("contract",p.contract.toString());
        if(p.decisionRequestId!=null)linked.put("decisionRequestId",p.decisionRequestId.toString());
        event(linked);
    }
    private void purchaseEvent(WorkerPending p,Map<String,Object> event) {
        var linked=new LinkedHashMap<String,Object>(event);
        if(p.foodRequest!=null)linked.put("foodRequest",p.foodRequest.toString());
        linked.put("actor",p.worker.getUuid().toString());linked.put("purchaseToken",p.purchaseToken.toString());
        if(p.decisionRequestId!=null)linked.put("decisionRequestId",p.decisionRequestId.toString());
        event(linked);
    }
    private void grantEvent(GrantPending p,Map<String,Object> event) {
        var linked=new LinkedHashMap<String,Object>(event);
        if(p.foodRequest!=null)linked.put("foodRequest",p.foodRequest.toString());
        linked.put("recipientId",p.recipient.getUuid().toString());linked.put("proposal",p.id.toString());
        if(p.decisionRequestId!=null)linked.put("decisionRequestId",p.decisionRequestId.toString());
        event(linked);
    }
    static void publicPurchaseEvent(ServerWorld world,Map<String,Object> event){thread(world);get(world.getServer()).event(event);}
    private void event(Map<String,Object> event) {
        var recorded=new LinkedHashMap<String,Object>(event);
        recorded.put("sequence",++eventSequence);recorded.put("eventTick",server.getOverworld().getTime());
        events.addLast(Collections.unmodifiableMap(recorded));while(events.size()>64)events.removeFirst();
    }
    private static void thread(ServerWorld world) {
        if (!world.getServer().isOnThread() || world!=world.getServer().getOverworld()) throw new IllegalStateException("economy-overworld-server-thread-required");
    }
    private static String safe(Throwable error) {
        while(error instanceof CompletionException && error.getCause()!=null) error=error.getCause();
        if(error instanceof JevFailure f) return f.category();
        String message=error.getMessage(); return message!=null&&message.matches("economy-[a-z-]+")?message:DeepSeekChiefClient.failureCode(error);
    }
    private static SimpleInventory copy(Inventory inventory) { var c=new SimpleInventory(inventory.size());for(int i=0;i<inventory.size();i++) c.setStack(i,inventory.getStack(i).copy()); return c; }
    private static List<ItemStack> image(Inventory inventory) { var c=new ArrayList<ItemStack>();for(int i=0;i<inventory.size();i++)c.add(inventory.getStack(i).copy());return List.copyOf(c); }
    private static boolean same(Inventory inventory,List<ItemStack> image) { if(inventory.size()!=image.size())return false;for(int i=0;i<image.size();i++)if(!ItemStack.areEqual(inventory.getStack(i),image.get(i)))return false;return true; }
    public static void stopping(MinecraftServer server) {
        var service=SERVICES.remove(server);if(service==null)return;service.closed=true;
        service.procurement.finish(server.getOverworld(),"server-stopping");
        if(service.surveyPending!=null)service.finishSurvey("server-stopping");
        if(service.grantPending!=null)service.finishGrant(server.getOverworld(),service.grantPending,"CANCELLED","server-stopping");
        if(service.chiefPending!=null) service.chiefPending.answer().cancel(true);
        if(service.noticeApplication!=null){service.noticeApplication.request().answer().cancel(true);service.noticeApplication=null;}
        if(service.workerPending!=null){cancelPurchase(service.workerPending);if(service.workerPending.answer!=null)service.workerPending.answer.cancel(true);}
        if(service.reviewPending!=null){
            cancelPurchase(service.reviewPending.proposal);
            if(service.reviewPending.answer!=null)service.reviewPending.answer.cancel(true);
        }
    }
}
