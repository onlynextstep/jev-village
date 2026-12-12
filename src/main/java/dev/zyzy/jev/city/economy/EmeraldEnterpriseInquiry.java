package dev.zyzy.jev.city.economy;

import dev.zyzy.jev.city.ResidentFoodAccess;
import dev.zyzy.jev.city.ResidentFoodObservation;
import dev.zyzy.jev.city.ResidentFoodState;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.TimeUnit;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;
import static dev.zyzy.jev.city.economy.EmeraldAccountRegistryState.*;

/** A resident may ask for a quote; the farm and buyer still separately approve a real sale. */
public final class EmeraldEnterpriseInquiry {
    private static final Map<MinecraftServer,EmeraldEnterpriseInquiry> SERVICES=new IdentityHashMap<>();
    static final String INSTRUCTIONS="You are a private resident deciding whether to seek food for your own needs. "
            +"You may ASK a visible private farm for a carrot quote or WAIT. Asking publicly expresses interest only: no price, quantity, purchase or money transfer is approved. "
            +"The farm may have no currently available stock, refuse or independently quote a batch and price; you then separately decide BUY, COUNTER, DECLINE or WAIT using your own wallet. "
            +"A request reserves no goods and promises no future supply. "
            +"Use actual private consumable food, pending meal and Emeralds. Preserve other people's property and your actual planting reserve. "
            +"Future prices and other residents' private resources are unknown. Neither requesting nor buying is mandatory; no resources are created. "+EmeraldEnterpriseService.HISTORY_INSTRUCTIONS;
    private record Pending(UUID actor,UUID pair,long tick,Map<String,Object> facts,Map<String,String> choices,
                           List<EmeraldEnterpriseState.Enterprise> farms,EmeraldDecisionService.Request request) {}
    private Pending pending;
    private record NavigationProbe(UUID actor,long tick,long nanos) {}
    private NavigationProbe navigationProbe;
    private long navigationPauses;
    private final EmeraldEnterpriseReview review=new EmeraldEnterpriseReview();
    private final ArrayDeque<Map<String,Object>> events=new ArrayDeque<>();
    private long sequence,skipped,rejected;
    private String error="none";
    private static EmeraldEnterpriseInquiry get(MinecraftServer s){return SERVICES.computeIfAbsent(s,x->new EmeraldEnterpriseInquiry());}
    public static boolean busy(ServerWorld w){var s=SERVICES.get(w.getServer());return s!=null&&s.pending!=null;}
    public static boolean actorConversationBusy(ServerWorld w,UUID actor){
        var s=SERVICES.get(w.getServer());var p=s==null?null:s.pending;
        return p!=null&&p.actor().equals(actor);
    }
    /** Called after vanilla Brain/controller updates, before native MoveControl; never chooses ASK. */
    public static void coordinateNavigation(VillagerEntity resident){
        if(!(resident.getWorld() instanceof ServerWorld w)||!w.getServer().isOnThread()||w!=w.getServer().getOverworld())return;
        var s=SERVICES.get(w.getServer());if(s==null||!s.navigationWaitFresh(w,resident.getUuid()))return;
        dev.zyzy.jev.brain.ChildChoiceNavigation.pause(resident);s.navigationPauses++;
    }
    private boolean navigationWaitFresh(ServerWorld w,UUID actor){
        if(pending!=null&&pending.actor().equals(actor)&&!pending.request().answer().isCancelled()&&!pending.request().answer().isCompletedExceptionally())
            return EmeraldEnterpriseMarket.answerCurrent(pending.tick(),w.getTime(),pending.request().started(),System.nanoTime());
        return navigationProbe!=null&&navigationProbe.actor().equals(actor)
                &&EmeraldEnterpriseMarket.answerCurrent(navigationProbe.tick(),w.getTime(),navigationProbe.nanos(),System.nanoTime());
    }
    public static Map<String,Object> navigationProbe(ServerWorld w,UUID actor,boolean start){
        thread(w);var s=get(w.getServer());
        if(start){
            if(EmeraldDecisionService.available(w))throw new IllegalStateException("enterprise-inquiry-wait-test-requires-unavailable-remote");
            if(s.pending!=null||s.navigationProbe!=null&&s.navigationWaitFresh(w,s.navigationProbe.actor()))throw new IllegalStateException("enterprise-inquiry-wait-busy");
            if(farms(w,actor,0).isEmpty())throw new IllegalStateException("enterprise-inquiry-no-available-farm");
            s.navigationProbe=new NavigationProbe(actor,w.getTime(),System.nanoTime());
        }else if(s.navigationProbe!=null&&s.navigationProbe.actor().equals(actor))s.navigationProbe=null;
        var out=new LinkedHashMap<>(navigation(w,actor));out.put("decisionProvider","admin-test");out.put("economicAcceptance",false);return Collections.unmodifiableMap(out);
    }
    private static void thread(ServerWorld w){if(!w.getServer().isOnThread()||w!=w.getServer().getOverworld())throw new IllegalStateException("economy-overworld-server-thread-required");}
    public static void tick(MinecraftServer server){
        if(!server.getTickManager().shouldTick())return;
        var w=server.getOverworld();var state=EmeraldEnterpriseState.lookup(w);if(state==null)return;
        var s=get(server);
        try {
            if(s.pending!=null){s.pump(w);return;}
            if(server.getTickManager().isSprinting()||EmeraldEnterpriseService.busy(w)||EmeraldEnterpriseMarket.busy(w)||!EmeraldDecisionService.available(w))return;
            var registry=EmeraldAccountRegistryState.lookup(w);if(registry==null||!registry.writable())return;
            var brain=EmeraldEnterpriseBrainState.get(w);
            for(var a:registry.all()) {
                if(a.kind()!=Kind.PERSONAL)continue;
                var farms=farms(w,a.ownerId(),0);if(farms.isEmpty())continue;
                UUID pair=pair(a.accountId());if(w.getTime()<brain.next(pair))continue;
                var facts=observation(w,a.ownerId(),farms);var choices=choices(w,a.ownerId(),farms);
                if(!s.review.due(pair,version(farms),w.getTime(),facts,choices)){
                    s.skipped++;brain.defer(pair,w.getTime()+1200);continue;
                }
                var request=EmeraldDecisionService.request(w,EmeraldEnterpriseService.stageObservation(facts),choices,INSTRUCTIONS);
                if(request!=null){s.pending=new Pending(a.ownerId(),pair,w.getTime(),facts,choices,farms,request);brain.defer(pair,w.getTime()+1200);}
                return;
            }
        }catch(RuntimeException failure){s.reject(w,failure);}
    }
    private void pump(ServerWorld w){
        var n=pending;if(!n.request().answer().isDone())return;
        if(w.getTime()<n.tick()||w.getTime()-n.tick()>40||System.nanoTime()-n.request().started()>TimeUnit.SECONDS.toNanos(2))throw new IllegalStateException("enterprise-inquiry-answer-expired");
        var answer=n.request().answer().join();if(!n.choices().containsKey(answer.choice()))throw new IllegalArgumentException("enterprise-unoffered-inquiry");
        UUID farm=answer.choice().equals("WAIT")?null:n.farms().get(Integer.parseInt(answer.choice().substring(4))-1).id();
        try {
        var current=farms(w,n.actor(),1);
        if(!current.equals(n.farms()))throw new IllegalStateException("enterprise-inquiry-opportunities-changed:"+opportunityChange(w,n));
        // Money, meal history and eligibility require a fresh choice; elapsed clock progress alone does not.
        if(!sameFacts(n.facts(),observation(w,n.actor(),current)))throw new IllegalStateException("enterprise-inquiry-facts-changed");
        event(w,Map.of("actor",n.actor().toString(),"choice",answer.choice(),"model",answer.model(),"economicReceipt",false));
        if(!answer.choice().equals("WAIT")){
            int index=Integer.parseInt(answer.choice().substring(4))-1;
            EmeraldEnterpriseMarket.requestQuote(w,n.farms().get(index).id(),n.actor());
        }else EmeraldEnterpriseBuyerMemory.inquiry(EmeraldEnterpriseBrainState.get(w),w.getTime(),n.actor(),n.pair(),null,"WAIT","wait");
        var baseline=EmeraldEnterpriseBuyerMemory.observation(n.facts(),EmeraldEnterpriseBrainState.get(w).events(),n.actor());
        review.pause(n.pair(),version(n.farms()),n.tick(),baseline,n.choices());pending=null;error="none";
        }catch(RuntimeException failure){
            EmeraldEnterpriseBuyerMemory.inquiry(EmeraldEnterpriseBrainState.get(w),w.getTime(),n.actor(),n.pair(),farm,
                    farm==null?"WAIT":"ASK_QUOTE","rejected:"+reason(failure));throw failure;
        }
    }
    static boolean sameFacts(Map<String,Object> sent,Map<String,Object> current){
        return EmeraldEnterpriseReview.foodClockBaseline(sent).equals(EmeraldEnterpriseReview.foodClockBaseline(current));
    }
    private static UUID pair(UUID account){return UUID.nameUUIDFromBytes(("enterprise-inquiry:"+account).getBytes(StandardCharsets.UTF_8));}
    private static long version(List<EmeraldEnterpriseState.Enterprise> farms){long version=1;for(var e:farms)version=31*version+e.version();return version;}
    private static VillagerEntity resident(ServerWorld w,UUID actor){
        if(!(w.getEntity(actor) instanceof VillagerEntity v)||!v.isAlive()||v.isBaby()||v.isAiDisabled()||v.isSleeping()||v.hasCustomer()
                ||EmeraldLaborService.actorUnavailableForPrivateConversation(w,actor)||!v.getNavigation().isIdle()||EmeraldEnterpriseProduction.busy(w,actor))return null;
        return v;
    }
    private static List<EmeraldEnterpriseState.Enterprise> farms(ServerWorld w,UUID actor,int usedRequest){
        var v=resident(w,actor);var registry=EmeraldAccountRegistryState.lookup(w);var wallet=registry==null?null:registry.personal(actor);
        var state=EmeraldEnterpriseState.lookup(w);var brain=EmeraldEnterpriseBrainState.lookup(w);
        if(v==null||wallet==null||state==null||brain==null)return List.of();
        try{if(EmeraldAccountService.countEmeralds(EmeraldAccountService.paymentInventory(w,wallet)).emeraldCount()<1)return List.of();}catch(RuntimeException invalid){return List.of();}
        var result=new ArrayList<EmeraldEnterpriseState.Enterprise>();
        for(var e:state.all())if(e.enabled()&&brain.inquiries(e.id())&&wallet.cityId().equals(e.cityId())&&!actor.equals(e.ownerId())&&!actor.equals(e.operatorId())
                &&w.getEntity(e.operatorId()) instanceof VillagerEntity op&&op.isAlive()&&!op.isBaby()&&!op.isAiDisabled()&&!op.isSleeping()&&!op.hasCustomer()
                &&!EmeraldLaborService.actorUnavailableForPrivateConversation(w,op.getUuid())&&op.squaredDistanceTo(v)<=24*24&&op.canSee(v)&&v.canSee(op)) {
            try {
                EmeraldEnterpriseState.authorize(w,e,e.operatorId());
                var account=registry.enterprise(e.id());
                if(account==null)continue;
                int available=EmeraldEnterpriseService.availableFood(w,e.id(),EmeraldAccountService.paymentInventory(w,account));
                if(!canAsk(available,near(w,v,e),EmeraldDecisionService.remaining(w),usedRequest))continue;
                result.add(e);if(result.size()==2)break;
            }catch(RuntimeException unavailable){/* An unavailable farm is not a public offer. */}
        }
        return List.copyOf(result);
    }
    private static boolean near(ServerWorld w,VillagerEntity v,EmeraldEnterpriseState.Enterprise e){return v.getPos().squaredDistanceTo(Vec3d.ofCenter(e.barrel()))<=16;}
    /** An empty farm needs only ASK; currently stocked farms retain the original complete-quote budget. */
    static boolean canAsk(int available,boolean nearby,int remaining,int usedRequest){
        if(available<0||remaining<0||usedRequest<0||usedRequest>1)return false;
        int needed=available==0?1:nearby?4:5;
        return (long)remaining+usedRequest>=needed;
    }
    private static String opportunityChange(ServerWorld w,Pending n) {
        if(!(w.getEntity(n.actor()) instanceof VillagerEntity v)||!v.isAlive()||v.isBaby())return "buyer-unavailable";
        if(v.isAiDisabled()||v.isSleeping()||v.hasCustomer())return "buyer-not-idle";
        if(!v.getNavigation().isIdle())return "buyer-walking";
        if(EmeraldEnterpriseProduction.busy(w,n.actor()))return "buyer-working";
        var reg=EmeraldAccountRegistryState.lookup(w);var wallet=reg==null?null:reg.personal(n.actor());
        if(wallet==null)return "buyer-account-unavailable";
        try{if(EmeraldAccountService.countEmeralds(EmeraldAccountService.paymentInventory(w,wallet)).emeraldCount()<1)return "buyer-no-cash";}
        catch(RuntimeException unavailable){return "buyer-custody-unavailable";}
        var state=EmeraldEnterpriseState.lookup(w);var brain=EmeraldEnterpriseBrainState.lookup(w);
        for(var e:n.farms()) {
            if(state==null||!e.equals(state.get(e.id())))return "farm-authority-changed";
            if(brain==null||!brain.inquiries(e.id()))return "inquiry-disabled";
            if(!(w.getEntity(e.operatorId()) instanceof VillagerEntity op)||!op.isAlive()||op.isBaby()||op.isAiDisabled()||op.isSleeping()||op.hasCustomer())return "operator-unavailable";
            if(op.squaredDistanceTo(v)>24*24||!op.canSee(v)||!v.canSee(op))return "farm-not-visible";
            try {
                EmeraldEnterpriseState.authorize(w,e,e.operatorId());var account=reg.enterprise(e.id());
                if(account==null)return "farm-account-unavailable";
                int available=EmeraldEnterpriseService.availableFood(w,e.id(),EmeraldAccountService.paymentInventory(w,account));
                if(!canAsk(available,near(w,v,e),EmeraldDecisionService.remaining(w),1))return "remaining-budget-or-distance-changed";
            }catch(RuntimeException unavailable){return "farm-custody-or-authority-unavailable";}
        }
        return "other-farm-options-changed";
    }
    private static Map<String,String> choices(ServerWorld w,UUID actor,List<EmeraldEnterpriseState.Enterprise> farms){
        var choices=new LinkedHashMap<String,String>();choices.put("WAIT","Do not request a quote or spend money.");
        for(int i=0;i<farms.size();i++)choices.put("ASK_"+(i+1),"Ask visible farm_"+(i+1)+" for a carrot quote; no purchase or payment yet.");
        return Collections.unmodifiableMap(choices);
    }
    private static Map<String,Object> observation(ServerWorld w,UUID actor,List<EmeraldEnterpriseState.Enterprise> farms){
        var registry=EmeraldAccountRegistryState.lookup(w);var a=registry.personal(actor);var v=resident(w,actor);
        if(a==null||v==null)throw new IllegalArgumentException("enterprise-inquiry-resident-unavailable");
        var wallet=EmeraldAccountService.paymentInventory(w,a);var food=((ResidentFoodAccess)v).jev$foodState();
        int carrots=Math.max(0,ResidentFoodState.carrots(wallet)-EmeraldLaborState.publicCargo(w,a.cityId(),actor));
        int seed=v.getVillagerData().getProfession()==net.minecraft.village.VillagerProfession.FARMER?1:0;
        var facts=new LinkedHashMap<String,Object>();facts.put("schema","private-enterprise-inquiry-v1");facts.put("role","prospective-buyer");
        facts.put("ownEmeralds",EmeraldAccountService.countEmeralds(wallet).emeraldCount());facts.put("privateCarrots",carrots);facts.put("plantingReserve",seed);
        facts.put("consumableCarrots",Math.max(0,carrots-seed));facts.put("mealPending",food.pending());facts.put("price","unknown-until-farm-quotes");
        facts.put("buyerFood",EmeraldEnterpriseMarket.buyerFood(actor,ResidentFoodObservation.facts(w,a.cityId(),v)));
        facts.put("ownCashFlow",EmeraldPersonalCashFlow.observe(w,a,actor));
        var visible=new ArrayList<Map<String,Object>>();for(int i=0;i<farms.size();i++)visible.add(Map.of("label","farm_"+(i+1),"farmId",farms.get(i).id().toString(),"product","carrot","nearMarket",near(w,v,farms.get(i)),"privateResources","unknown"));
        facts.put("visibleFarms",List.copyOf(visible));
        var market=EmeraldEconomyState.lookup(w);facts.put("publicResponses",market==null?List.of():market.marketFeedback(a.cityId()));
        var brain=EmeraldEnterpriseBrainState.lookup(w);
        return EmeraldEnterpriseBuyerMemory.observation(facts,brain==null?List.of():brain.events(),actor);
    }
    public static Map<String,Object> observe(ServerWorld w,UUID actor){thread(w);var farms=farms(w,actor,0);return Map.of("observation",observation(w,actor,farms),"choices",choices(w,actor,farms),"economicReceipt",false);}
    /** OP diagnostics only, including actors who became ineligible; never part of model state. */
    public static Map<String,Object> navigation(ServerWorld w,UUID actor){
        thread(w);if(!(w.getEntity(actor) instanceof VillagerEntity v))throw new IllegalArgumentException("enterprise-inquiry-resident-unavailable");
        var nav=v.getNavigation();var brain=v.getBrain();var walk=brain.getOptionalRegisteredMemory(net.minecraft.entity.ai.brain.MemoryModuleType.WALK_TARGET).orElse(null);
        var out=new LinkedHashMap<String,Object>();out.put("readOnly",true);out.put("economicReceipt",false);out.put("tick",w.getTime());out.put("resident",actor.toString());
        out.put("position",List.of(v.getX(),v.getY(),v.getZ()));out.put("velocity",List.of(v.getVelocity().x,v.getVelocity().y,v.getVelocity().z));
        out.put("alive",v.isAlive());out.put("noAI",v.isAiDisabled());out.put("sleeping",v.isSleeping());out.put("hasCustomer",v.hasCustomer());
        out.put("navigationIdle",nav.isIdle());out.put("inquiryResidentEligible",resident(w,actor)==v);
        var target=nav.getTargetPos();out.put("navigationTarget",target==null?null:List.of(target.getX(),target.getY(),target.getZ()));
        out.put("navigationPreviewState",((dev.zyzy.jev.debug.NavigationPreviewAccess)nav).jev$navigationPreviewSnapshot());
        var path=nav.getCurrentPath();var pathTarget=path==null?null:path.getTarget();
        out.put("navigationPathTarget",pathTarget==null?null:List.of(pathTarget.getX(),pathTarget.getY(),pathTarget.getZ()));
        out.put("navigationPathIndex",path==null?null:path.getCurrentNodeIndex());
        var walkPos=walk==null?null:walk.getLookTarget().getBlockPos();out.put("walkTarget",walkPos==null?null:List.of(walkPos.getX(),walkPos.getY(),walkPos.getZ()));
        out.put("activity",brain.getFirstPossibleNonCoreActivity().map(Object::toString).orElse("none"));
        out.put("runningTasks",brain.getRunningTasks().stream().limit(32).map(task->task.getClass().getName()).toList());
        var s=SERVICES.get(w.getServer());out.put("waitFresh",s!=null&&s.navigationWaitFresh(w,actor));out.put("navigationPausesThisBoot",s==null?0:s.navigationPauses);
        return Collections.unmodifiableMap(out);
    }
    public static Map<String,Object> inspect(ServerWorld w){thread(w);var s=get(w.getServer());return Map.of("pending",s.pending!=null,"error",s.error,"unchangedReviewsSkippedThisBoot",s.skipped,"rejectedThisBoot",s.rejected,"events",List.copyOf(s.events));}
    private void event(ServerWorld w,Map<String,Object> fields){var event=new LinkedHashMap<String,Object>(fields);event.put("seq",++sequence);event.put("tick",w.getTime());events.addLast(Collections.unmodifiableMap(event));while(events.size()>64)events.removeFirst();}
    private static String reason(RuntimeException failure){Throwable cause=failure;while(cause.getCause()!=null)cause=cause.getCause();return cause.getMessage()==null?"enterprise-inquiry-unavailable":cause.getMessage();}
    private void reject(ServerWorld w,RuntimeException failure){error=reason(failure);rejected++;var fields=new LinkedHashMap<String,Object>();fields.put("status","rejected");fields.put("reason",error);if(pending!=null)fields.put("actor",pending.actor().toString());event(w,fields);pending=null;}
    public static void stopping(MinecraftServer server){var s=SERVICES.remove(server);if(s!=null)s.pending=null;}
}
