package dev.zyzy.jev.city.economy;

import dev.zyzy.jev.city.*;
import dev.zyzy.jev.debug.VillagerDebugAccess;
import dev.zyzy.jev.network.*;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import static dev.zyzy.jev.city.economy.EmeraldAccountRegistryState.*;

/** One finite, local board quote. Publication is optional supply, never a price or purchase approval. */
public final class EmeraldWoodMarket {
    private static final Map<MinecraftServer,EmeraldWoodMarket> SERVICES=new IdentityHashMap<>();
    private static final long LIFETIME=300,NANOS=TimeUnit.SECONDS.toNanos(15);
    public record Offer(UUID id,UUID city,UUID seller,UUID account,long tick,long epoch,Integer hoeDamage){
        public Offer(UUID id,UUID city,UUID seller,UUID account,long tick,long epoch){this(id,city,seller,account,tick,epoch,null);}
        public Offer{if(hoeDamage!=null&&!WoodToolItems.supportedHoeDamage(hoeDamage))throw invalid("hoe-damage");}
        public Map<String,Object> facts(){var f=new LinkedHashMap<String,Object>();f.put("offer",id.toString());f.put("seller",seller.toString());f.put("item",hoeDamage==null?"minecraft:oak_planks":"minecraft:wooden_hoe");f.put("publishedTick",tick);if(hoeDamage!=null){var hoe=new ItemStack(Items.WOODEN_HOE);hoe.setDamage(hoeDamage);f.put("hoeDamage",hoeDamage);f.put("maxDamage",hoe.getMaxDamage());f.put("components",hoe.getComponents().toString());}f.put("meaning","Voluntary willingness to be asked only. Stock, quantity and price are unknown; neither party has accepted a trade.");return Collections.unmodifiableMap(f);}
    }
    private record Published(Offer offer,SimpleInventory image,long started){ }
    private record Party(Account account,VillagerEntity resident,SimpleInventory image){ }
    /** One boot-local deliberation baseline, independent of an Offer's lifetime or the actor's own result. */
    record SupplyFacts(UUID city,UUID account,long epoch,SimpleInventory image,Map<String,Object> needs){
        boolean same(SupplyFacts next){return next!=null&&city.equals(next.city)&&account.equals(next.account)&&epoch==next.epoch&&WoodMaterialItems.equal(image,next.image)&&needs.equals(next.needs);}
    }
    static final class SupplyReview {
        private SupplyFacts baseline;
        boolean needsReview(SupplyFacts facts){return baseline==null||!baseline.same(facts);}
        void offered(SupplyFacts facts){baseline=facts;}
    }
    private enum Stage{LOT,PRICE,BUY}
    private static final class Quote {
        final UUID id=UUID.randomUUID();final Offer offer;final Party buyer,seller;final WoodToolState.Purpose purpose;
        final long tick,started;final int requested;final List<WoodToolState.MarketStep> buyerSteps=new ArrayList<>(),sellerSteps=new ArrayList<>();
        Stage stage=Stage.LOT;int quantity,price;boolean posted,settling;long requestTick;
        EmeraldDecisionService.Request request;EmeraldDecisionService.PriceRequest priceRequest;
        Map<String,String> options=Map.of();Map<String,Object> observation=Map.of();
        Quote(Offer offer,Party buyer,Party seller,WoodToolState.Purpose purpose,int requested,long tick,long started,UUID askRequest){this.offer=offer;this.buyer=buyer;this.seller=seller;this.purpose=purpose;this.requested=requested;this.tick=tick;this.started=started;buyerSteps.add(new WoodToolState.MarketStep(tick,"ASK","ASK_"+requested,askRequest));sellerSteps.add(new WoodToolState.MarketStep(tick,"ASK_RECEIVED","ASK_"+requested,askRequest));}
    }
    private final LinkedHashMap<UUID,Published> offers=new LinkedHashMap<>();
    private final Map<UUID,SupplyReview> supplyReviews=new HashMap<>();
    private Quote pending;
    private EmeraldWoodMarket(){ }
    private static EmeraldWoodMarket get(ServerWorld w){return SERVICES.computeIfAbsent(w.getServer(),s->new EmeraldWoodMarket());}
    public static boolean actorConversationBusy(ServerWorld w,UUID actor){var s=SERVICES.get(w.getServer());var q=s==null?null:s.pending;return q!=null&&(q.buyer.resident().getUuid().equals(actor)||q.seller.resident().getUuid().equals(actor));}
    static boolean owns(ServerWorld w,UUID actor,UUID token){var s=SERVICES.get(w.getServer());return s!=null&&s.pending!=null&&s.pending.id.equals(token)&&actorConversationBusy(w,actor);}
    private static Party actor(ServerWorld w,UUID id,UUID token){
        var cities=CityRegistryState.lookup(w);var city=cities==null?null:cities.residentOwner(id);var accounts=EmeraldAccountRegistryState.lookup(w);var a=accounts==null?null:accounts.personal(id);
        if(cities==null||!cities.writable()||city==null||!city.foodEnabled()||!Boolean.TRUE.equals(city.residents().get(id))||accounts==null||!accounts.writable()||a==null||a.kind()!=Kind.PERSONAL||!a.ownerId().equals(id)||!a.cityId().equals(city.id()))return null;
        if(!(w.getEntity(id) instanceof VillagerEntity v)||!v.isAlive()||v.isRemoved()||v.isBaby()||v.isAiDisabled()||v.isSleeping()||v.hasCustomer()||!v.getNavigation().isIdle()||!((VillagerDebugAccess)v).jev$woodToolContextAvailable()||!EmeraldLaborService.woodMarketChoiceAvailable(w,id,token))return null;
        try{if(EmeraldAccountService.paymentInventory(w,a)!=v.getInventory())return null;return new Party(a,v,WoodMaterialItems.copy(v.getInventory()));}catch(RuntimeException unknown){return null;}
    }
    public static boolean canPublish(ServerWorld w,VillagerEntity seller){var p=actor(w,seller.getUuid(),null);var s=SERVICES.get(w.getServer());if(p==null||defaultBoards(p.image())<1||s!=null&&s.offers.containsKey(seller.getUuid()))return false;var review=s==null?null:s.supplyReviews.get(seller.getUuid());return review==null||review.needsReview(supplyFacts(p.image(),p.account().cityId(),p.account().accountId(),CityRegistryState.lookup(w).knowledgeEpoch(p.account().cityId()),((VillagerDebugAccess)seller).jev$woodToolFacts()));}
    /** Capture the actual question's facts, before installing this actor's own pending reservation. */
    public static void reviewedPublication(ServerWorld w,VillagerEntity seller,Map<String,Object> personalFacts){thread(w);var cities=CityRegistryState.lookup(w);var city=cities==null?null:cities.residentOwner(seller.getUuid());var accounts=EmeraldAccountRegistryState.lookup(w);var account=accounts==null?null:accounts.personal(seller.getUuid());if(city!=null&&account!=null)get(w).supplyReviews.computeIfAbsent(seller.getUuid(),id->new SupplyReview()).offered(supplyFacts(seller.getInventory(),city.id(),account.accountId(),cities.knowledgeEpoch(city.id()),personalFacts));}
    static SupplyFacts supplyFacts(SimpleInventory inventory,UUID city,UUID account,long epoch,Map<String,Object> personalFacts){
        var needs=new LinkedHashMap<String,Object>();for(var key:List.of("healthHp","maxHealthHp","pendingMeal","publicCargo"))needs.put(key,personalFacts.get(key));
        var plan=personalFacts.get("ownFoodPlan");needs.put("ownFoodPlan",plan instanceof Map<?,?> map?Collections.unmodifiableMap(new LinkedHashMap<>(map)):null);
        var hunger=personalFacts.get("ownHunger");needs.put("difficulty",hunger instanceof Map<?,?> map?map.get("difficulty"):null);
        return new SupplyFacts(city,account,epoch,WoodMaterialItems.copy(inventory),Collections.unmodifiableMap(needs));
    }
    public static List<Integer> hoeGroups(SimpleInventory bag){var groups=new TreeSet<Integer>();for(int i=0;i<bag.size();i++){var stack=bag.getStack(i);if(WoodToolItems.ordinaryHoe(stack))groups.add(stack.getDamage());}return List.copyOf(groups);}
    public static List<Integer> publishableHoeGroups(ServerWorld w,VillagerEntity seller){var p=actor(w,seller.getUuid(),null);var s=SERVICES.get(w.getServer());if(p==null||s!=null&&s.offers.containsKey(seller.getUuid()))return List.of();var review=s==null?null:s.supplyReviews.get(seller.getUuid());return review!=null&&!review.needsReview(supplyFacts(p.image(),p.account().cityId(),p.account().accountId(),CityRegistryState.lookup(w).knowledgeEpoch(p.account().cityId()),((VillagerDebugAccess)seller).jev$woodToolFacts()))?List.of():hoeGroups(p.image());}
    private static int stock(SimpleInventory bag,Integer damage){if(damage==null)return defaultBoards(bag);int n=0;for(int i=0;i<bag.size();i++)if(WoodToolItems.ordinaryHoe(bag.getStack(i))&&bag.getStack(i).getDamage()==damage)n++;return n;}
    public static void publish(ServerWorld w,VillagerEntity seller){publish(w,seller,null);}
    public static void publish(ServerWorld w,VillagerEntity seller,Integer damage){
        thread(w);var p=actor(w,seller.getUuid(),null);if(p==null||stock(p.image(),damage)<1)throw invalid("seller-unavailable");var s=get(w);if(s.offers.containsKey(seller.getUuid()))throw invalid("already-published");
        var city=p.account().cityId();var offer=new Offer(UUID.randomUUID(),city,seller.getUuid(),p.account().accountId(),w.getTime(),CityRegistryState.lookup(w).knowledgeEpoch(city),damage);
        s.offers.put(seller.getUuid(),new Published(offer,p.image(),System.nanoTime()));WoodToolState.get(w).published(seller.getUuid(),w.getTime(),damage!=null);
    }
    /** Only already published public facts enter the window. No other resident's inventory is read here. */
    public static List<Offer> visibleOffers(ServerWorld w,VillagerEntity buyer){return visibleOffers(w,buyer,true,false);}
    public static List<Offer> visibleOffers(ServerWorld w,VillagerEntity buyer,boolean boards,boolean hoes){
        var service=SERVICES.get(w.getServer());if(service==null||service.pending!=null)return List.of();var cities=CityRegistryState.lookup(w);var city=cities==null?null:cities.residentOwner(buyer.getUuid());if(city==null)return List.of();
        var visible=service.offers.values().stream().filter(p->p.offer().city().equals(city.id())&&!p.offer().seller().equals(buyer.getUuid())&&!expired(w,p.offer().tick(),p.started())&&p.offer().epoch()==cities.knowledgeEpoch(city.id()))
                .map(Published::offer).filter(o->o.hoeDamage()==null?boards:hoes).filter(o->w.getEntity(o.seller()) instanceof VillagerEntity v&&v.isAlive()&&buyer.squaredDistanceTo(v)<=16&&buyer.canSee(v)&&v.canSee(buyer)).sorted(Comparator.comparing(Offer::id)).toList();
        if(visible.size()<=4)return visible;int start=(int)Math.floorMod(w.getTime()/200+buyer.getUuid().getLeastSignificantBits(),visible.size());var out=new ArrayList<Offer>();for(int i=0;i<4;i++)out.add(visible.get((start+i)%visible.size()));return List.copyOf(out);
    }
    public static void ask(ServerWorld w,VillagerEntity buyer,Offer offered,int requested,UUID request,long captureTick,long started){
        thread(w);if(requested<1||requested>8||request==null||offered==null)throw invalid("ask-binding");var s=get(w);if(s.pending!=null)throw invalid("conversation-busy");
        var published=s.offers.get(offered.seller());var b=actor(w,buyer.getUuid(),null);var seller=actor(w,offered.seller(),null);var state=WoodToolState.lookup(w);var purpose=state==null?null:state.purpose(buyer.getUuid());
        if(published==null||!published.offer().equals(offered)||expired(w,offered.tick(),published.started())||b==null||seller==null||!b.account().cityId().equals(offered.city())||!seller.account().accountId().equals(offered.account())||purpose==null||!procurementReady(w,buyer,offered)||!nearby(b,seller)||!WoodMaterialItems.equal(published.image(),seller.image())||expired(w,captureTick,started))throw invalid("ask-unavailable");
        s.pending=new Quote(offered,b,seller,purpose,requested,captureTick,started,request);s.offers.remove(offered.seller());
    }
    public static void tick(MinecraftServer server){
        var s=SERVICES.get(server);if(s==null)return;var w=server.getOverworld();
        if(!server.getTickManager().shouldTick()){s.offers.clear();if(s.pending!=null)s.end(w,"frozen",0,0);return;}
        s.offers.values().removeIf(p->{var a=actor(w,p.offer().seller(),null);return expired(w,p.offer().tick(),p.started())||a==null||CityRegistryState.lookup(w).knowledgeEpoch(p.offer().city())!=p.offer().epoch()||!WoodMaterialItems.equal(a.image(),p.image());});
        if(s.pending!=null)try{s.advance(w);}catch(RuntimeException failed){boolean settling=s.pending!=null&&s.pending.settling;s.end(w,failureOutcome(failed,settling),settling?null:0,settling?null:0);}
    }
    private void advance(ServerWorld w){
        var q=pending;var problem=quoteProblem(w,q);if(problem!=null){end(w,problem,0,0);return;}
        if(q.request==null&&q.priceRequest==null){if(!EmeraldDecisionService.available(w))return;submit(w,q);return;}
        long begun=q.priceRequest!=null?q.priceRequest.started():q.request.started();if(w.getTime()<q.requestTick||w.getTime()-q.requestTick>40||System.nanoTime()-begun>TimeUnit.SECONDS.toNanos(2)){end(w,"answer-expired",0,0);return;}
        if(q.stage==Stage.PRICE){
            if(!q.priceRequest.answer().isDone())return;var decision=q.priceRequest.answer().join();diagnostic(q,q.priceRequest.id(),decision);var request=q.priceRequest.id();
            q.sellerSteps.add(new WoodToolState.MarketStep(w.getTime(),"PRICE_PERMISSION",decision.action().choice(),request));var conditional=decision.quantities().get("PROCEED");if(conditional!=null)q.sellerSteps.add(new WoodToolState.MarketStep(w.getTime(),"PRICE_CONDITIONAL",conditional.choice(),request));
            int selected=approvedPrice(decision,q.options);q.priceRequest=null;if(selected==0){end(w,"seller-wait",0,0);return;}q.price=selected;q.posted=true;q.buyerSteps.add(new WoodToolState.MarketStep(w.getTime(),"PUBLIC_QUOTE","SELL_"+q.quantity+"_PRICE_"+q.price,request));q.stage=Stage.BUY;return;
        }
        if(!q.request.answer().isDone())return;var answer=q.request.answer().join();diagnostic(q,q.request.id(),answer);if(!q.options.containsKey(answer.choice()))throw new UnapprovedChoice();
        var steps=q.stage==Stage.LOT?q.sellerSteps:q.buyerSteps;steps.add(new WoodToolState.MarketStep(w.getTime(),q.stage.name(),answer.choice(),q.request.id()));if(q.stage==Stage.BUY)q.sellerSteps.add(new WoodToolState.MarketStep(w.getTime(),"BUYER_RESPONSE",answer.choice(),q.request.id()));q.request=null;
        if(answer.choice().equals("WAIT")||answer.choice().equals("DECLINE")){end(w,(q.stage==Stage.LOT?"seller-":"buyer-")+answer.choice().toLowerCase(Locale.ROOT),0,0);return;}
        if(q.stage==Stage.LOT){q.quantity=Integer.parseInt(answer.choice().substring(5));q.stage=Stage.PRICE;return;}
        if(!answer.choice().equals("ACCEPT"))throw new UnapprovedChoice();q.settling=true;
        var result=EmeraldTradeService.tradeWoodGoods(w,q.buyer.account().ownerId(),q.seller.account().ownerId(),q.buyer.account().accountId(),q.seller.account().accountId(),q.quantity,q.price,q.offer.hoeDamage(),q.id,q.tick);
        end(w,result.get("status").toString(),((Number)result.get(q.offer.hoeDamage()==null?"movedOakPlanks":"movedWoodenHoes")).intValue(),((Number)result.get("movedEmeralds")).intValue());
    }
    private void submit(ServerWorld w,Quote q){
        var actor=q.stage==Stage.BUY?q.buyer.resident():q.seller.resident();q.observation=marketObservation(WoodToolWork.marketFacts(w,actor),q.stage.name(),q.stage==Stage.BUY?q.seller.resident().getUuid():q.buyer.resident().getUuid(),q.requested,q.quantity==0?null:q.quantity,q.posted?q.price:null,q.offer.hoeDamage());
        if(q.stage==Stage.PRICE){q.options=priceChoices();q.priceRequest=EmeraldDecisionService.requestPrice(w,q.observation,q.options,PRICE_INSTRUCTIONS);if(q.priceRequest!=null){q.requestTick=w.getTime();diagnostic(q,q.priceRequest.id(),null);}return;}
        q.options=q.stage==Stage.LOT?lotChoices(stock(q.seller.image(),q.offer.hoeDamage())):buyerChoices(q.buyer.image(),q.seller.image(),q.quantity,q.price,q.offer.hoeDamage());
        q.request=EmeraldDecisionService.request(w,q.observation,q.options,q.stage==Stage.LOT?LOT_INSTRUCTIONS:BUY_INSTRUCTIONS);if(q.request!=null){q.requestTick=w.getTime();diagnostic(q,q.request.id(),null);}
    }
    private static String quoteProblem(ServerWorld w,Quote q){
        var problem=partyProblem(w,q.buyer,q.id);if(problem!=null)return problem;problem=partyProblem(w,q.seller,q.id);if(problem!=null)return problem;
        if(expired(w,q.tick,q.started))return "quote-expired";
        if(CityRegistryState.lookup(w).knowledgeEpoch(q.offer.city())!=q.offer.epoch())return "permission-changed";
        if(!nearby(q.buyer,q.seller))return "contact-notready";
        var state=WoodToolState.lookup(w);if(state==null||!state.writable())return "purpose-unknown";
        if(!Objects.equals(q.purpose,state.purpose(q.buyer.resident().getUuid())))return "purpose-changed";
        return procurementReady(w,q.buyer.resident(),q.offer)?null:"procurement-notready";
    }
    private static String partyProblem(ServerWorld w,Party p,UUID token){
        var id=p.resident().getUuid();var cities=CityRegistryState.lookup(w);var city=cities==null||!cities.writable()?null:cities.residentOwner(id);var current=w.getEntity(id);boolean same=current==p.resident();
        var living=city!=null&&city.id().equals(p.account().cityId())?city.residents().get(id):null;
        var problem=residentOutcome(living,current!=null,same,same&&p.resident().isRemoved(),same&&p.resident().isAlive());if(problem!=null)return problem;
        if(cities==null||!cities.writable())return "permission-unknown";
        if(city==null||!city.id().equals(p.account().cityId())||!Boolean.TRUE.equals(living)||!city.foodEnabled()||!city.allowsEdit(p.resident().getBlockPos()))return "permission-changed";
        var accounts=EmeraldAccountRegistryState.lookup(w);if(accounts==null||!accounts.writable())return "account-unknown";
        if(!p.account().equals(accounts.personal(id)))return "permission-changed";
        try{if(EmeraldAccountService.paymentInventory(w,p.account())!=p.resident().getInventory())return "account-unknown";}catch(RuntimeException unavailable){return "account-unknown";}
        if(!WoodMaterialItems.equal(p.image(),p.resident().getInventory()))return "inventory-changed";
        return actor(w,id,token)==null?"resident-notready":null;
    }
    /** A missing/removed entity is not death evidence; false membership is the registry's explicit died record. */
    static String residentOutcome(Boolean registeredLiving,boolean loaded,boolean same,boolean removed,boolean alive){if(Boolean.FALSE.equals(registeredLiving))return "resident-dead";if(!loaded)return "resident-unknown";if(!same)return "resident-replaced-unknown";if(removed)return "resident-removed-unknown";return alive?null:"resident-dead";}
    private static final class UnapprovedChoice extends IllegalArgumentException { }
    /** Fixed local categories only: never copy exception messages or provider response text into history. */
    static String failureOutcome(RuntimeException failure,boolean settling){
        if(settling)return "technical-failure-movement-unknown";
        Throwable cause=failure;for(int i=0;i<4&&cause instanceof CompletionException&&cause.getCause()!=null;i++)cause=cause.getCause();
        if(cause instanceof JevFailure jev)return switch(jev.category()){case "PROTOCOL"->"protocol-failure";case "TIMEOUT"->"api-timeout";case "CANCELLED"->"request-cancelled";case "AUTH","CONFIG","RATE_LIMIT","OVERLOADED","SERVER","NETWORK"->"api-failure";default->"api-failure-unknown";};
        if(cause instanceof CancellationException)return "request-cancelled";return cause instanceof UnapprovedChoice?"protocol-failure":"technical-failure-unknown";
    }
    private static boolean nearby(Party a,Party b){return a.resident().squaredDistanceTo(b.resident())<=16&&a.resident().canSee(b.resident())&&b.resident().canSee(a.resident());}
    private static boolean expired(ServerWorld w,long tick,long started){return w.getTime()<tick||w.getTime()-tick>LIFETIME||System.nanoTime()-started>NANOS;}
    public static void cancelActor(ServerWorld w,UUID actor,String reason){var s=SERVICES.get(w.getServer());if(s!=null){s.offers.remove(actor);if(actorConversationBusy(w,actor)){var problem=quoteProblem(w,s.pending);s.end(w,problem==null?"resident-notready":problem,0,0);}}}
    public static void stopping(MinecraftServer server){var s=SERVICES.remove(server);if(s!=null){s.offers.clear();if(s.pending!=null)s.end(server.getOverworld(),"server-stopping",0,0);}}
    private void end(ServerWorld w,String outcome,Integer boards,Integer coins){
        var q=pending;if(q==null)return;pending=null;if(q.request!=null)q.request.answer().cancel(false);if(q.priceRequest!=null)q.priceRequest.answer().cancel(false);
        Integer buyerBoards=null,sellerBoards=null,buyerHoes=null,sellerHoes=null;
        Integer sellerGoods=boards==null?null:Integer.valueOf(-boards);
        Integer buyerCoins=coins==null?null:Integer.valueOf(-coins);
        if(q.offer.hoeDamage()==null){buyerBoards=boards;sellerBoards=sellerGoods;}
        else{if(boards!=null){buyerBoards=0;sellerBoards=0;}buyerHoes=boards;sellerHoes=sellerGoods;}
        try{var state=WoodToolState.get(w);
            state.marketResult(q.buyer.resident().getUuid(),q.purpose.site(),w.getTime(),outcome,new WoodToolState.MarketRound(q.id,q.seller.resident().getUuid(),"buyer",q.requested,q.posted?q.quantity:null,q.posted?q.price:null,q.buyerSteps,buyerBoards,buyerCoins,q.offer.hoeDamage(),buyerHoes));
            state.marketResult(q.seller.resident().getUuid(),null,w.getTime(),outcome,new WoodToolState.MarketRound(q.id,q.buyer.resident().getUuid(),"seller",q.requested,q.quantity==0?null:q.quantity,q.posted?q.price:null,q.sellerSteps,sellerBoards,coins,q.offer.hoeDamage(),sellerHoes));
        }catch(RuntimeException unknown){dev.zyzy.jev.JevMinecraft.LOGGER.warn("Wood market history unavailable after terminal result {}",outcome);}
    }
    private static void diagnostic(Quote q,UUID request,Object answer){try{var f=new LinkedHashMap<String,Object>();f.put("conversation",q.id.toString());f.put("request",request.toString());f.put("stage",q.stage.name());f.put("captureTick",q.requestTick);f.put("observation",q.observation);f.put("options",q.options);f.put("answer",answer);f.put("meaning","Original bounded request/answer only; shared usage is counted once. Conditional price alone is not consent.");dev.zyzy.jev.JevMinecraft.LOGGER.info("Jev wood market {}",new com.google.gson.GsonBuilder().serializeNulls().create().toJson(f));}catch(RuntimeException ignored){/* Diagnostics never grant or revoke permission. */}}
    static int defaultBoards(SimpleInventory bag){int n=0;for(int i=0;i<bag.size();i++)if(WoodMaterialItems.plain(bag.getStack(i),Items.OAK_PLANKS))n+=bag.getStack(i).getCount();return n;}
    static Map<String,String> lotChoices(int stock){var out=new LinkedHashMap<String,String>();out.put("WAIT","Keep all your goods; no quote.");for(int q=1;q<=Math.min(8,stock);q++)out.put("SELL_"+q,"Offer "+q+" shown personal goods, keeping "+(stock-q)+" goods of this group. No price or sale is approved.");return Collections.unmodifiableMap(out);}
    static Map<String,String> priceChoices(){var out=new LinkedHashMap<String,String>();for(int p=1;p<=128;p++)out.put("PRICE_"+p,Integer.toString(p));return Collections.unmodifiableMap(out);}
    static int approvedPrice(JevBusinessDecision decision,Map<String,String> offered){if(decision.action().choice().equals("WAIT"))return 0;if(!decision.action().choice().equals("PROCEED"))throw new UnapprovedChoice();var amount=decision.quantities().get("PROCEED");if(amount==null||!offered.containsKey(amount.choice()))throw new UnapprovedChoice();return Integer.parseInt(amount.choice().substring(6));}
    static Map<String,String> buyerChoices(SimpleInventory buyer,SimpleInventory seller,int q,int price){return buyerChoices(buyer,seller,q,price,null);}
    static Map<String,String> buyerChoices(SimpleInventory buyer,SimpleInventory seller,int q,int price,Integer damage){var out=new LinkedHashMap<String,String>();out.put("DECLINE","Refuse the exact offered batch and total; move nothing.");out.put("WAIT","Wait; move nothing.");if(damage==null?EmeraldInventoryTrade.tradeOakPlanks(WoodMaterialItems.copy(buyer),WoodMaterialItems.copy(seller),q,price).traded():EmeraldInventoryTrade.tradeWoodenHoes(WoodMaterialItems.copy(buyer),WoodMaterialItems.copy(seller),q,damage,price).traded())out.put("ACCEPT","Pay "+price+" real Emeralds for exactly "+q+" item(s) in the shown batch. No manufacture or work is approved.");return Collections.unmodifiableMap(out);}
    static Map<String,Object> marketObservation(Map<String,Object> own,String stage,UUID other,int requested,Integer q,Integer price){return marketObservation(own,stage,other,requested,q,price,null);}
    static Map<String,Object> marketObservation(Map<String,Object> own,String stage,UUID other,int requested,Integer q,Integer price,Integer damage){var out=new LinkedHashMap<String,Object>(own);out.put("role",damage==null?"private-oak-board-market":"private-wooden-hoe-market");out.put("stage",stage);var terms=new LinkedHashMap<String,Object>();terms.put("counterparty",other.toString());terms.put("item",damage==null?"minecraft:oak_planks":"minecraft:wooden_hoe");if(damage!=null){var tool=new ItemStack(Items.WOODEN_HOE);tool.setDamage(damage);terms.put("hoeDamage",damage);terms.put("maxDamage",tool.getMaxDamage());terms.put("components",tool.getComponents().toString());}terms.put("requested",requested);terms.put("quantity",q);terms.put("price",price);terms.put("meaning","Public request or exact offered whole-batch terms only; the other resident's resources and goals are unknown.");out.put("publicTerms",terms);return Collections.unmodifiableMap(out);}
    private static boolean procurementReady(ServerWorld w,VillagerEntity buyer,Offer offer){return offer.hoeDamage()==null?WoodToolWork.procurementReady(w,buyer):WoodToolWork.hoeProcurementReady(w,buyer);}
    private static void thread(ServerWorld w){if(!w.getServer().isOnThread()||w!=w.getServer().getOverworld())throw invalid("overworld-server-thread-required");}
    private static IllegalStateException invalid(String reason){return new IllegalStateException("wood-market-"+reason);}
    static final String PRICE_INSTRUCTIONS="Independently PROCEED or WAIT for posting this exact shown personal-goods batch. A separate conditional price selects the whole-batch real integer Emerald total, all 1..128. WAIT ignores it entirely. No default price, forced sale or buyer wealth is provided. Buyer may refuse. These are personal goods, not food, wages or food production. No manufacture or till is approved. "+WoodToolWork.INSTRUCTIONS;
    private static final String LOT_INSTRUCTIONS="This visible resident independently asked for shown personal goods. Independently choose SELL_1..8 from your own actual ordinary stock, or WAIT. Your quantity may differ from the request and will be explicit to the buyer. No price is approved now; you independently quote next. You need no crop plan, seeds, land/table rights or positive cash to sell. The buyer's private cash, inventory and purpose are unknown. "+WoodToolWork.INSTRUCTIONS;
    static final String BUY_INSTRUCTIONS="Independently ACCEPT this seller's shown exact personal-goods batch and whole-batch Emerald price, DECLINE, or WAIT. Your earlier ASK only requested a quote. Consider your own real one-tile purpose, seeds, rights, existing tools, food and wallet. An actual wooden hoe needs no boards/table to use after purchase; an existing usable hoe is not a shortage. No counteroffer or future free money is promised. An acceptance only exchanges the exact shown goods and coins; later crafting and tilling each need another independent choice. "+WoodToolWork.INSTRUCTIONS;
}
