package dev.zyzy.jev.city.economy;

import java.util.*;
import java.util.concurrent.TimeUnit;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;
import dev.zyzy.jev.city.*;
import dev.zyzy.jev.network.JevAmountDecision;
import dev.zyzy.jev.network.JevChoiceAnswer;
import dev.zyzy.jev.network.JevBusinessDecision;
import dev.zyzy.jev.network.JevServerService;
import static dev.zyzy.jev.city.economy.EmeraldEnterpriseState.*;
import dev.zyzy.jev.city.economy.EmeraldEnterpriseProductionState.SeedSource;

/** Private Jev business choices. Executable options constrain resources, never prescribe business policy. */
public final class EmeraldEnterpriseService {
    private static final Map<MinecraftServer,EmeraldEnterpriseService> SERVICES=new IdentityHashMap<>();
    private enum Stage { FOUND, FIRST_OPEN, REOPEN, PLAN, MANAGE, WAGE, WORKER, COUNTER, CONFIRM }
    static final Map<String,String> FOUND_CHOICES=Map.of("FOUND","Register only this exact authorized farm, stopped, with an empty company account; first opening is a later choice.","WAIT","Do not found or claim any facility.");
    static final Map<String,String> FIRST_OPEN_CHOICES=Map.of(
            "OPEN_SELF","Enable this farm with employment off; later goals, production and spending remain independent.",
            "OPEN_WITH_EMPLOYMENT","Enable this farm and permit later independent employment negotiation; choose no worker, wage or job now.",
            "WAIT","Keep this newly founded farm closed; move nothing.");
    static final String FOUND_INSTRUCTIONS="You are the actual named owner of this exact declared founding opportunity. Independently decide FOUND or WAIT from your own needs and facts. "
            +"The administrator declared lawful rights to consider these existing facilities, not an enterprise or your consent. Unregistered blocks are not unowned. "
            +"FOUND claims only this exact empty barrel, existing workstation and planted carrot field as a stopped private farm, with zero company money/goods created. "
            +"A separate later first-opening choice and independent PLAN/MANAGE are required; no investment, production, sale, employment, quote request or wage follows now. Future income and yield are unknown. Neither choice is required.";
    static final String FIRST_OPEN_INSTRUCTIONS="You are this newly founded farm's actual owner. A saved first-opening permission comes only from your successful independent FOUND, not a previous STOP or administrator registration. "
            +"Choose OPEN_SELF, OPEN_WITH_EMPLOYMENT or WAIT independently. OPEN_SELF keeps employment off; OPEN_WITH_EMPLOYMENT explicitly opts in only to later independent worker/wage negotiation. "
            +"Either opening only enables this exact farm and changes its version; quote requests stay off. It selects no goal, worker, wage or job and invests, produces, sells and transfers nothing. "
            +"Later PLAN/MANAGE choices remain independent. Administrator on/off revokes this permission, including off while already closed. Company food is not your personal meal; future yield and income are unknown.";
    static final Map<String,String> REOPEN_CHOICES=Map.of(
            "REOPEN","Enable this existing farm only; later management, work and spending need independent choices.",
            "WAIT","Keep this farm stopped; do not move assets or consent to work.");
    static final String HISTORY_INSTRUCTIONS="Tables columns/rows; present=0-based cols; stepLabels=steps[0]; resultLabels=triples[1]; tails=actual ticks. posted/counter/moved=[carrots,Emeralds]; end=[tick,result].";
    static final String REOPEN_INSTRUCTIONS="You are this existing private farm's actual owner. Decide REOPEN or WAIT independently using your own needs and the shown company facts. "
            +"A saved permission comes only from your successful voluntary model STOP; administrator off revokes it. REOPEN only enables this exact farm and changes its permission version. "
            +"It creates no enterprise, money, goods, employment, quote permission or job; no old plan or route is resumed. Later PLAN/MANAGE decisions remain independent. "
            +"Company stock is not your personal meal. Future production, prices and profit are unknown. Neither reopening nor waiting is required. "+HISTORY_INSTRUCTIONS;
    static final String FORECAST_MEANING="Future crop growth/yield, prices and income are unknown; own meal clock is conditional eligible progress, not a wall-clock ETA or guaranteed eating.";
    static final String BUSINESS_INSTRUCTIONS="Use own facts. REPLAN reviews goal; WAIT/HOLD move nothing. Only selected amount acts. "
            +"Capital isn't sales; future crop growth/yield, prices and income unknown. Transfers: self=own inventory, company=own barrel. "+HISTORY_INSTRUCTIONS;
    static final String GOAL_INSTRUCTIONS="Choose your private farm's continuing goal from own needs, resources and actual results. "
            +"This is a preference, not work/payment permission or guaranteed profit. You may choose NO_PLAN or change it later. "
            +"Future steps need separate actual decisions and feasible resources. replanningFrom is the prior preference only; retaining it changes no goal or assets. "+HISTORY_INSTRUCTIONS;
    static final Map<String,String> GOALS=Map.ofEntries(
            Map.entry("OWN_FOOD","Sustain your own private meals."),
            Map.entry("MORE_STOCK","Produce real company carrot stock over time."),
            Map.entry("TRADE_FOR_CASH","Seek actual customer sales and operating cash."),
            Map.entry("EMPLOY_RESIDENT","Seek mutually agreed employment and pay earned wages."),
            Map.entry("PRESERVE_ASSETS","Retain resources without assuming future profits."),
            Map.entry("WIND_DOWN","Orderly wind-down respecting existing obligations."),
            Map.entry("NO_PLAN","No continuing goal; decide freely or wait."));
    static final Map<String,String> BUSINESS_ACTIONS=Map.ofEntries(
            Map.entry("WAIT","Wait; no assets moved."),Map.entry("HOLD","Keep company assets."),
            Map.entry("APPROACH","Walk to own barrel; no assets."),
            Map.entry("INVEST","Capital in; no revenue/hire."),
            Map.entry("SEED","Own carrots to company seed."),
            Map.entry("TAKE_FOOD","Unreserved food to self; no sale."),
            Map.entry("RETURN","Return capital; protect reserved wages."),
            Map.entry("DISTRIBUTE","Earned cash out; protect reserved wages."),
            Map.entry("PRODUCE","Harvest/replant mature crop; company seed/all gross."),
            Map.entry("HARVEST_RESEED","Self harvest; consume one actual yield carrot to replant, all net to company, wage0; yield unknown."),
            Map.entry("SELL","Quote batch/integer total; buyer may refuse."),
            Map.entry("ASK_PUBLIC_SEED","Ask public seller for company carrot terms; no money/goods/production accepted."),
            Map.entry("HIRE","Offer real work/wage; worker may refuse/counter."),
            Map.entry("HIRE_YIELD","Offer employee real harvest/yield-seed/net delivery for agreed wage; worker may refuse/counter; private seed untouched."),
            Map.entry("STOP","Stop; earned wages/carried goods owed."),
            Map.entry("REPLAN","Review goal only; no food/work."));
    static final String LABOR_INSTRUCTIONS="You are the private farm owner/operator. Decide the offered wage or independently accept/refuse the worker's counteroffer using own needs, actual company cash and business results. "
            +"OFFER_i_w chooses visible worker_i and exactly w Emeralds on full delivery together; only ready residents are offered. Neither the first worker nor any wage is recommended. The selected resident still independently accepts, counters or refuses. "
            +"The company supplies seed and receives the entire real harvest. Only completed harvest, replanting and delivery earns the agreed Emerald wage; stock cannot pay wages. "
            +"Capital isn't revenue. Future prices/income are unknown; no free food, minted money or mandated employment. "+HISTORY_INSTRUCTIONS;
    static final String WORKER_INSTRUCTIONS="You are the prospective worker, independent of this private farm's owner. "
            +"Choose ACCEPT, an affordable COUNTER wage or DECLINE/WAIT, using your actual private food, money, needs and the exact offered work. "
            +"Enterprise supplies the seed and owns the entire real harvest. Your existing private food remains yours. "
            +"Only completed physical harvest, replanting and delivery earns the stated real Emerald wage; no guaranteed future income or free food. "
            +"A counteroffer requires the operator's separate approval. You are not required to accept employment. "+HISTORY_INSTRUCTIONS;
    static final String YIELD_LABOR_INSTRUCTIONS=LABOR_INSTRUCTIONS.replace("The company supplies seed and receives the entire real harvest.",
            "The employee replants from one actual yield carrot; the company owns all net G-1. Yield is unknown; private employee seed is untouched.");
    static final String YIELD_WORKER_INSTRUCTIONS=WORKER_INSTRUCTIONS.replace("Enterprise supplies the seed and owns the entire real harvest. Your existing private food remains yours.",
            "Replant using one carrot from the actual harvest, never your private seed; deliver all net G-1 to the company. Yield is unknown and your existing private food remains yours.");
    static final String AMOUNT_INSTRUCTIONS="You are the private farm owner/operator. Your previously selected intention moved nothing. "
            +"Decide whether to proceed using your own needs, actual resources and business results; amountTransfer gives source, destination, item and maximum. "
            +"Approval may be PROCEED or WAIT to cancel. Independently choose an exact quantity under the premise that this transfer proceeds; quantity alone gives no permission. "
            +"TAKE_FOOD transfers company food into your own personal inventory, costs no Emeralds and is not a sale; personal meals consume it separately. "
            +"INVEST moves your own Emeralds into your company, without revenue, hiring or promised profit. Future prices and income are unknown; no action or quantity is mandated.";
    private static final class Pending {
        final Enterprise enterprise; final UUID id=UUID.randomUUID(); final long tick,nanos;
        final ServerWorld world;final UUID scope;
        final UUID actor;final FoundingAuthorization founding;
        VillagerEntity founder;net.minecraft.block.entity.BarrelBlockEntity foundingBarrel;
        Map<net.minecraft.util.math.BlockPos,net.minecraft.block.BlockState> foundingBlocks=Map.of();
        Stage stage=Stage.MANAGE; String operation;SeedSource workMode=SeedSource.COMPANY_STOCK;UUID worker;int wage;boolean replanning;
        EmeraldEnterpriseBrainState.Plan previousPlan;
        Map<String,String> options;Map<String,Object> facts,externalReview=Map.of();EmeraldDecisionService.Request request;
        List<WorkerCandidate> wageCandidates=List.of();
        EmeraldDecisionService.BusinessRequest businessRequest;Map<String,Map<String,String>> quantities;long requestTick;
        Pending(ServerWorld w,Enterprise e,long tick){world=w;scope=EmeraldEnterpriseState.lookup(w).scopeId();enterprise=e;founding=null;actor=e.operatorId();this.tick=tick;nanos=System.nanoTime();}
        Pending(ServerWorld w,FoundingAuthorization right,long tick){world=w;scope=EmeraldEnterpriseState.lookup(w).scopeId();enterprise=null;founding=right;actor=right.ownerId();this.tick=tick;nanos=System.nanoTime();stage=Stage.FOUND;}
    }
    private Pending pending;private String error="none";private long accepted,rejected,unchangedReviewsSkipped;
    private final EmeraldEnterpriseReview review=new EmeraldEnterpriseReview();
    // Admin diagnostics only: bounded raw answers are not next-request state or executable cached decisions.
    private final ArrayDeque<Map<String,Object>> amountDecisions=new ArrayDeque<>();
    private static EmeraldEnterpriseService get(MinecraftServer s){return SERVICES.computeIfAbsent(s,ignored->new EmeraldEnterpriseService());}
    private static void thread(ServerWorld w){if(!w.getServer().isOnThread()||w!=w.getServer().getOverworld())throw new IllegalStateException("enterprise-overworld-server-thread-required");}
    public static Map<String,Object> inspect(ServerWorld w){thread(w);return get(w.getServer()).status(w);}
    public static boolean busy(ServerWorld w){thread(w);var s=SERVICES.get(w.getServer());return s!=null&&s.pending!=null;}
    public static boolean actorConversationBusy(ServerWorld w,UUID actor){
        var s=SERVICES.get(w.getServer());var p=s==null?null:s.pending;
        return p!=null&&((p.stage==Stage.REOPEN?p.enterprise.ownerId():p.actor).equals(actor)||actor.equals(p.worker));
    }
    static boolean managementOwns(ServerWorld w,Enterprise e){
        var s=SERVICES.get(w.getServer());var p=s==null?null:s.pending;
        return p!=null&&e.equals(p.enterprise)&&p.worker==null&&(p.stage==Stage.PLAN||p.stage==Stage.MANAGE);
    }
    public static void tick(MinecraftServer server){
        if(!server.getTickManager().shouldTick())return;
        var w=server.getOverworld();var state=EmeraldEnterpriseState.lookup(w);
        if(state==null)return;var s=get(server);
        try{s.payCompleted(w);if(s.pending!=null){s.pump(w);return;}
            if(server.getTickManager().isSprinting()||EmeraldEnterpriseInquiry.busy(w)||EmeraldEnterpriseMarket.busy(w)||!EmeraldDecisionService.available(w))return;
            var brain=EmeraldEnterpriseBrainState.get(w);
            for(var right:state.foundingAuthorizations())if(w.getTime()>=brain.next(right.id())){
                if(!brain.deferIfCapacity(right.id(),w.getTime()+1200))continue;
                try{
                    requireStartupActor(w,right.ownerId());
                    var barrel=requireFoundingFacilities(w,right);state.requireFounding(right);
                    var n=new Pending(w,right,w.getTime());n.options=FOUND_CHOICES;
                    n.facts=foundingObservation(right,personalFacts(w,right.cityId(),right.ownerId()));
                    if(!s.review.due(right.id(),right.version(),w.getTime(),n.facts,n.options)){
                        s.unchangedReviewsSkipped++;continue;
                    }
                    n.founder=(VillagerEntity)w.getEntity(right.ownerId());n.foundingBarrel=barrel;n.foundingBlocks=foundingBlocks(w,right);
                    n.request=EmeraldDecisionService.request(w,stageObservation(n.facts),n.options,FOUND_INSTRUCTIONS);
                    if(n.request!=null){n.requestTick=w.getTime();s.pending=n;}return;
                }catch(RuntimeException invalid){s.error=reason(invalid);s.rejected++;}
            }
            for(var e:state.all())if(!e.enabled()&&brain.mayFirstOpen(e,e.ownerId())&&w.getTime()>=brain.next(e.id())){
                if(!brain.deferIfCapacity(e.id(),w.getTime()+1200))continue;
                try{
                    requireFirstOpen(w,e);var n=new Pending(w,e,w.getTime());n.stage=Stage.FIRST_OPEN;n.options=FIRST_OPEN_CHOICES;
                    n.facts=firstOpenObservation(e,personalFacts(w,e,e.ownerId()),s.companyOpeningFacts(w,e));
                    if(!s.review.due(e.id(),e.version(),w.getTime(),n.facts,n.options)){
                        s.unchangedReviewsSkipped++;continue;
                    }
                    n.request=EmeraldDecisionService.request(w,stageObservation(n.facts),n.options,FIRST_OPEN_INSTRUCTIONS);
                    if(n.request!=null){n.requestTick=w.getTime();s.pending=n;}return;
                }catch(RuntimeException invalid){s.error=reason(invalid);s.rejected++;}
            }
            for(var e:state.all())if(!e.enabled()&&brain.mayOwnerReopen(e,e.ownerId())&&w.getTime()>=brain.next(e.id())){
                try{
                    requireOwnerReopen(w,e,e.ownerId());
                    var n=new Pending(w,e,w.getTime());n.stage=Stage.REOPEN;n.options=REOPEN_CHOICES;n.facts=s.ownerReopenObservation(w,e);
                    if(!s.review.due(e.id(),e.version(),w.getTime(),n.facts,n.options)){
                        s.unchangedReviewsSkipped++;brain.defer(e.id(),w.getTime()+1200);continue;
                    }
                    n.request=EmeraldDecisionService.request(w,stageObservation(n.facts),n.options,REOPEN_INSTRUCTIONS);
                    // A technical attempt uses the ordinary cooldown, not an effective WAIT baseline.
                    brain.defer(e.id(),w.getTime()+1200);
                    if(n.request!=null){n.requestTick=w.getTime();s.pending=n;}return;
                }catch(RuntimeException invalid){
                    s.error=reason(invalid);s.rejected++;brain.defer(e.id(),w.getTime()+1200);continue;
                }
            }
            for(var e:state.all())if(e.enabled()&&!EmeraldLaborService.actorUnavailableForPrivateConversation(w,e.operatorId())&&w.getTime()>=brain.next(e.id())&&!EmeraldEnterpriseProduction.busy(w,e.operatorId())){
                try{authorize(w,e,e.operatorId());}catch(RuntimeException invalid){continue;}
                var n=new Pending(w,e,w.getTime());n.options=s.manageChoices(w,e,true);
                n.facts=s.observation(w,e,e.operatorId());
                n.externalReview=EmeraldEnterpriseReview.externalFacts(brain.events(),e.id(),e.operatorId());
                if(!s.review.due(e.id(),e.version(),w.getTime(),n.facts,n.options,n.externalReview)){
                    s.unchangedReviewsSkipped++;brain.defer(e.id(),w.getTime()+1200);continue;
                }
                if(currentPlan(w,e)==null){
                    if(EmeraldDecisionService.remaining(w)<2)continue;
                    n.stage=Stage.PLAN;s.dispatchStage(w,n);
                }else s.dispatchBusiness(w,n);
                if(n.request!=null||n.businessRequest!=null){s.pending=n;brain.defer(e.id(),w.getTime()+1200);}return;
            }
        }catch(RuntimeException invalid){s.error=reason(invalid);s.rejected++;s.pending=null;}
    }
    private Map<String,String> manageChoices(ServerWorld w,Enterprise e,boolean initialDecisionNeeded){
        var out=new LinkedHashMap<String,String>();out.put("WAIT",BUSINESS_ACTIONS.get("WAIT"));out.put("HOLD",BUSINESS_ACTIONS.get("HOLD"));
        var reg=EmeraldAccountRegistryState.lookup(w);var company=reg.enterprise(e.id());var personal=reg.personal(e.ownerId());
        if(company==null||personal==null)return out;
        var store=EmeraldAccountService.paymentInventory(w,company);var wallet=EmeraldAccountService.paymentInventory(w,personal);
        int cash=cash(store),carrots=availableFood(w,e.id(),store),free=Math.max(0,cash-reserved(w,e.id()));
        boolean near=near(w,e.ownerId(),e);
        // Rechecking an answered MANAGE request must not charge that already-used request twice.
        int budget=EmeraldDecisionService.remaining(w)+(initialDecisionNeeded?0:1);
        if(!near&&w.getEntity(e.operatorId()) instanceof VillagerEntity operator
                &&((dev.zyzy.jev.debug.VillagerDebugAccess)operator).jev$canEnterprisePurchase(e.id(),e.operatorId(),e.version(),e.barrel()))
            out.put("APPROACH",BUSINESS_ACTIONS.get("APPROACH"));
        if(budget>=1&&near&&cash(wallet)>0)out.put("INVEST",BUSINESS_ACTIONS.get("INVEST"));
        if(budget>=1&&near&&EmeraldLaborCargo.defaultCarrots(wallet)>EmeraldLaborState.publicCargo(w,e.cityId(),e.ownerId()))out.put("SEED",BUSINESS_ACTIONS.get("SEED"));
        if(budget>=1&&near&&availableFood(w,e.id(),store)>0&&maximum(store,wallet,true)>0)
            out.put("TAKE_FOOD",BUSINESS_ACTIONS.get("TAKE_FOOD"));
        var stats=EmeraldEnterpriseState.lookup(w).stats(e.id());
        if(budget>=1&&near&&free>0&&stats.capitalIn()>stats.capitalReturned())out.put("RETURN",BUSINESS_ACTIONS.get("RETURN"));
        if(budget>=1&&near&&free>0&&stats.sales()>stats.wages()+stats.purchases()+stats.distributions())out.put("DISTRIBUTE",BUSINESS_ACTIONS.get("DISTRIBUTE"));
        if("ready".equals(EmeraldEnterpriseProduction.preview(w,e.id(),e.operatorId(),e.operatorId())))out.put("PRODUCE",BUSINESS_ACTIONS.get("PRODUCE"));
        if("ready".equals(EmeraldEnterpriseProduction.previewYieldSeed(w,e.id(),e.operatorId())))out.put("HARVEST_RESEED",BUSINESS_ACTIONS.get("HARVEST_RESEED"));
        if(carrots>0&&EmeraldEnterpriseMarket.canCompleteOffer(EmeraldEnterpriseMarket.opportunities(w,e),budget-1))out.put("SELL",BUSINESS_ACTIONS.get("SELL"));
        if(EmeraldLaborService.canProcure(w,e))out.put("ASK_PUBLIC_SEED",BUSINESS_ACTIONS.get("ASK_PUBLIC_SEED"));
        if(free>0&&EmeraldEnterpriseBrainState.get(w).employment(e.id())&&hasReadyWorker(w,e)&&budget>=3)out.put("HIRE",BUSINESS_ACTIONS.get("HIRE"));
        if(free>0&&EmeraldEnterpriseBrainState.get(w).employment(e.id())&&hasReadyYieldWorker(w,e)&&budget>=3)out.put("HIRE_YIELD",BUSINESS_ACTIONS.get("HIRE_YIELD"));
        if(budget>=2)out.put("REPLAN",BUSINESS_ACTIONS.get("REPLAN"));
        if(e.ownerId().equals(e.operatorId()))out.put("STOP",BUSINESS_ACTIONS.get("STOP"));
        out.keySet().removeIf(operation->isTransfer(operation)&&amountLimit(w,e,operation)==0);
        return Collections.unmodifiableMap(out);
    }
    private void pump(ServerWorld w){
        var n=pending;
        if(n.stage==Stage.FOUND||n.stage==Stage.FIRST_OPEN){pumpStartup(w,n);return;}
        if(n.stage==Stage.REOPEN){pumpOwnerReopen(w,n);return;}
        authorize(w,n.enterprise,n.enterprise.operatorId());
        if(EmeraldLaborService.actorUnavailableForPrivateConversation(w,n.enterprise.operatorId())||n.worker!=null&&EmeraldLaborService.actorUnavailableForPrivateConversation(w,n.worker))
            throw new IllegalStateException("enterprise-actor-public-busy");
        if(n.stage!=Stage.PLAN&&n.stage!=Stage.MANAGE&&!EmeraldEnterpriseBrainState.get(w).employment(n.enterprise.id()))throw new IllegalStateException("enterprise-employment-disabled");
        if(w.getTime()<n.tick||w.getTime()-n.tick>300||System.nanoTime()-n.nanos>TimeUnit.SECONDS.toNanos(15))throw new IllegalStateException("enterprise-choice-expired");
        guardHiredOffer(w,n);
        if(n.stage==Stage.MANAGE){if(n.businessRequest==null)dispatchBusiness(w,n);else pumpBusiness(w,n);return;}
        if(n.request==null){dispatchStage(w,n);return;}
        if(!n.request.answer().isDone())return;
        if(w.getTime()<n.requestTick||w.getTime()-n.requestTick>40
                ||System.nanoTime()-n.request.started()>TimeUnit.SECONDS.toNanos(2))throw new IllegalStateException("enterprise-answer-expired");
        var answer=n.request.answer().join();String c=answer.choice();
        if(!n.options.containsKey(c))throw new IllegalArgumentException("enterprise-unoffered-choice");
        UUID actor=n.stage==Stage.WORKER||n.stage==Stage.COUNTER?n.worker:n.enterprise.operatorId();
        var brain=EmeraldEnterpriseBrainState.get(w);n.request=null;
        if(n.stage==Stage.PLAN){
            installPlan(w,n.enterprise,actor,c,answer.model());
            decisionEvent(w,n,actor,c,goalOutcome(n.previousPlan,n.replanning,c),answer.model());
            // REPLAN completes one management action. A fresh choice belongs to the next normal round.
            if(n.replanning){brain.defer(n.enterprise.id(),w.getTime()+1200);pending=null;}
            else n.stage=Stage.MANAGE;
            return;
        }
        String outcome="selected";
        if(n.stage==Stage.WAGE&&!c.equals("WAIT")){
            var offer=selectedWageOffer(n.wageCandidates,c);
            if(!workerCandidates(w,n.enterprise,n.workMode).stream().anyMatch(candidate->candidate.resident().equals(offer.worker())&&candidate.availability().equals("ready"))
                    ||offer.wage()>enterpriseCash(w,n.enterprise)-reserved(w,n.enterprise.id()))throw new IllegalStateException("enterprise-worker-offer-no-longer-executable");
            n.worker=offer.worker();n.wage=offer.wage();outcome="offer-to:"+n.worker;
        }
        decisionEvent(w,n,actor,c,outcome,answer.model());
        if(c.equals("WAIT")||c.equals("HOLD")||c.equals("DECLINE")){
            if(n.stage==Stage.MANAGE)review.pause(n.enterprise.id(),n.enterprise.version(),n.requestTick,n.facts,n.options,n.externalReview);
            pending=null;return;
        }
        if(n.stage==Stage.WAGE){n.stage=Stage.WORKER;}
        else if(n.stage==Stage.WORKER||n.stage==Stage.COUNTER){
            if(c.equals("ACCEPT")){startJob(w,n,n.worker,n.wage);pending=null;}
            else if(c.startsWith("COUNTER_")){n.wage=Integer.parseInt(c.substring(8));n.stage=Stage.CONFIRM;}
            else throw new IllegalArgumentException("enterprise-worker-choice");
        }else if(n.stage==Stage.CONFIRM){if(c.equals("ACCEPT")){startJob(w,n,n.worker,n.wage);pending=null;}else pending=null;}
    }
    private void dispatchBusiness(ServerWorld w,Pending n){
        requirePublicActorsAvailable(w,n);
        if(w.getServer().getTickManager().isSprinting()||!EmeraldDecisionService.available(w))return;
        n.options=manageChoices(w,n.enterprise,true);n.facts=observation(w,n.enterprise,n.enterprise.operatorId());
        var external=EmeraldEnterpriseReview.externalFacts(EmeraldEnterpriseBrainState.get(w).events(),n.enterprise.id(),n.enterprise.operatorId());
        n.quantities=businessQuantities(w,n.enterprise,n.options);
        n.businessRequest=EmeraldDecisionService.requestBusiness(w,businessObservation(n.facts,n.quantities),n.options,n.quantities,BUSINESS_INSTRUCTIONS);
        if(n.businessRequest!=null){n.requestTick=w.getTime();n.externalReview=external;}
    }
    private void pumpBusiness(ServerWorld w,Pending n){
        if(!n.businessRequest.answer().isDone())return;
        if(w.getTime()<n.requestTick||w.getTime()-n.requestTick>40
                ||System.nanoTime()-n.businessRequest.started()>TimeUnit.SECONDS.toNanos(2))throw new IllegalStateException("enterprise-answer-expired");
        var decision=n.businessRequest.answer().join();String c=decision.action().choice();
        int amount=businessAmount(n.options,n.quantities,decision);
        var diagnostic=new LinkedHashMap<String,Object>();diagnostic.put("tick",w.getTime());diagnostic.put("request",n.businessRequest.id());
        diagnostic.put("enterprise",n.enterprise.id());diagnostic.put("action",rawChoice(decision.action()));
        var rawAmounts=new LinkedHashMap<String,Object>();decision.quantities().forEach((op,value)->rawAmounts.put(op,rawChoice(value)));
        diagnostic.put("quantities",Collections.unmodifiableMap(rawAmounts));diagnostic.put("quantityApproved",amount>0);diagnostic.put("model",decision.model());
        diagnostic.put("inputTokens",decision.inputTokens());diagnostic.put("outputTokens",decision.outputTokens());
        amountDecisions.addLast(Collections.unmodifiableMap(diagnostic));if(amountDecisions.size()>8)amountDecisions.removeFirst();
        var brain=EmeraldEnterpriseBrainState.get(w);var actor=n.enterprise.operatorId();
        decisionEvent(w,n,actor,c,"selected",decision.model());n.businessRequest=null;
        if(c.equals("WAIT")||c.equals("HOLD")){
            review.pause(n.enterprise.id(),n.enterprise.version(),n.requestTick,n.facts,n.options,n.externalReview);pending=null;return;
        }
        review.clear(n.enterprise.id());
        if(!manageChoices(w,n.enterprise,false).containsKey(c))throw new IllegalStateException("enterprise-action-no-longer-executable");
        n.operation=c;
        if(isTransfer(c)){
            decisionEvent(w,n,actor,c+"_"+amount,"selected",decision.model());
            var result=flow(w,n.enterprise,actor,c,amount,n.id,n.tick);
            decisionEvent(w,n,actor,c+"_"+amount,String.valueOf(result.get("status")),decision.model());accepted++;pending=null;
        }else if(c.equals("STOP")){
            stopVoluntarily(EmeraldEnterpriseState.lookup(w),brain,n.enterprise,actor);
            decisionEvent(w,n,actor,c,"stopped-owner-reopen-permitted",decision.model());pending=null;
        }
        else if(c.equals("PRODUCE")){startJob(w,n,actor,0);pending=null;}
        else if(c.equals("HARVEST_RESEED")){startYieldSeedJob(w,n,actor);pending=null;}
        else if(c.equals("ASK_PUBLIC_SEED")){
            review.pause(n.enterprise.id(),n.enterprise.version(),n.requestTick,n.facts,n.options,n.externalReview);
            pending=null;
            var result=EmeraldLaborService.requestProcurement(w,n.enterprise,n.id,n.tick,n.nanos);
            decisionEvent(w,n,actor,c,String.valueOf(result.get("status")),"java-handoff");
        }
        else if(c.equals("SELL")){EmeraldEnterpriseMarket.start(w,n.enterprise.id(),actor);pending=null;}
        else if(c.equals("APPROACH")){EmeraldEnterpriseMarket.operatorApproach(w,n.enterprise.id(),actor);pending=null;}
        else if(c.equals("HIRE")||c.equals("HIRE_YIELD")){n.workMode=hiringMode(c);n.stage=Stage.WAGE;}
        else if(c.equals("REPLAN")){n.previousPlan=currentPlan(w,n.enterprise);EmeraldEnterpriseBrainState.get(w).clearPlan(n.enterprise.id());n.replanning=true;n.stage=Stage.PLAN;}
        else throw new IllegalArgumentException("enterprise-unknown-business-action");
    }
    static Enterprise stopVoluntarily(EmeraldEnterpriseState state,EmeraldEnterpriseBrainState brain,Enterprise captured,UUID actor){
        if(!captured.enabled()||!captured.equals(state.get(captured.id()))||!actor.equals(captured.ownerId())||!actor.equals(captured.operatorId()))
            throw new IllegalArgumentException("enterprise-owner-stop-required");
        var stopped=state.setEnabled(captured.id(),actor,captured.version(),false);
        brain.allowOwnerReopen(stopped,actor);return stopped;
    }
    static Enterprise administrativeEnabled(EmeraldEnterpriseState state,EmeraldEnterpriseBrainState brain,Enterprise captured,boolean enabled){
        var changed=state.setEnabled(captured.id(),captured.ownerId(),captured.version(),enabled);
        if(brain!=null){brain.revokeOwnerReopen(captured.id());brain.revokeFirstOpen(captured.id());}return changed;
    }
    static Enterprise openFounded(EmeraldEnterpriseState state,EmeraldEnterpriseBrainState brain,Enterprise captured,UUID actor,boolean employment){
        if(!captured.equals(state.get(captured.id()))||!brain.mayFirstOpen(captured,actor))
            throw new IllegalArgumentException("enterprise-first-open-permission-required");
        var opened=state.setEnabled(captured.id(),actor,captured.version(),true);
        brain.employment(captured.id(),employment);brain.inquiries(captured.id(),false);
        brain.revokeFirstOpen(captured.id());brain.revokeOwnerReopen(captured.id());return opened;
    }
    public static Map<String,Object> authorizeFounding(ServerWorld w,UUID city,UUID owner,net.minecraft.util.math.BlockPos barrel,
            net.minecraft.util.math.BlockPos workstation,List<net.minecraft.util.math.BlockPos> crops){
        thread(w);var right=new FoundingAuthorization(UUID.randomUUID(),city,owner,barrel,workstation,crops,1);
        requireFoundingFacilities(w,right);
        var state=EmeraldEnterpriseState.initialize(w);state.authorizeFounding(right);
        return Map.of("authorization",right,"enterpriseCreated",false,"facilitiesClaimed",false,"currencyCreated",0,"goodsCreated",0,"persistence","normal-game-save");
    }
    public static Map<String,Object> revokeFounding(ServerWorld w,UUID id){
        thread(w);var state=EmeraldEnterpriseState.lookup(w);if(state==null)throw new IllegalArgumentException("enterprise-state-unavailable");
        var service=SERVICES.get(w.getServer());
        boolean revoked=revokeFounding(state,EmeraldEnterpriseBrainState.lookup(w),service==null?null:service.review,id);
        if(revoked&&service!=null&&service.pending!=null&&service.pending.stage==Stage.FOUND&&service.pending.founding.id().equals(id)){
            service.pending.request.answer().cancel(true);service.pending=null;
        }
        return Map.of("authorization",id,"status",revoked?"revoked":"not-active","enterpriseCreated",false);
    }
    static boolean revokeFounding(EmeraldEnterpriseState state,EmeraldEnterpriseBrainState brain,EmeraldEnterpriseReview review,UUID id){
        if(!state.revokeFounding(id))return false;
        if(brain!=null)brain.forgetFoundingDecision(id);if(review!=null)review.clear(id);return true;
    }
    private static VillagerEntity requireFounder(ServerWorld w,UUID city,UUID owner,net.minecraft.util.math.BlockPos workstation){
        var reg=EmeraldAccountRegistryState.lookup(w);var state=EmeraldEnterpriseState.lookup(w);
        if(reg==null||!reg.writable()||state!=null&&(!state.writable()||!state.scopeId().equals(reg.saveScopeId())))
            throw new IllegalStateException("enterprise-founding-scope-unavailable");
        var wallet=reg.personal(owner);
        if(wallet==null||!wallet.cityId().equals(city))throw new IllegalStateException("enterprise-founding-personal-account-required");
        EmeraldAccountService.paymentInventory(w,wallet);
        if(!(w.getEntity(owner) instanceof VillagerEntity actor)||!actor.isAlive()||actor.isRemoved()||actor.isBaby()
                ||actor.getWorld()!=w||actor.getVillagerData().getProfession()!=net.minecraft.village.VillagerProfession.FARMER)
            throw new IllegalStateException("enterprise-founding-original-farmer-required");
        var site=actor.getBrain().getOptionalRegisteredMemory(net.minecraft.entity.ai.brain.MemoryModuleType.JOB_SITE).orElse(null);
        if(site==null||!site.dimension().equals(w.getRegistryKey())||!site.pos().equals(workstation)||!w.isChunkLoaded(workstation)
                ||!w.getPointOfInterestStorage().test(workstation,actor.getVillagerData().getProfession().heldWorkstation()))
            throw new IllegalStateException("enterprise-founding-own-workstation-required");
        return actor;
    }
    private static net.minecraft.block.entity.BarrelBlockEntity requireFoundingFacilities(ServerWorld w,FoundingAuthorization right){
        var candidate=right.candidate();String problem=ownershipProblem(w,candidate);
        if(problem==null)problem=facilityProblem(w,candidate);if(problem!=null)throw new IllegalStateException(problem);
        requireFounder(w,right.cityId(),right.ownerId(),right.workstation());
        var view=new LoadedBlockView(w);problem=fieldCropProblem(view,right.crops());
        if(!view.complete()||problem!=null)throw new IllegalStateException(problem==null?"enterprise-facility-unloaded":problem);
        return EmeraldAccountService.emptyFoundingBarrel(w,right.barrel());
    }
    private static void requireStartupActor(ServerWorld w,UUID actor){
        var mode=JevServerService.get(w.getServer());
        if(!mode.remoteRequired()||!mode.remoteMode())throw new IllegalStateException("enterprise-startup-model-mode-required");
        if(!(w.getEntity(actor) instanceof VillagerEntity resident)||resident.isAiDisabled()
                ||!((dev.zyzy.jev.debug.VillagerDebugAccess)resident).jev$canConsiderEnterprise()
                ||EmeraldLaborService.actorUnavailableForPrivateConversation(w,actor)||!EmeraldLaborService.publicChoiceAvailable(w,actor)
                ||EmeraldEnterpriseInquiry.busy(w)||EmeraldEnterpriseMarket.busy(w)||EmeraldEnterpriseProduction.busy(w,actor)
                ||EmeraldWoodMarket.actorConversationBusy(w,actor)||EmeraldMarketService.actorConversationBusy(w,actor))
            throw new IllegalStateException("enterprise-startup-actor-unavailable");
    }
    private static Map<net.minecraft.util.math.BlockPos,net.minecraft.block.BlockState> foundingBlocks(ServerWorld w,FoundingAuthorization right){
        var blocks=new LinkedHashMap<net.minecraft.util.math.BlockPos,net.minecraft.block.BlockState>();var view=new LoadedBlockView(w);
        for(var p:right.facilities())blocks.put(p,view.getBlockState(p));
        for(var p:right.crops())blocks.put(p.down(),view.getBlockState(p.down()));
        if(!view.complete())throw new IllegalStateException("enterprise-facility-unloaded");return Map.copyOf(blocks);
    }
    private static void requireFirstOpen(ServerWorld w,Enterprise e){
        requireStartupActor(w,e.ownerId());var state=EmeraldEnterpriseState.lookup(w);var brain=EmeraldEnterpriseBrainState.lookup(w);
        if(state==null||!state.writable()||!e.equals(state.get(e.id()))||brain==null||!brain.mayFirstOpen(e,e.ownerId()))
            throw new IllegalStateException("enterprise-first-open-permission-required");
        requireFounder(w,e.cityId(),e.ownerId(),e.workstation());
        var reg=EmeraldAccountRegistryState.lookup(w);var account=reg.enterprise(e.id());
        if(account==null||!account.cityId().equals(e.cityId())||!e.barrel().equals(account.barrelPos()))
            throw new IllegalStateException("enterprise-first-open-account-required");
        EmeraldAccountService.paymentInventory(w,account);
        String problem=ownershipProblem(w,e);if(problem==null)problem=facilityProblem(w,e);if(problem!=null)throw new IllegalStateException(problem);
    }
    private Map<String,Object> companyOpeningFacts(ServerWorld w,Enterprise e){
        var brain=EmeraldEnterpriseBrainState.get(w);var stock=EmeraldAccountService.paymentInventory(w,EmeraldAccountRegistryState.lookup(w).enterprise(e.id()));
        return companyOpeningFacts(cash(stock),EmeraldLaborCargo.defaultCarrots(stock),availableFood(w,e.id(),stock),reserved(w,e.id()),
                EmeraldEnterpriseState.lookup(w).stats(e.id()),brain.employment(e.id()),brain.inquiries(e.id()));
    }
    static Map<String,Object> companyOpeningFacts(int emeralds,int carrots,int availableCarrots,int reservedWages,Stats stats,boolean employment,boolean inquiries){
        return Map.of("emeralds",emeralds,"carrots",carrots,"availableCarrots",availableCarrots,"reservedWages",reservedWages,
                "actualBusiness",businessResults(stats),"employmentEnabled",employment,"quoteRequestsEnabled",inquiries);
    }
    private void pumpStartup(ServerWorld w,Pending n){
        var state=EmeraldEnterpriseState.lookup(w);
        if(w!=n.world||state==null||!state.writable()||!n.scope.equals(state.scopeId()))throw new IllegalStateException("enterprise-startup-world-changed");
        if(w.getTime()<n.tick||w.getTime()-n.tick>300||System.nanoTime()-n.nanos>TimeUnit.SECONDS.toNanos(15))throw new IllegalStateException("enterprise-choice-expired");
        if(n.stage==Stage.FOUND){
            state.requireFounding(n.founding);requireStartupActor(w,n.actor);
            var barrel=requireFoundingFacilities(w,n.founding);
            if(w.getEntity(n.actor)!=n.founder||barrel!=n.foundingBarrel||!n.foundingBlocks.equals(foundingBlocks(w,n.founding)))
                throw new IllegalStateException("enterprise-founding-facilities-changed");
        }else requireFirstOpen(w,n.enterprise);
        if(!n.request.answer().isDone())return;
        if(w.getTime()<n.requestTick||w.getTime()-n.requestTick>40||System.nanoTime()-n.request.started()>TimeUnit.SECONDS.toNanos(2))throw new IllegalStateException("enterprise-answer-expired");
        var answer=n.request.answer().join();var choice=answer.choice();if(!n.options.containsKey(choice))throw new IllegalArgumentException("enterprise-unoffered-choice");
        var brain=EmeraldEnterpriseBrainState.get(w);var id=n.stage==Stage.FOUND?n.founding.id():n.enterprise.id();
        if(choice.equals("WAIT")){
            review.pause(id,n.stage==Stage.FOUND?n.founding.version():n.enterprise.version(),n.requestTick,n.facts,n.options);
            if(n.stage==Stage.FIRST_OPEN)brain.roundEvent(n.tick,w.getTime(),id,n.actor,"WAIT","owner-kept-new-farm-closed",answer.model());
        }else if(n.stage==Stage.FOUND){
            state.found(w,n.founding,brain,()->EmeraldAccountService.registerEnterprise(w,id));
            review.clear(id);accepted++;brain.roundEvent(n.tick,w.getTime(),id,n.actor,"FOUND","founded-stopped-first-opening-independent",answer.model());
        }else{
            openFounded(state,brain,n.enterprise,n.actor,choice.equals("OPEN_WITH_EMPLOYMENT"));
            review.clear(id);accepted++;brain.roundEvent(n.tick,w.getTime(),id,n.actor,choice,"first-opened-next-management-independent",answer.model());
        }
        // The key already exists from dispatch; no new cooldown allocation follows a successful claim.
        brain.defer(id,w.getTime()+1200);pending=null;
    }
    static Enterprise reopenStopped(EmeraldEnterpriseState state,EmeraldEnterpriseBrainState brain,Enterprise captured,UUID actor){
        if(!captured.equals(state.get(captured.id()))||!brain.mayOwnerReopen(captured,actor))
            throw new IllegalArgumentException("enterprise-owner-reopen-permission-required");
        var opened=state.setEnabled(captured.id(),actor,captured.version(),true);
        brain.revokeOwnerReopen(captured.id());return opened;
    }
    private static void requireOwnerReopen(ServerWorld w,Enterprise captured,UUID actor){
        thread(w);var state=EmeraldEnterpriseState.lookup(w);var accounts=EmeraldAccountRegistryState.lookup(w);var brain=EmeraldEnterpriseBrainState.lookup(w);
        var mode=JevServerService.get(w.getServer());
        if(!mode.remoteRequired()||!mode.remoteMode())throw new IllegalStateException("enterprise-owner-reopen-model-mode-required");
        if(!(w.getEntity(actor) instanceof VillagerEntity owner)||owner.isAiDisabled())throw new IllegalStateException("enterprise-owner-reopen-actor-disabled");
        if(state==null||!state.writable()||accounts==null||!accounts.writable()||!state.scopeId().equals(accounts.saveScopeId())
                ||!captured.equals(state.get(captured.id()))||brain==null||!brain.mayOwnerReopen(captured,actor))
            throw new IllegalStateException("enterprise-owner-reopen-permission-required");
        var personal=accounts.personal(actor);var company=accounts.enterprise(captured.id());
        if(personal==null||company==null||!personal.cityId().equals(captured.cityId())||!company.cityId().equals(captured.cityId())
                ||!captured.barrel().equals(company.barrelPos()))throw new IllegalStateException("enterprise-reopen-accounts-required");
        String problem=ownershipProblem(w,captured);if(problem==null)problem=facilityProblem(w,captured);
        if(problem!=null)throw new IllegalStateException(problem);
        if(EmeraldLaborService.actorUnavailableForPrivateConversation(w,actor)||EmeraldEnterpriseInquiry.busy(w)||EmeraldEnterpriseMarket.busy(w)
                ||EmeraldEnterpriseProduction.busy(w,actor))throw new IllegalStateException("enterprise-owner-reopen-busy");
    }
    private Map<String,Object> ownerReopenObservation(ServerWorld w,Enterprise e){
        var brain=EmeraldEnterpriseBrainState.get(w);var reg=EmeraldAccountRegistryState.lookup(w);
        var stock=EmeraldAccountService.paymentInventory(w,reg.enterprise(e.id()));
        var company=Map.<String,Object>of("emeralds",cash(stock),"carrots",EmeraldLaborCargo.defaultCarrots(stock),
                "availableCarrots",availableFood(w,e.id(),stock),"reservedWages",reserved(w,e.id()),
                "actualBusiness",businessResults(EmeraldEnterpriseState.lookup(w).stats(e.id())),
                "employmentEnabled",brain.employment(e.id()),"quoteRequestsEnabled",brain.inquiries(e.id()));
        return ownerReopenObservation(e,personalFacts(w,e,e.ownerId()),company,brain.events());
    }
    static Map<String,Object> ownerReopenObservation(Enterprise e,Map<String,Object> personal,Map<String,Object> company,List<EmeraldEnterpriseBrainState.Event> events){
        if(e.enabled())throw new IllegalArgumentException("enterprise-stopped-required");
        var out=new LinkedHashMap<String,Object>(personal);out.put("schema","private-enterprise-owner-reopen-v1");out.put("stage","REOPEN");out.put("role","owner");
        out.put("actor",e.ownerId().toString());out.put("enterprise",Map.of("id",e.id().toString(),"city",e.cityId().toString(),
                "owner",e.ownerId().toString(),"operator",e.operatorId().toString(),"version",e.version(),"enabled",false));
        out.put("facilities",Map.of("barrel",coordinates(e.barrel()),"workstation",coordinates(e.workstation()),"crops",e.crops().stream().map(EmeraldEnterpriseService::coordinates).toList(),
                "readiness","Ownership and loaded native facilities were valid at capture; later production needs its own checks."));
        out.put("reopenPermission",Map.of("source","successful-model-owner-STOP","owner",e.ownerId().toString(),"stoppedVersion",e.version()));
        out.put("company",Collections.unmodifiableMap(new LinkedHashMap<>(company)));
        out.put("stockOwnership","Company food is business property; REOPEN moves no food, cash or wages.");
        out.put("recentOwnActions",recentActions(events,e.id(),e.ownerId()));out.put("forecast",FORECAST_MEANING);return Collections.unmodifiableMap(out);
    }
    private static List<Integer> coordinates(net.minecraft.util.math.BlockPos pos){return List.of(pos.getX(),pos.getY(),pos.getZ());}
    static Map<String,Object> foundingObservation(FoundingAuthorization right,Map<String,Object> personal){
        var out=new LinkedHashMap<String,Object>(personal);out.put("schema","private-enterprise-founding-v1");out.put("stage","FOUND");out.put("role","owner");
        out.put("actor",right.ownerId().toString());out.put("enterprise","not-created");
        out.put("foundingAuthorization",Map.of("id",right.id().toString(),"city",right.cityId().toString(),"owner",right.ownerId().toString(),"version",right.version(),"source","explicit-lawful-founding-rights-only"));
        out.put("facilities",Map.of("barrel",coordinates(right.barrel()),"workstation",coordinates(right.workstation()),"crops",right.crops().stream().map(EmeraldEnterpriseService::coordinates).toList(),"barrelContents","empty-at-capture"));
        out.put("forecast",FORECAST_MEANING);return Collections.unmodifiableMap(out);
    }
    static Map<String,Object> firstOpenObservation(Enterprise e,Map<String,Object> personal,Map<String,Object> company){
        var out=new LinkedHashMap<String,Object>(personal);out.put("schema","private-enterprise-first-open-v1");out.put("stage","FIRST_OPEN");out.put("role","owner");out.put("actor",e.ownerId().toString());
        out.put("enterprise",Map.of("id",e.id().toString(),"city",e.cityId().toString(),"owner",e.ownerId().toString(),"operator",e.operatorId().toString(),"version",e.version(),"enabled",e.enabled()));
        out.put("firstOpenPermission",Map.of("source","successful-model-FOUND","owner",e.ownerId().toString(),"version",e.version()));
        out.put("facilities",Map.of("barrel",coordinates(e.barrel()),"workstation",coordinates(e.workstation()),"crops",e.crops().stream().map(EmeraldEnterpriseService::coordinates).toList()));
        out.put("company",Collections.unmodifiableMap(new LinkedHashMap<>(company)));out.put("forecast",FORECAST_MEANING);return Collections.unmodifiableMap(out);
    }
    private void pumpOwnerReopen(ServerWorld w,Pending n){
        var state=EmeraldEnterpriseState.lookup(w);
        if(w!=n.world||state==null||!n.scope.equals(state.scopeId()))throw new IllegalStateException("enterprise-reopen-world-changed");
        requireOwnerReopen(w,n.enterprise,n.enterprise.ownerId());
        if(w.getTime()<n.tick||w.getTime()-n.tick>300||System.nanoTime()-n.nanos>TimeUnit.SECONDS.toNanos(15))throw new IllegalStateException("enterprise-choice-expired");
        if(!n.request.answer().isDone())return;
        if(w.getTime()<n.requestTick||w.getTime()-n.requestTick>40||System.nanoTime()-n.request.started()>TimeUnit.SECONDS.toNanos(2))
            throw new IllegalStateException("enterprise-answer-expired");
        var answer=n.request.answer().join();var choice=answer.choice();if(!n.options.containsKey(choice))throw new IllegalArgumentException("enterprise-unoffered-choice");
        var brain=EmeraldEnterpriseBrainState.get(w);var owner=n.enterprise.ownerId();
        if(choice.equals("WAIT")){
            brain.roundEvent(n.tick,w.getTime(),n.enterprise.id(),owner,"WAIT","owner-kept-stopped",answer.model());
            review.pause(n.enterprise.id(),n.enterprise.version(),n.requestTick,n.facts,n.options);
        }else{
            reopenStopped(EmeraldEnterpriseState.lookup(w),brain,n.enterprise,owner);review.clear(n.enterprise.id());accepted++;
            brain.roundEvent(n.tick,w.getTime(),n.enterprise.id(),owner,"REOPEN","reopened-next-management-independent",answer.model());
        }
        brain.defer(n.enterprise.id(),w.getTime()+1200);pending=null;
    }
    private static void decisionEvent(ServerWorld w,Pending n,UUID actor,String choice,String result,String provider){
        var brain=EmeraldEnterpriseBrainState.get(w);
        brain.roundEvent(n.tick,w.getTime(),n.enterprise.id(),actor,choice,result,provider);
        if(!actor.equals(n.enterprise.operatorId()))brain.roundEvent(n.tick,w.getTime(),n.enterprise.id(),n.enterprise.operatorId(),"WORKER:"+choice,"selected-by:"+actor,provider);
    }
    private static boolean isTransfer(String operation){return Set.of("INVEST","SEED","TAKE_FOOD","RETURN","DISTRIBUTE").contains(operation);}
    static Map<String,String> numericAmounts(int maximum){
        if(maximum<1||maximum>64)throw new IllegalArgumentException("enterprise-invalid-quantity-limit");
        var out=new LinkedHashMap<String,String>();for(int i=1;i<=maximum;i++)out.put(Integer.toString(i),Integer.toString(i));
        return Collections.unmodifiableMap(out);
    }
    private static Map<String,Map<String,String>> businessQuantities(ServerWorld w,Enterprise e,Map<String,String> actions){
        var out=new LinkedHashMap<String,Map<String,String>>();
        actions.keySet().stream().filter(EmeraldEnterpriseService::isTransfer).forEach(op->out.put(op,numericAmounts(amountLimit(w,e,op))));
        return Collections.unmodifiableMap(out);
    }
    static Map<String,Object> businessObservation(Map<String,Object> facts,Map<String,Map<String,String>> quantities){
        var out=new LinkedHashMap<String,Object>(stageObservation(facts));out.put("stage","MANAGE");
        var transfers=new LinkedHashMap<String,Object>();quantities.forEach((op,values)->{
            var flow=amountTransfer(op,values.size());
            transfers.put(op,Map.of("from",compactInventory(flow.get("from")),"to",compactInventory(flow.get("to")),
                    "item",((String)flow.get("item")).substring("minecraft:".length()),"maximum",flow.get("maximum")));
        });out.put("transfers",Collections.unmodifiableMap(transfers));
        return Collections.unmodifiableMap(out);
    }
    static Map<String,Object> stageObservation(Map<String,Object> facts){
        var out=new LinkedHashMap<String,Object>(facts);
        // Equivalent constant explanations, not a reduction of resource facts or recorded history.
        if(out.containsKey("mealPendingMeaning"))out.put("mealPendingMeaning","If mealPending: one own meal due; company food cannot feed it.");
        if(out.containsKey("stockOwnership"))out.put("stockOwnership","Company food isn't private food.");
        if(out.containsKey("task")&&!out.containsKey("workMethod"))out.put("task",out.containsKey("ownYieldSeedAvailability")?"PRODUCE: company seed/all gross. HARVEST_RESEED: self only, one real yield seed/all net, wage0.":"One mature crop: company seed, replant, all gross to barrel.");
        // Preserve every field and row; repeated JSON keys are encoded once for these bounded histories.
        for(var name:List.of("publicMarket","publicResponses","recentOwnActions","recentOwnPurchases","visibleWorkers","visibleBuyers")){
            if(out.get(name) instanceof List<?> history&&!history.isEmpty())out.put(name,historyTable(history));
        }
        return Collections.unmodifiableMap(out);
    }
    private static String compactInventory(Object source){return switch((String)source){case "your-personal-inventory"->"self";case "your-enterprise-barrel"->"company";default->throw new IllegalArgumentException("enterprise-transfer-inventory");};}
    static Map<String,Object> historyTable(List<?> history){
        var columns=new LinkedHashSet<String>();
        for(var row:history){if(!(row instanceof Map<?,?> fields))throw new IllegalArgumentException("enterprise-invalid-history");
            for(var key:fields.keySet()){if(!(key instanceof String column))throw new IllegalArgumentException("enterprise-invalid-history");columns.add(column);}}
        var labels=new LinkedHashMap<String,Integer>();int labelBytes=0,occurrences=0;
        var results=new LinkedHashMap<String,Integer>();int resultBytes=0,resultOccurrences=0;
        for(var row:history)if(((Map<?,?>)row).get("steps") instanceof List<?> steps)for(var step:steps){
            if(!(step instanceof List<?> pair)||(pair.size()!=2&&pair.size()!=3)||!(pair.getFirst() instanceof String label))throw new IllegalArgumentException("enterprise-history-step");
            labels.computeIfAbsent(label,ignored->labels.size());labelBytes+=label.length()+2;occurrences++;
            if(pair.size()==3&&pair.get(1) instanceof String result){results.computeIfAbsent(result,ignored->results.size());resultBytes+=result.length()+2;resultOccurrences++;}
        }
        boolean indexed=labelBytes>16+labels.keySet().stream().mapToInt(label->label.length()+3).sum()+occurrences*Integer.toString(Math.max(0,labels.size()-1)).length();
        boolean resultsIndexed=resultBytes>18+results.keySet().stream().mapToInt(result->result.length()+3).sum()+resultOccurrences*Integer.toString(Math.max(0,results.size()-1)).length();
        var rows=new ArrayList<Object>();var presence=new ArrayList<Object>();boolean sparse=false;
        for(var row:history){var fields=(Map<?,?>)row;var values=new ArrayList<Object>();
            // A presence mask distinguishes absent keys from explicit null without losing original information.
            var present=new ArrayList<Integer>();int columnIndex=0;for(var column:columns){Object value=fields.get(column);
                if((indexed||resultsIndexed)&&column.equals("steps")&&value instanceof List<?> steps)value=steps.stream().map(step->{var pair=(List<?>)step;var encoded=new ArrayList<Object>(pair);
                    if(indexed)encoded.set(0,labels.get((String)pair.getFirst()));
                    if(resultsIndexed&&pair.size()==3&&pair.get(1) instanceof String)encoded.set(1,results.get((String)pair.get(1)));
                    return Collections.unmodifiableList(encoded);}).toList();
                values.add(value);if(fields.containsKey(column))present.add(columnIndex);columnIndex++;}
            rows.add(Collections.unmodifiableList(values));presence.add(List.copyOf(present));sparse|=present.size()!=columns.size();
        }
        var table=new LinkedHashMap<String,Object>();table.put("columns",List.copyOf(columns));table.put("rows",List.copyOf(rows));
        if(sparse)table.put("present",List.copyOf(presence));if(indexed)table.put("stepLabels",List.copyOf(labels.keySet()));if(resultsIndexed)table.put("resultLabels",List.copyOf(results.keySet()));return Collections.unmodifiableMap(table);
    }
    static int businessAmount(Map<String,String> actions,Map<String,Map<String,String>> quantities,JevBusinessDecision decision){
        String operation=decision.action().choice();
        if(!actions.containsKey(operation)||!quantities.keySet().equals(decision.quantities().keySet()))throw new IllegalArgumentException("enterprise-unoffered-business-choice");
        for(var answer:decision.quantities().entrySet())if(!quantities.get(answer.getKey()).containsKey(answer.getValue().choice()))throw new IllegalArgumentException("enterprise-unoffered-quantity");
        if(!isTransfer(operation))return 0;
        var answer=decision.quantities().get(operation);
        if(answer==null)throw new IllegalArgumentException("enterprise-missing-quantity");
        int amount=Integer.parseInt(answer.choice());if(amount<1||amount>64)throw new IllegalArgumentException("enterprise-invalid-amount");return amount;
    }
    static int approvedAmount(String operation,Map<String,String> offered,JevAmountDecision decision){
        String approval=decision.approval().choice(),quantity=decision.quantity().choice();
        if(!Set.of("PROCEED","WAIT").contains(approval)||!offered.containsKey(quantity)
                ||!quantity.startsWith(operation+"_"))throw new IllegalArgumentException("enterprise-unoffered-amount");
        int amount=Integer.parseInt(quantity.substring(operation.length()+1));
        if(amount<1||amount>64)throw new IllegalArgumentException("enterprise-invalid-amount");
        return approval.equals("PROCEED")?amount:0;
    }
    private static Map<String,Object> rawChoice(JevChoiceAnswer answer){
        return Map.of("choice",answer.choice(),"confidence",answer.confidence(),"probabilities",answer.probabilities());
    }
    private void dispatchStage(ServerWorld w,Pending n){
        requirePublicActorsAvailable(w,n);
        guardHiredOffer(w,n);
        if(w.getServer().getTickManager().isSprinting()||!EmeraldDecisionService.available(w))return;var e=n.enterprise;Map<String,String> choices=new LinkedHashMap<>();choices.put("WAIT","Wait without moving items or approving work.");
        UUID actor=e.operatorId();String instruction=n.workMode==SeedSource.HIRED_HARVEST_YIELD?YIELD_LABOR_INSTRUCTIONS:LABOR_INSTRUCTIONS;
        {
            int free=Math.max(0,enterpriseCash(w,e)-reserved(w,e.id()));
            if(n.stage==Stage.PLAN){choices.clear();choices.putAll(GOALS);instruction=GOAL_INSTRUCTIONS;}
            else if(n.stage==Stage.WAGE){n.wageCandidates=workerCandidates(w,e,n.workMode);choices.putAll(wageOfferChoices(n.wageCandidates,free));}
            else if(n.stage==Stage.WORKER){actor=n.worker;instruction=n.workMode==SeedSource.HIRED_HARVEST_YIELD?YIELD_WORKER_INSTRUCTIONS:WORKER_INSTRUCTIONS;choices.put("DECLINE","Refuse this job; keep private assets.");if(free>=n.wage)choices.put("ACCEPT","Accept exactly "+n.wage+" Emeralds after complete actual job.");if(EmeraldDecisionService.remaining(w)>=2)for(int a=1;a<=Math.min(64,free);a++)if(a!=n.wage)choices.put("COUNTER_"+a,"Ask operator to approve "+a+" Emeralds for this same job.");}
            else if(n.stage==Stage.CONFIRM){choices.put("DECLINE","Refuse worker counteroffer, no job or wage.");if(free>=n.wage)choices.put("ACCEPT","Approve worker's exact "+n.wage+" Emerald counteroffer for actual completed job.");}
        }
        var obs=observation(w,e,actor);obs.put("stage",n.stage.name());obs.put("selectedOperation",n.operation);if(n.stage==Stage.WAGE||n.stage==Stage.WORKER||n.stage==Stage.CONFIRM||n.stage==Stage.COUNTER)publicWorkTask(obs,n.workMode);if(n.wage>0)obs.put("offeredWage",n.wage);
        if(n.stage==Stage.WAGE)obs.put("visibleWorkers",workerOfferFacts(n.wageCandidates));
        else if(n.worker!=null&&actor.equals(e.operatorId()))obs.put("offeredWorker",n.worker.toString());
        n.options=Collections.unmodifiableMap(choices);
        n.request=EmeraldDecisionService.request(w,stageObservation(n.stage==Stage.PLAN?goalDecisionObservation(obs,n.previousPlan,n.replanning):obs),n.options,instruction);
        if(n.request!=null)n.requestTick=w.getTime();
    }
    private void startJob(ServerWorld w,Pending n,UUID worker,int wage){
        guardHiredOffer(w,n);
        if(("HIRE".equals(n.operation)||"HIRE_YIELD".equals(n.operation))&&n.workMode!=hiringMode(n.operation))throw new IllegalStateException("enterprise-contract-mode-changed");
        if(wage<0||wage>64||wage>enterpriseCash(w,n.enterprise)-reserved(w,n.enterprise.id()))throw new IllegalStateException("enterprise-insufficient-unreserved-cash");
        if(n.workMode==SeedSource.HIRED_HARVEST_YIELD&&!"HIRE_YIELD".equals(n.operation))throw new IllegalStateException("enterprise-contract-mode-changed");
        var result=n.workMode==SeedSource.HIRED_HARVEST_YIELD
                ?EmeraldEnterpriseProduction.startHiredYieldSeed(w,n.enterprise.id(),n.enterprise.operatorId(),worker,n.id,wage)
                :EmeraldEnterpriseProduction.start(w,n.enterprise.id(),n.enterprise.operatorId(),worker,n.id,wage);
        if(!result.started())throw new IllegalStateException("enterprise-job-"+result.reason());
        var brain=EmeraldEnterpriseBrainState.get(w);brain.roundEvent(n.tick,w.getTime(),n.enterprise.id(),worker,"JOB",result+";seedSource="+n.workMode.name()+";wage="+wage,"jev-authorized");
        if(!worker.equals(n.enterprise.operatorId()))brain.roundEvent(n.tick,w.getTime(),n.enterprise.id(),n.enterprise.operatorId(),"JOB",result+";seedSource="+n.workMode.name()+";wage="+wage,"jev-authorized");accepted++;
    }
    private void startYieldSeedJob(ServerWorld w,Pending n,UUID actor) {
        var result=EmeraldEnterpriseProduction.startYieldSeed(w,n.enterprise.id(),actor,n.id);
        if(!result.started())throw new IllegalStateException("enterprise-job-"+result.reason());
        EmeraldEnterpriseBrainState.get(w).roundEvent(n.tick,w.getTime(),n.enterprise.id(),actor,"JOB",
                result+";seedSource=HARVEST_YIELD;wage=0;net=unknown-until-real-harvest","jev-authorized");
        accepted++;
    }
    static void validateCurrentWorkerOffer(UUID selectedWorker,int wage,List<WorkerCandidate> current,int freeCash) {
        if(selectedWorker==null||wage<1||wage>64||wage>freeCash
                ||current.stream().noneMatch(c->c.resident().equals(selectedWorker)&&c.availability().equals("ready")))
            throw new IllegalStateException("enterprise-worker-offer-no-longer-executable");
    }
    private static void guardHiredOffer(ServerWorld w,Pending n) {
        if(n.workMode!=SeedSource.HIRED_HARVEST_YIELD||n.stage==Stage.WAGE)return;
        if(!"HIRE_YIELD".equals(n.operation))throw new IllegalStateException("enterprise-contract-mode-changed");
        validateCurrentWorkerOffer(n.worker,n.wage,workerCandidates(w,n.enterprise,n.workMode),availableWages(w,n.enterprise));
    }
    private static void requirePublicActorsAvailable(ServerWorld w,Pending n){
        if(EmeraldLaborService.actorUnavailableForPrivateConversation(w,n.enterprise.operatorId())
                ||n.worker!=null&&EmeraldLaborService.actorUnavailableForPrivateConversation(w,n.worker))
            throw new IllegalStateException("enterprise-actor-public-busy");
    }
    static SeedSource hiringMode(String operation) {
        return switch(operation){case "HIRE"->SeedSource.COMPANY_STOCK;case "HIRE_YIELD"->SeedSource.HIRED_HARVEST_YIELD;default->throw new IllegalArgumentException("enterprise-hiring-operation");};
    }
    static void publicWorkTask(Map<String,Object> obs,SeedSource mode) {
        if(mode!=SeedSource.COMPANY_STOCK&&mode!=SeedSource.HIRED_HARVEST_YIELD)throw new IllegalArgumentException("enterprise-contract-mode");
        obs.put("workMethod",mode.name());obs.put("seedSource",mode.name());
        obs.put("task",mode==SeedSource.HIRED_HARVEST_YIELD
                ?"HIRE_YIELD: employee harvests authorized mature crop, consumes one actual yield carrot to replant, delivers all net G-1 to company then earns exact agreed positive Emerald wage at company barrel; yield unknown, private seed untouched."
                :"HIRE: company supplies seed, worker replants and delivers entire gross to company for exact agreed Emerald wage.");
    }
    private static boolean hasReadyYieldWorker(ServerWorld w,Enterprise e){
        return workerCandidates(w,e,SeedSource.HIRED_HARVEST_YIELD).stream().anyMatch(c->c.availability().equals("ready"));
    }
    private static boolean hasReadyWorker(ServerWorld w,Enterprise e){
        return workerCandidates(w,e).stream().anyMatch(c->c.availability().equals("ready"));
    }
    record WorkerCandidate(UUID resident,String profession,String availability){}
    record WageOffer(UUID worker,int wage){}
    static Map<String,String> wageOfferChoices(List<WorkerCandidate> candidates,int cash){
        if(candidates.size()>2||cash<0)throw new IllegalArgumentException("enterprise-invalid-worker-offers");
        var out=new LinkedHashMap<String,String>();
        for(int i=0;i<candidates.size();i++)if(candidates.get(i).availability().equals("ready"))
            for(int wage=1;wage<=Math.min(64,cash);wage++)out.put("OFFER_"+(i+1)+"_"+wage,"worker_"+(i+1)+": "+wage);
        return Collections.unmodifiableMap(out);
    }
    static WageOffer selectedWageOffer(List<WorkerCandidate> candidates,String choice){
        if(!wageOfferChoices(candidates,64).containsKey(choice))throw new IllegalArgumentException("enterprise-unoffered-worker-wage");
        var parts=choice.split("_");return new WageOffer(candidates.get(Integer.parseInt(parts[1])-1).resident(),Integer.parseInt(parts[2]));
    }
    private static LinkedHashMap<String,Object> personalFacts(ServerWorld w,Enterprise e,UUID actor){
        return personalFacts(w,e.cityId(),actor);
    }
    private static LinkedHashMap<String,Object> personalFacts(ServerWorld w,UUID city,UUID actor){
        var reg=EmeraldAccountRegistryState.lookup(w);var wallet=reg.personal(actor);var resident=(VillagerEntity)w.getEntity(actor);
        var inv=EmeraldAccountService.paymentInventory(w,wallet);var food=((ResidentFoodAccess)resident).jev$foodState();
        int privateCarrots=Math.max(0,ResidentFoodState.carrots(inv)-EmeraldLaborState.publicCargo(w,city,actor));
        int plantingReserve=resident.getVillagerData().getProfession()==net.minecraft.village.VillagerProfession.FARMER?1:0;
        var timing=ResidentFoodObservation.facts(w,city,resident);
        return personalFacts(cash(inv),privateCarrots,plantingReserve,food.pending(),resident.getVillagerData().getProfession().toString(),timing,
                EmeraldPersonalCashFlow.observe(w,wallet,actor));
    }
    static LinkedHashMap<String,Object> personalFacts(int emeralds,int privateCarrots,int plantingReserve,
            boolean pending,String profession,Map<String,Object> foodTiming,Map<String,Object> cashFlow){
        var obs=new LinkedHashMap<String,Object>();
        obs.put("ownEmeralds",emeralds);obs.put("ownCarrots",privateCarrots);obs.put("plantingReserve",plantingReserve);
        obs.put("consumableCarrots",Math.max(0,privateCarrots-plantingReserve));obs.put("mealPending",pending);
        obs.put("mealPendingMeaning","true means one own meal is already due; holding enterprise stock does not feed it");
        obs.put("profession",profession);obs.putAll(foodTiming);
        obs.put("ownCashFlow",Collections.unmodifiableMap(new LinkedHashMap<>(cashFlow)));
        return obs;
    }
    /** The operator's own context only; caller must never attach it to an independent buyer's request. */
    static Map<String,Object> operatorMarketContext(ServerWorld w,Enterprise e){
        thread(w);authorize(w,e,e.operatorId());
        var brain=EmeraldEnterpriseBrainState.get(w);
        var out=new LinkedHashMap<>(operatorMarketContext(e,brain.plan(e.id()),w.getTime(),personalFacts(w,e,e.operatorId()),
                EmeraldEnterpriseState.lookup(w).stats(e.id()),brain.events(),brain.employment(e.id()),reserved(w,e.id()),
                EmeraldEnterpriseProduction.observation(w,e.id(),e.operatorId(),e.operatorId())));
        out.put("ownYieldSeedAvailability",EmeraldEnterpriseProduction.previewYieldSeed(w,e.id(),e.operatorId()));
        return Collections.unmodifiableMap(out);
    }
    static Map<String,Object> procurementObservation(ServerWorld w,Enterprise e){
        thread(w);authorize(w,e,e.operatorId());var obs=new LinkedHashMap<>(get(w.getServer()).observation(w,e,e.operatorId()));
        obs.put("stage","PUBLIC_PROCUREMENT_BUY");obs.put("buyerRole","ENTERPRISE");return stageObservation(obs);
    }
    static Map<String,Object> operatorMarketContext(Enterprise e,EmeraldEnterpriseBrainState.Plan plan,long tick,
            Map<String,Object> needs,Stats stats,List<EmeraldEnterpriseBrainState.Event> events,
            boolean employment,long reserved,String production){
        var out=new LinkedHashMap<String,Object>();var current=currentPlan(plan,e,tick);
        out.put("goal",current==null?"unselected":current.goal().name());
        out.put("ownNeeds",Collections.unmodifiableMap(new LinkedHashMap<>(needs)));
        out.put("actualBusiness",businessResults(stats));out.put("recentOwnActions",recentActions(events,e.id(),e.operatorId()));
        out.put("employmentEnabled",employment);out.put("currentCashUses",employment?List.of("separately-approved-real-worker-wages"):List.of());
        out.put("reservedWages",reserved);out.put("ownProductionAvailability",production);
        return Collections.unmodifiableMap(out);
    }
    private Map<String,Object> observation(ServerWorld w,Enterprise e,UUID actor){
        var reg=EmeraldAccountRegistryState.lookup(w);var obs=personalFacts(w,e,actor);
        obs.put("schema","private-enterprise-v1");obs.put("role",actor.equals(e.operatorId())?"operator":"worker");
        obs.put("stockOwnership","Enterprise carrots are business property, not this actor's personal meals.");
        obs.put("task","one mature carrot crop, enterprise seed, replant, entire gross to enterprise barrel");
        if(actor.equals(e.operatorId())){obs.put("task","PRODUCE: pre-existing company seed, all gross delivered. HARVEST_RESEED: self only, consume one actual yield carrot to replant, all net delivered, wage0, yield unknown.");var stock=EmeraldAccountService.paymentInventory(w,reg.enterprise(e.id()));obs.put("enterpriseEmeralds",cash(stock));obs.put("enterpriseCarrots",EmeraldLaborCargo.defaultCarrots(stock));obs.put("reservedWages",reserved(w,e.id()));obs.put("availableCompanyCarrots",availableFood(w,e.id(),stock));var stats=EmeraldEnterpriseState.lookup(w).stats(e.id());obs.put("actualBusiness",businessResults(stats));obs.put("publicMarket",EmeraldEconomyState.get(w).marketHistory(e.cityId()));}
        if(actor.equals(e.operatorId())) {
            var plan=currentPlan(w,e);obs.put("goal",plan==null?"unselected":plan.goal().name());
            obs.put("employmentEnabled",EmeraldEnterpriseBrainState.get(w).employment(e.id()));
            obs.put("quoteRequestsEnabled",EmeraldEnterpriseBrainState.get(w).inquiries(e.id()));
            obs.put("currentCashUses",EmeraldEnterpriseBrainState.get(w).employment(e.id())?List.of("separately-approved-real-worker-wages"):List.of());
            obs.put("readyWorkerVisible",hasReadyWorker(w,e));
            obs.put("readyYieldWorkerVisible",hasReadyYieldWorker(w,e));
            obs.put("visibleWorkers",visibleWorkers(w,e));
            obs.put("minimumPositiveWage",1);
            obs.put("visibleBuyers",EmeraldEnterpriseMarket.opportunities(w,e));
            obs.put("ownProductionAvailability",EmeraldEnterpriseProduction.observation(w,e.id(),e.operatorId(),e.operatorId()));
            obs.put("ownYieldSeedAvailability",EmeraldEnterpriseProduction.previewYieldSeed(w,e.id(),e.operatorId()));
            obs.put("nearOwnBarrel",near(w,actor,e));
            var market=EmeraldEconomyState.lookup(w);obs.put("publicResponses",market==null?List.of():market.marketFeedback(e.cityId()));
        }
        obs.put("recentOwnActions",recentActions(EmeraldEnterpriseBrainState.get(w).events(),e.id(),actor));
        obs.put("forecast",FORECAST_MEANING);return obs;
    }
    /** Physical food and cash outcomes, never a policy or a second spendable account. */
    static Map<String,Object> businessResults(Stats stats) {
        var results=new LinkedHashMap<String,Object>();
        results.put("capitalIn",stats.capitalIn());results.put("capitalReturned",stats.capitalReturned());
        results.put("sales",stats.sales());results.put("wages",stats.wages());results.put("purchases",stats.purchases());
        results.put("distributions",stats.distributions());results.put("seedConsumed",stats.seedConsumed());
        results.put("grossProduced",stats.grossProduced());results.put("delivered",stats.delivered());
        results.put("stockWithdrawn",stats.stockWithdrawn());
        results.put("seedContributed",stats.seedContributed()==null?"unknown":stats.seedContributed());
        results.put("netCarrotsProduced",stats.netProducedCarrots());
        results.put("netCarrotsToOwner",stats.ownerFoodNet()==null?"unknown":stats.ownerFoodNet());
        results.put("operatingEmeraldResult",stats.operatingCashResult());
        return Collections.unmodifiableMap(results);
    }
    private record ActionRound(long tick,boolean known){}
    static List<EmeraldEnterpriseBrainState.Event> recentActionEvents(List<EmeraldEnterpriseBrainState.Event> events,UUID enterprise,UUID actor) {
        var own=events.stream().filter(e->e.enterprise().equals(enterprise)&&e.actor().equals(actor)).toList();
        var rounds=new LinkedHashSet<ActionRound>();own.forEach(e->rounds.add(actionRound(e)));
        var visible=rounds.stream().skip(Math.max(0,rounds.size()-4)).collect(java.util.stream.Collectors.toSet());
        return own.stream().filter(e->visible.contains(actionRound(e))).toList();
    }
    private static ActionRound actionRound(EmeraldEnterpriseBrainState.Event event){
        return new ActionRound(event.roundTick()==null?event.tick():event.roundTick(),event.roundTick()!=null);
    }
    static List<Map<String,Object>> recentActions(List<EmeraldEnterpriseBrainState.Event> events,UUID enterprise,UUID actor) {
        var rounds=new LinkedHashMap<ActionRound,LinkedHashMap<String,Object>>();
        for(var event:recentActionEvents(events,enterprise,actor)){
            var key=actionRound(event);
            var round=rounds.computeIfAbsent(key,ignored->{var row=new LinkedHashMap<String,Object>();row.put("tick",key.tick());row.put("steps",new ArrayList<List<?>>());return row;});
            var steps=(List<List<?>>)round.get("steps");
            if(event.choice().startsWith("MARKET:")&&event.provider().equals("jev-market-facts")){
                var memory=EmeraldEnterpriseMarketMemory.decoded(event.result());
                steps.addAll((List<List<?>>)memory.get("steps"));memory.forEach((k,v)->{if(!k.equals("steps"))round.put(k,v);});
            }else steps.add(event.roundTick()==null?List.of(event.choice(),event.result()):List.of(event.choice(),event.result(),event.tick()));
        }
        return rounds.entrySet().stream()
                .map(row->{row.getValue().put("steps",List.copyOf((List<?>)row.getValue().get("steps")));return Collections.<String,Object>unmodifiableMap(row.getValue());}).toList();
    }
    static EmeraldEnterpriseBrainState.Plan currentPlan(EmeraldEnterpriseBrainState.Plan plan,Enterprise enterprise,long tick){
        return plan!=null&&plan.actor().equals(enterprise.operatorId())&&plan.version()==enterprise.version()&&plan.tick()<=tick?plan:null;
    }
    static Map<String,Object> goalDecisionObservation(Map<String,Object> facts,EmeraldEnterpriseBrainState.Plan previous,boolean replanning){
        var out=new LinkedHashMap<String,Object>(facts);
        if(replanning)out.put("replanningFrom",previous==null?"unknown":previous.goal().name());
        return Collections.unmodifiableMap(out);
    }
    static String goalOutcome(EmeraldEnterpriseBrainState.Plan previous,boolean replanning,String selected){
        var goal=EmeraldEnterpriseGoal.valueOf(selected);
        if(!replanning)return "goal-selected";
        if(previous==null)return "goal-selected; previous unknown";
        return previous.goal()==goal?"goal-retained":"goal-revised-from:"+previous.goal().name();
    }
    private static EmeraldEnterpriseBrainState.Plan currentPlan(ServerWorld w,Enterprise e){
        return currentPlan(EmeraldEnterpriseBrainState.get(w).plan(e.id()),e,w.getTime());
    }
    private static void installPlan(ServerWorld w,Enterprise e,UUID actor,String goal,String provider){
        authorize(w,e,actor);
        if(!actor.equals(e.operatorId()))throw new IllegalArgumentException("enterprise-plan-operator-required");
        EmeraldEnterpriseBrainState.get(w).plan(e.id(),new EmeraldEnterpriseBrainState.Plan(actor,e.version(),EmeraldEnterpriseGoal.valueOf(goal),w.getTime(),provider));
    }
    public static Map<String,Object> goalPreview(ServerWorld w,UUID enterprise){
        thread(w);var state=EmeraldEnterpriseState.lookup(w);var e=state==null?null:state.get(enterprise);
        if(e==null)throw new IllegalArgumentException("enterprise-not-found");authorize(w,e,e.operatorId());
        var s=get(w.getServer());return Map.of("readOnly",true,"economicReceipt",false,"state",s.observation(w,e,e.operatorId()),"choices",GOALS,"instructions",GOAL_INSTRUCTIONS);
    }
    public static Map<String,Object> goalProbe(ServerWorld w,UUID enterprise,UUID actor,String goal){
        thread(w);var state=EmeraldEnterpriseState.lookup(w);var e=state==null?null:state.get(enterprise);
        if(e==null)throw new IllegalArgumentException("enterprise-not-found");
        installPlan(w,e,actor,goal,"admin-test");
        EmeraldEnterpriseBrainState.get(w).event(w.getTime(),enterprise,actor,goal,"goal-installed","admin-test");
        return Map.of("plan",currentPlan(w,e),"economicAcceptance",false,"decisionProvider","admin-test");
    }
    public static Map<String,Object> replanProbe(ServerWorld w,UUID enterprise,UUID actor){
        thread(w);var state=EmeraldEnterpriseState.lookup(w);var e=state==null?null:state.get(enterprise);
        if(e==null)throw new IllegalArgumentException("enterprise-not-found");authorize(w,e,actor);
        if(!actor.equals(e.operatorId()))throw new IllegalArgumentException("enterprise-plan-operator-required");
        EmeraldEnterpriseBrainState.get(w).clearPlan(enterprise);
        return Map.of("cleared",true,"economicAcceptance",false,"decisionProvider","admin-test");
    }
    static Map<String,String> amountChoices(String operation,int maximum) {
        if(!Set.of("INVEST","SEED","TAKE_FOOD","RETURN","DISTRIBUTE").contains(operation)||maximum<0)throw new IllegalArgumentException("enterprise-invalid-amount-preview");
        var choices=new LinkedHashMap<String,String>();
        for(int a=1;a<=Math.min(64,maximum);a++)choices.put(operation+"_"+a,"Transfer "+a+(operation.equals("SEED")||operation.equals("TAKE_FOOD")?" carrots.":" Emeralds."));
        return Collections.unmodifiableMap(choices);
    }
    private static int amountLimit(ServerWorld w,Enterprise e,String operation) {
        var reg=EmeraldAccountRegistryState.lookup(w);var inv=EmeraldAccountService.paymentInventory(w,reg.enterprise(e.id()));var wallet=EmeraldAccountService.paymentInventory(w,reg.personal(e.ownerId()));
        var stats=EmeraldEnterpriseState.lookup(w).stats(e.id());
        long max=switch(operation){
            case "INVEST" -> maximum(wallet,inv,false);
            case "SEED" -> Math.min(maximum(wallet,inv,true),Math.max(0,EmeraldLaborCargo.defaultCarrots(wallet)-EmeraldLaborState.publicCargo(w,e.cityId(),e.ownerId())));
            case "TAKE_FOOD" -> Math.min(maximum(inv,wallet,true),availableFood(w,e.id(),inv));
            case "RETURN" -> Math.min(maximum(inv,wallet,false),Math.min(cash(inv)-reserved(w,e.id()),stats.capitalIn()-stats.capitalReturned()));
            case "DISTRIBUTE" -> Math.min(maximum(inv,wallet,false),Math.min(cash(inv)-reserved(w,e.id()),stats.sales()-stats.wages()-stats.purchases()-stats.distributions()));
            default -> throw new IllegalArgumentException("enterprise-invalid-amount-preview");
        };
        return (int)Math.min(64,Math.max(0,max));
    }
    static Map<String,Object> amountTransfer(String operation,int maximum) {
        amountChoices(operation,maximum);
        boolean incoming=operation.equals("INVEST")||operation.equals("SEED");
        boolean food=operation.equals("SEED")||operation.equals("TAKE_FOOD");
        return Map.of("operation",operation,"from",incoming?"your-personal-inventory":"your-enterprise-barrel",
                "to",incoming?"your-enterprise-barrel":"your-personal-inventory","item",food?"minecraft:carrot":"minecraft:emerald",
                "maximum",Math.min(64,maximum),"intentionAlreadyMoved",0,"sale",false,"waitResult","cancel-this-transfer");
    }
    private static List<WorkerCandidate> workerCandidates(ServerWorld w,Enterprise e) {return workerCandidates(w,e,SeedSource.COMPANY_STOCK);}
    private static List<WorkerCandidate> workerCandidates(ServerWorld w,Enterprise e,SeedSource mode) {
        var reg=EmeraldAccountRegistryState.lookup(w);var out=new ArrayList<WorkerCandidate>();
        if(reg==null||!(w.getEntity(e.operatorId()) instanceof VillagerEntity op))return List.of();
        for(var a:reg.forCity(e.cityId()))if(a.kind()==EmeraldAccountRegistryState.Kind.PERSONAL&&!a.ownerId().equals(e.operatorId())&&!a.ownerId().equals(e.ownerId())
                &&w.getEntity(a.ownerId()) instanceof VillagerEntity v&&v.isAlive()&&!v.isBaby()&&!v.isAiDisabled()&&!EmeraldLaborService.actorUnavailableForPrivateConversation(w,a.ownerId())
                &&op.squaredDistanceTo(v)<=24*24&&op.canSee(v)&&v.canSee(op)) {
            out.add(new WorkerCandidate(a.ownerId(),v.getVillagerData().getProfession().toString(),
                    mode==SeedSource.HIRED_HARVEST_YIELD?EmeraldEnterpriseProduction.previewHiredYieldSeed(w,e.id(),e.operatorId(),a.ownerId())
                    :EmeraldEnterpriseProduction.preview(w,e.id(),e.operatorId(),a.ownerId())));
            if(out.size()==2)break;
        }
        return List.copyOf(out);
    }
    private static List<Map<String,Object>> workerFacts(List<WorkerCandidate> candidates){
        var out=new ArrayList<Map<String,Object>>();for(var c:candidates)out.add(Map.of("label","worker_"+(out.size()+1),
                "profession",c.profession(),"availability",c.availability(),"privateResources","unknown"));return List.copyOf(out);
    }
    static List<Map<String,Object>> workerOfferFacts(List<WorkerCandidate> candidates){
        var out=new ArrayList<Map<String,Object>>();var facts=workerFacts(candidates);
        for(int i=0;i<facts.size();i++){var row=new LinkedHashMap<String,Object>(facts.get(i));row.put("residentId",candidates.get(i).resident().toString());out.add(Collections.unmodifiableMap(row));}
        return List.copyOf(out);
    }
    private static List<Map<String,Object>> visibleWorkers(ServerWorld w,Enterprise e){
        var candidates=workerCandidates(w,e);var rows=workerFacts(candidates);var out=new ArrayList<Map<String,Object>>();
        for(int i=0;i<candidates.size();i++){var row=new LinkedHashMap<String,Object>(rows.get(i));row.put("yieldSeedAvailability",EmeraldEnterpriseProduction.previewHiredYieldSeed(w,e.id(),e.operatorId(),candidates.get(i).resident()));out.add(Collections.unmodifiableMap(row));}
        return List.copyOf(out);
    }
    public static Map<String,Object> wagePreview(ServerWorld w,UUID enterprise){return wagePreview(w,enterprise,SeedSource.COMPANY_STOCK);}
    public static Map<String,Object> yieldWagePreview(ServerWorld w,UUID enterprise){return wagePreview(w,enterprise,SeedSource.HIRED_HARVEST_YIELD);}
    private static Map<String,Object> wagePreview(ServerWorld w,UUID enterprise,SeedSource mode){
        thread(w);var state=EmeraldEnterpriseState.lookup(w);var e=state==null?null:state.get(enterprise);
        if(e==null)throw new IllegalArgumentException("enterprise-not-found");authorize(w,e,e.operatorId());
        var candidates=workerCandidates(w,e,mode);var obs=get(w.getServer()).observation(w,e,e.operatorId());
        obs.put("stage","WAGE");obs.put("selectedOperation",mode==SeedSource.HIRED_HARVEST_YIELD?"HIRE_YIELD":"HIRE");publicWorkTask(obs,mode);obs.put("visibleWorkers",workerOfferFacts(candidates));
        var choices=new LinkedHashMap<String,String>();choices.put("WAIT","Wait without moving items or approving work.");
        if(EmeraldEnterpriseBrainState.get(w).employment(e.id()))choices.putAll(wageOfferChoices(candidates,Math.max(0,enterpriseCash(w,e)-reserved(w,e.id()))));
        return Map.of("state",stageObservation(obs),"choices",Collections.unmodifiableMap(choices),"readOnly",true,"economicReceipt",false);
    }
    public static Map<String,Object> amountPreview(ServerWorld w,UUID enterprise,String operation) {
        thread(w);var state=EmeraldEnterpriseState.lookup(w);var e=state==null?null:state.get(enterprise);
        if(e==null)throw new IllegalArgumentException("enterprise-not-found");authorize(w,e,e.operatorId());
        var obs=get(w.getServer()).observation(w,e,e.operatorId());obs.put("stage","AMOUNT");obs.put("selectedOperation",operation);
        int limit=amountLimit(w,e,operation);obs.put("amountTransfer",amountTransfer(operation,limit));
        return Map.of("observation",Collections.unmodifiableMap(obs),"choices",amountChoices(operation,limit),
                "approvalChoices",List.of("PROCEED","WAIT"),"dispatchable",limit>0,"economicReceipt",false,"readOnly",true);
    }
    public static Map<String,Object> businessPreview(ServerWorld w,UUID enterprise){
        thread(w);var state=EmeraldEnterpriseState.lookup(w);var e=state==null?null:state.get(enterprise);
        if(e==null)throw new IllegalArgumentException("enterprise-not-found");authorize(w,e,e.operatorId());
        var s=get(w.getServer());var actions=s.manageChoices(w,e,true);var quantities=businessQuantities(w,e,actions);
        return Map.of("observation",businessObservation(s.observation(w,e,e.operatorId()),quantities),
                "actions",actions,"quantities",quantities,"readOnly",true,"economicReceipt",false);
    }
    public static Map<String,Object> observe(ServerWorld w,UUID enterprise,UUID actor) {
        thread(w);var state=EmeraldEnterpriseState.lookup(w);var e=state==null?null:state.get(enterprise);
        var registry=EmeraldAccountRegistryState.lookup(w);var wallet=registry==null?null:registry.personal(actor);
        if(e==null||wallet==null||!wallet.cityId().equals(e.cityId())||!(w.getEntity(actor) instanceof VillagerEntity))throw new IllegalArgumentException("enterprise-observer-unavailable");
        authorize(w,e,e.operatorId());
        return Collections.unmodifiableMap(get(w.getServer()).observation(w,e,actor));
    }
    public static Map<String,Object> flow(ServerWorld w,Enterprise e,UUID actor,String operation,int amount,UUID request,long tick){
        thread(w);
        if(operation.equals("RETURN")){
            var current=EmeraldEnterpriseState.lookup(w);if(current==null||!e.equals(current.get(e.id()))||ownershipProblem(w,e)!=null)throw new IllegalStateException("enterprise-stale-authority");
        }else authorize(w,e,actor);
        if(!actor.equals(e.ownerId()))throw new IllegalArgumentException("enterprise-owner-flow-required");
        if(amount<1||amount>64||!Set.of("INVEST","SEED","TAKE_FOOD","RETURN","DISTRIBUTE").contains(operation))throw new IllegalArgumentException("enterprise-invalid-flow");
        if(!near(w,actor,e))throw new IllegalStateException("economy-endpoints-too-far");
        var registry=EmeraldAccountRegistryState.lookup(w);var wallet=registry.personal(actor);var company=registry.enterprise(e.id());if(wallet==null||company==null)throw new IllegalStateException("enterprise-accounts-required");
        boolean incoming=operation.equals("INVEST")||operation.equals("SEED");var from=incoming?wallet:company;var to=incoming?company:wallet;
        boolean food=operation.equals("SEED")||operation.equals("TAKE_FOOD");
        var history=EmeraldPaymentState.get(w);var payment=new EmeraldPaymentState.Payment(request,from.accountId(),to.accountId(),amount,tick,food,0);
        if(history.check(payment,w.getTime()))return Map.of("status","duplicate","moved",0);
        var state=EmeraldEnterpriseState.lookup(w);var stats=state.stats(e.id());
        Flow flow=operation.equals("INVEST")?Flow.CAPITAL_IN:operation.equals("RETURN")?Flow.CAPITAL_RETURN:operation.equals("TAKE_FOOD")?Flow.STOCK_WITHDRAWAL:operation.equals("SEED")?Flow.SEED_CONTRIBUTION:Flow.DISTRIBUTION;
        if(!state.checkBusiness(e.id(),request,flow,amount))return Map.of("status","duplicate","moved",0);
        if(!food&&!incoming&&amount>enterpriseCash(w,e)-reserved(w,e.id()))throw new IllegalStateException("enterprise-insufficient-unreserved-cash");
        if(operation.equals("RETURN")&&amount>stats.capitalIn()-stats.capitalReturned())throw new IllegalArgumentException("enterprise-capital-return-exceeds-contribution");
        if(operation.equals("DISTRIBUTE")&&amount>stats.sales()-stats.wages()-stats.purchases()-stats.distributions())throw new IllegalArgumentException("enterprise-distribution-exceeds-operating-result");
        var source=EmeraldAccountService.paymentInventory(w,from);var target=EmeraldAccountService.paymentInventory(w,to);
        if(operation.equals("SEED")&&amount>EmeraldLaborCargo.defaultCarrots(source)-EmeraldLaborState.publicCargo(w,e.cityId(),actor))throw new IllegalStateException("enterprise-protected-cargo");
        if(operation.equals("TAKE_FOOD")&&amount>availableFood(w,e.id(),source))throw new IllegalStateException("enterprise-insufficient-unreserved-food");
        var result=food?EmeraldInventoryTransfer.transferCarrots(source,target,amount):EmeraldInventoryTransfer.transfer(source,target,amount);
        if(!result.transferred())throw new IllegalStateException("economy-"+result.reason());
        // Physical seed input and owner food withdrawal never become Emerald cash flows.
        if(!operation.equals("SEED"))history.record(payment);
        else {history.record(new EmeraldPaymentState.Payment(request,from.accountId(),to.accountId(),amount,tick,true));}
        state.recordBusiness(e.id(),request,flow,amount);
        return Map.of("status","transferred","operation",operation,"moved",amount,"persistence","normal-game-save");
    }
    private void payCompleted(ServerWorld w){
        // Production retains the physical completion receipt; normal reload never harvests again to pay a debt.
        for(var job:EmeraldEnterpriseProduction.jobs(w))if(job.stage().name().equals("COMPLETE")&&job.wage()>0&&!EmeraldEnterpriseBrainState.get(w).paid(job.id())){
            try{pay(w,job.id());}catch(RuntimeException unpaid){error=reason(unpaid);}
        }
    }
    public static boolean paid(ServerWorld w,UUID job){var s=EmeraldEnterpriseBrainState.lookup(w);return s!=null&&s.paid(job);}
    public static int reserved(ServerWorld w,UUID enterprise){
        int total=0;for(var j:EmeraldEnterpriseProduction.jobs(w))if(j.enterprise().equals(enterprise)&&j.wage()>0&&!paid(w,j.id())&&!j.stage().name().equals("INTERRUPTED"))total=Math.addExact(total,j.wage());return total;
    }
    static int availableFood(ServerWorld w,UUID enterprise,Inventory stock){
        long seeds=EmeraldEnterpriseProduction.jobs(w).stream().filter(j->j.enterprise().equals(enterprise)
                &&j.stage()==EmeraldEnterpriseProductionState.Stage.FETCH_SEED).count();
        return Math.max(0,EmeraldLaborCargo.defaultCarrots(stock)-Math.toIntExact(seeds));
    }
    static boolean wageEarned(EmeraldEnterpriseProductionState.Job j) {
        if(j==null||j.stage()!=EmeraldEnterpriseProductionState.Stage.COMPLETE||j.wage()<1)return false;
        return switch(j.seedSource()) {
            case COMPANY_STOCK->j.gross()==j.delivered();
            case HARVEST_YIELD->false;
            case HIRED_HARVEST_YIELD->!j.worker().equals(j.operator())&&j.seedWithdrawn()==0&&j.seedConsumed()==1
                    &&j.gross()>=1&&j.netOutput()==j.gross()-1&&j.delivered()==j.netOutput()&&j.returned()==0&&j.cargo()==0;
        };
    }
    static int availableWages(ServerWorld w,Enterprise e){return Math.max(0,enterpriseCash(w,e)-reserved(w,e.id()));}
    public static Map<String,Object> pay(ServerWorld w,UUID jobId){
        thread(w);var j=EmeraldEnterpriseProduction.job(w,jobId);if(!wageEarned(j))throw new IllegalArgumentException("enterprise-wage-unearned");
        var brain=EmeraldEnterpriseBrainState.get(w);if(brain.paid(jobId))return Map.of("status","duplicate","moved",0);
        var state=EmeraldEnterpriseState.lookup(w);var e=state.get(j.enterprise());if(e==null)throw new IllegalStateException("enterprise-not-found");
        var reg=EmeraldAccountRegistryState.lookup(w);var from=reg.enterprise(e.id());var to=reg.personal(j.worker());if(from==null||to==null)throw new IllegalStateException("enterprise-wage-accounts");
        var p=new EmeraldPaymentState.Payment(jobId,from.accountId(),to.accountId(),j.wage(),w.getTime(),false);var history=EmeraldPaymentState.get(w);
        if(history.check(p,w.getTime())){brain.paidJob(jobId);return Map.of("status","duplicate","moved",0);}
        if(!near(w,j.worker(),e))throw new IllegalStateException("enterprise-wage-recipient-too-far");
        if(!state.checkBusiness(e.id(),jobId,Flow.WAGE,j.wage())){brain.paidJob(jobId);return Map.of("status","duplicate","moved",0);}
        var result=EmeraldInventoryTransfer.transfer(EmeraldAccountService.paymentInventory(w,from),EmeraldAccountService.paymentInventory(w,to),j.wage());
        if(!result.transferred())throw new IllegalStateException("enterprise-wage-"+result.reason());history.record(p);state.recordBusiness(e.id(),jobId,Flow.WAGE,j.wage());brain.paidJob(jobId);
        brain.event(w.getTime(),e.id(),j.worker(),"WAGE_"+j.wage(),"paid","approved-contract-execution");return Map.of("status","paid","moved",j.wage());
    }
    private static int enterpriseCash(ServerWorld w,Enterprise e){var reg=EmeraldAccountRegistryState.lookup(w);return cash(EmeraldAccountService.paymentInventory(w,reg.enterprise(e.id())));}
    private static int cash(Inventory inv){return Math.toIntExact(EmeraldAccountService.countEmeralds(inv).emeraldCount());}
    private static boolean near(ServerWorld w,UUID resident,Enterprise e){return w.getEntity(resident) instanceof VillagerEntity v&&v.isAlive()&&v.getPos().squaredDistanceTo(Vec3d.ofCenter(e.barrel()))<=16;}
    private static int maximum(Inventory from,Inventory to,boolean seed){var a=copy(from);var b=copy(to);int count=0;while(count<64&&(seed?EmeraldInventoryTransfer.transferCarrots(a,b,1):EmeraldInventoryTransfer.transfer(a,b,1)).transferred())count++;return count;}
    private static SimpleInventory copy(Inventory inv){var result=new SimpleInventory(inv.size());for(int i=0;i<inv.size();i++)result.setStack(i,inv.getStack(i).copy());return result;}
    private static String reason(Throwable failure){while(failure.getCause()!=null)failure=failure.getCause();return failure.getMessage()==null?"enterprise-unavailable":failure.getMessage();}
    private Map<String,Object> status(ServerWorld w){var out=new LinkedHashMap<String,Object>();out.put("provider",EmeraldDecisionService.inspect(w));out.put("pending",pending!=null);out.put("error",error);out.put("appliedThisBoot",accepted);out.put("rejectedThisBoot",rejected);out.put("unchangedReviewsSkippedThisBoot",unchangedReviewsSkipped);var state=EmeraldEnterpriseState.lookup(w);var brain=EmeraldEnterpriseBrainState.lookup(w);out.put("enterprises",state==null?List.of():state.all().stream().map(e->Map.of("enterprise",e,"stats",state.stats(e.id()),"reservedWages",reserved(w,e.id()),"nextDecisionTick",brain==null?0:brain.next(e.id()),"employmentEnabled",brain!=null&&brain.employment(e.id()),"quoteRequestsEnabled",brain!=null&&brain.inquiries(e.id()))).toList());out.put("foundingAuthorizations",state==null?List.of():state.foundingAuthorizations());out.put("events",brain==null?List.of():brain.events());out.put("plans",brain==null?Map.of():brain.plans());out.put("amountDecisionsThisBoot",List.copyOf(amountDecisions));out.put("production",EmeraldEnterpriseProduction.jobs(w));out.put("market",EmeraldEnterpriseMarket.inspect(w));out.put("inquiries",EmeraldEnterpriseInquiry.inspect(w));return out;}
    public static void stopping(MinecraftServer server){var s=SERVICES.remove(server);if(s!=null)s.pending=null;}
}
