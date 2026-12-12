package dev.zyzy.jev.city.economy;

import dev.zyzy.jev.city.ResidentFoodAccess;
import dev.zyzy.jev.city.ResidentFoodObservation;
import dev.zyzy.jev.city.ResidentFoodState;
import dev.zyzy.jev.debug.VillagerDebugAccess;
import dev.zyzy.jev.network.JevChoiceAnswer;
import dev.zyzy.jev.network.JevBusinessDecision;
import dev.zyzy.jev.network.JevFailure;
import java.util.*;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;
import net.minecraft.village.VillagerProfession;
import static dev.zyzy.jev.city.economy.EmeraldAccountRegistryState.*;

/** A finite private enterprise quote, independent buyer travel, and bilateral purchase consent. */
public final class EmeraldEnterpriseMarket {
    private static final Map<MinecraftServer,EmeraldEnterpriseMarket> SERVICES = new IdentityHashMap<>();
    private static final long LIFETIME_TICKS = 400, LIFETIME_NANOS = TimeUnit.SECONDS.toNanos(20);
    static final String UNQUOTED_NO_STOCK="request-unquoted-no-available-stock";
    private static final String OWNER_CONTEXT_INSTRUCTIONS=" Goal is revisable, not a sale order. Use ownNeeds/actualBusiness. "+EmeraldEnterpriseService.HISTORY_INSTRUCTIONS;
    private static final String LOT_INSTRUCTIONS = "Private farm SELL: independently choose PROCEED or WAIT for continuing a carrot quote. The separate hypothetical LOT selects a visible buyer and quantity; WAIT ignores it. Kept stock=enterpriseCarrots-quantity. Next independently choose whether to quote and a positive integer whole-batch Emerald price, now unknown. Nothing moves or commits a sale. Company food isn't personal meal food. Consider seed, future demand, needs, cash and responses. Buyer may refuse. No sale, quantity or reserve ratio is mandated."+OWNER_CONTEXT_INSTRUCTIONS;
    private static final String INQUIRY_LOT_INSTRUCTIONS = "You operate this private farm. This visible resident independently asked for a carrot quote; you have not chosen SELL and the resident has not accepted a purchase. Independently choose PROCEED or WAIT for quoting to this requester. The separate hypothetical LOT selects an exact batch; WAIT ignores it. No price is posted yet: next independently choose quoting permission and a positive integer whole-batch Emerald total. No money or food moves now. All stock belongs to the enterprise, not your private meal wallet. Consider real stock, committed production seed, future demand and observed responses. No sale, quantity, reserve ratio or price is recommended. The buyer may refuse or counter the quote."+OWNER_CONTEXT_INSTRUCTIONS;
    private static final String PRICE_INSTRUCTIONS = "Independently choose PROCEED or WAIT for quoting this carrot batch. If PROCEED, use the separately selected positive integer whole-batch Emerald price (fractional unit price allowed). WAIT ignores that hypothetical price entirely. Buyer wallets unknown; unaccepted quotes earn zero. Use actual stock, results and responses; no fixed price or forced sale."+OWNER_CONTEXT_INSTRUCTIONS;
    private static final String COUNTER_INSTRUCTIONS="You are the private enterprise operator. This buyer proposes the shown exact batch and total. Independently accept or refuse using real stock, production needs, operating results and prior responses. No forced discount or sale. Buyer private wallet remains unknown."+OWNER_CONTEXT_INSTRUCTIONS;
    static final String TRAVEL_INSTRUCTIONS="You are this resident, not the enterprise manager. Independently decide whether to walk to the enterprise barrel to consider its quoted carrot batch. Arrival requires a new BUY/COUNTER/DECLINE decision; walking neither pays nor accepts. Consider your own cash, due meals, planting needs and uncertainty. No mandated purchase and no future free wage or food. "+EmeraldEnterpriseService.HISTORY_INSTRUCTIONS;
    static final String BUY_INSTRUCTIONS="You are this buyer at the private enterprise market. Independently ACCEPT the exact batch and total, COUNTER with a lower whole-batch price, COUNTER_QUANTITY with a smaller batch and its price, DECLINE or WAIT. Bought carrots become your food and can satisfy your own pending meal. Only your own money and needs are visible. The operator must independently accept a counter. No automatic wage, mandated purchase or spending ratio. "+EmeraldEnterpriseService.HISTORY_INSTRUCTIONS;
    static final String BID_LOT_INSTRUCTIONS="Choose a smaller carrot batch for your counteroffer. Its whole-batch Emerald price will be selected next. Use your own meal and planting needs, cash and observed trades; quantities are feasible choices, not recommendations. The operator may refuse. "+EmeraldEnterpriseService.HISTORY_INSTRUCTIONS;
    static final String BID_INSTRUCTIONS="Choose your exact affordable integer Emerald total for this proposed batch. These prices are executable bounds, not recommended values. The private enterprise operator must approve the exact quantity and total before money or food moves. "+EmeraldEnterpriseService.HISTORY_INSTRUCTIONS;
    private enum Stage { LOT, PRICE, TRAVEL, APPROACH, BUY, BID_LOT, BID, SELL_COUNTER }
    private record Buyer(Account account,VillagerEntity resident) { }
    private static final class Negotiation {
        final UUID id = UUID.randomUUID(), token = UUID.randomUUID();
        final EmeraldEnterpriseState.Enterprise enterprise;
        final VillagerEntity operator;
        final Account account;
        final List<Buyer> buyers;
        final long openedTick, openedNanos = System.nanoTime();
        final List<ItemStack> stockBefore;
        Stage stage = Stage.LOT;
        Buyer buyer;
        int carrots, price, askingCarrots, askingPrice;
        boolean smaller, navigationProbe, operatorApproach, buyerRequestedQuote, quoteRequestProbe;
        List<ItemStack> walletBefore;
        EmeraldDecisionService.Request request;
        EmeraldDecisionService.PriceRequest priceRequest;
        EmeraldDecisionService.LotRequest lotRequest;
        long requestTick = -1;
        Map<String,String> choices = Map.of(), bids = Map.of(), lots = Map.of();
        EmeraldEnterpriseMarketMemory memory;
        Negotiation(EmeraldEnterpriseState.Enterprise enterprise,VillagerEntity operator,Account account,
                List<Buyer> buyers,Inventory stock,long tick) {
            this.enterprise=enterprise;this.operator=operator;this.account=account;this.buyers=List.copyOf(buyers);
            this.stockBefore=image(stock);this.openedTick=tick;
        }
    }
    private Negotiation pending;
    private final ArrayDeque<Map<String,Object>> events = new ArrayDeque<>();
    private long seq, settled, declines, waits, rejected;
    private String error = "none";
    private EmeraldEnterpriseMarket() { }
    private static EmeraldEnterpriseMarket get(MinecraftServer server) { return SERVICES.computeIfAbsent(server,s->new EmeraldEnterpriseMarket()); }
    private static void thread(ServerWorld world) {
        if(!world.getServer().isOnThread() || world != world.getServer().getOverworld())
            throw new IllegalStateException("economy-overworld-server-thread-required");
    }
    public static boolean busy(ServerWorld world) {thread(world);var service=SERVICES.get(world.getServer());return service!=null&&service.pending!=null;}
    public static boolean busy(ServerWorld world,UUID enterprise) {thread(world);var service=SERVICES.get(world.getServer());return service!=null&&service.pending!=null&&service.pending.enterprise.id().equals(enterprise);}
    public static boolean actorConversationBusy(ServerWorld world,UUID actor){
        var s=SERVICES.get(world.getServer());var p=s==null?null:s.pending;
        return p!=null&&(p.operator.getUuid().equals(actor)||p.buyer!=null&&p.buyer.resident().getUuid().equals(actor)
                ||p.buyerRequestedQuote&&!p.buyers.isEmpty()&&p.buyers.getFirst().resident().getUuid().equals(actor));
    }
    public static Map<String,Object> start(ServerWorld world,UUID enterpriseId,UUID operatorId) {
        thread(world);var service=get(world.getServer());
        if(EmeraldLaborService.actorUnavailableForPrivateConversation(world,operatorId))throw new IllegalStateException("economy-enterprise-actor-public-busy");
        if(service.pending!=null) throw new IllegalStateException("economy-enterprise-market-busy");
        var state=EmeraldEnterpriseState.lookup(world);var e=state==null?null:state.get(enterpriseId);
        if(e==null)throw new IllegalArgumentException("economy-enterprise-not-found");
        EmeraldEnterpriseState.authorize(world,e,operatorId);
        var operator=(VillagerEntity)world.getEntity(operatorId);
        if(EmeraldLaborService.actorUnavailableForPrivateConversation(world,operatorId))throw new IllegalStateException("economy-enterprise-actor-public-busy");
        var registry=EmeraldAccountRegistryState.lookup(world);var account=registry==null?null:registry.enterprise(enterpriseId);
        if(account==null)throw new IllegalStateException("economy-enterprise-account-not-found");
        var stock=EmeraldAccountService.paymentInventory(world,account);
        int availableFood=EmeraldEnterpriseService.availableFood(world,e.id(),stock);
        if(availableFood==0)throw new IllegalStateException("economy-enterprise-no-products");
        var buyers=visibleBuyers(world,e,operator);
        if(buyers.isEmpty())throw new IllegalStateException("economy-enterprise-no-visible-buyers");
        if(EmeraldDecisionService.remaining(world)<3)throw new IllegalStateException("economy-enterprise-incomplete-request-budget");
        var n=new Negotiation(e,operator,account,buyers,stock,world.getTime());
        if(lotChoices(availableFood,buyerDistances(n),EmeraldDecisionService.remaining(world)).isEmpty())
            throw new IllegalStateException("economy-enterprise-incomplete-request-budget");
        service.pending=n;service.error="none";
        n.memory=new EmeraldEnterpriseMarketMemory(false,null);remember(world,n);
        service.event(world,Map.of("stage","sale-start","enterprise",e.id().toString(),"operator",operatorId.toString()));
        return Map.of("status","negotiating","enterprise",e.id().toString(),"decisionProvider","jev","economicReceipt",false);
    }
    /** Called after this buyer's real ASK_QUOTE choice. Asking is neither a sale nor permission to pay. */
    public static Map<String,Object> requestQuote(ServerWorld world,UUID enterpriseId,UUID buyerId) {
        return requestQuote(world,enterpriseId,buyerId,false);
    }
    /** Same physical eligibility checks, but the administrator probe never submits a model request. */
    static Map<String,Object> requestQuoteProbe(ServerWorld world,UUID enterpriseId,UUID buyerId) {
        return requestQuote(world,enterpriseId,buyerId,true);
    }
    private static Map<String,Object> requestQuote(ServerWorld world,UUID enterpriseId,UUID buyerId,boolean probe) {
        thread(world);var service=SERVICES.get(world.getServer());
        if(EmeraldLaborService.actorUnavailableForPrivateConversation(world,buyerId))throw new IllegalStateException("economy-enterprise-actor-public-busy");
        if(service!=null&&service.pending!=null)throw new IllegalStateException("economy-enterprise-market-busy");
        var state=EmeraldEnterpriseState.lookup(world);var e=state==null?null:state.get(enterpriseId);
        if(e==null)throw new IllegalArgumentException("economy-enterprise-not-found");
        EmeraldEnterpriseState.authorize(world,e,e.operatorId());
        var buyer=inquiryBuyer(world,e,buyerId,true);
        var operator=(VillagerEntity)world.getEntity(e.operatorId());
        var account=EmeraldAccountRegistryState.lookup(world).enterprise(enterpriseId);
        if(account==null)throw new IllegalStateException("economy-enterprise-account-not-found");
        var stock=EmeraldAccountService.paymentInventory(world,account);
        int availableFood=EmeraldEnterpriseService.availableFood(world,e.id(),stock);
        if(availableFood==0)return unquotedRequest(EmeraldEnterpriseBrainState.lookup(world),world.getTime(),
                e.id(),e.operatorId(),buyerId,UUID.randomUUID(),probe);
        service=get(world.getServer());
        var n=new Negotiation(e,operator,account,List.of(buyer),stock,world.getTime());
        if(lotChoices(availableFood,buyerDistances(n),EmeraldDecisionService.remaining(world)).isEmpty())
            throw new IllegalStateException("economy-enterprise-incomplete-request-budget");
        n.buyerRequestedQuote=true;n.quoteRequestProbe=probe;
        if(!probe)n.memory=new EmeraldEnterpriseMarketMemory(true,buyerId);
        // Keep buyer unset until LOT chooses a batch: remote requesters must not hit BUY's near-barrel guard.
        n.walletBefore=image(EmeraldAccountService.paymentInventory(world,buyer.account()));
        service.pending=n;service.error="none";
        remember(world,n);
        String provider=probe?"admin-test":"jev-authorized";
        service.event(world,Map.of("stage","quote-requested","enterprise",e.id().toString(),"buyer",buyerId.toString(),
                "decisionProvider",provider,"economicReceipt",false,"economicAcceptance",false));
        var result=new LinkedHashMap<String,Object>();result.put("status","quote-requested");result.put("enterprise",e.id().toString());
        result.put("decisionProvider",provider);result.put("economicReceipt",false);result.put("economicAcceptance",false);
        if(probe){var facts=sellerObservation(world,n);facts.put("visibleBuyers",visibleBuyerFacts(n));result.put("state",marketObservation(facts));}
        return Collections.unmodifiableMap(result);
    }
    /** Only the validated real ASK records demand. No quote, market pending, inventory or reservation. */
    static Map<String,Object> unquotedRequest(EmeraldEnterpriseBrainState brain,long tick,UUID enterprise,
            UUID operator,UUID buyer,UUID round,boolean probe){
        if(!probe){
            var memory=new EmeraldEnterpriseMarketMemory(true,buyer);memory.ended(tick,UNQUOTED_NO_STOCK);
            EmeraldEnterpriseBuyerMemory.market(Objects.requireNonNull(brain),tick,enterprise,operator,round,memory);
        }
        return Map.of("status",UNQUOTED_NO_STOCK,"enterprise",enterprise.toString(),
                "decisionProvider",probe?"admin-test":"jev-authorized","economicReceipt",false,"economicAcceptance",false,
                "requestRecorded",!probe,"quotePosted",false,"marketPending",false);
    }
    private static Buyer inquiryBuyer(ServerWorld world,EmeraldEnterpriseState.Enterprise e,UUID buyerId,boolean idle) {
        var brain=EmeraldEnterpriseBrainState.lookup(world);
        if(brain==null||!brain.inquiries(e.id()))throw new IllegalStateException("economy-enterprise-inquiries-off");
        var registry=EmeraldAccountRegistryState.lookup(world);var wallet=registry==null?null:registry.personal(buyerId);
        if(wallet==null||wallet.kind()!=Kind.PERSONAL||!wallet.ownerId().equals(buyerId)||!wallet.cityId().equals(e.cityId())
                ||buyerId.equals(e.ownerId())||buyerId.equals(e.operatorId())
                ||!(world.getEntity(buyerId) instanceof VillagerEntity buyer)||!availableResident(buyer)
                ||!(world.getEntity(e.operatorId()) instanceof VillagerEntity operator)||!availableResident(operator)
                ||idle&&(!buyer.getNavigation().isIdle()||EmeraldEnterpriseProduction.busy(world,buyerId))||!visible(operator,buyer))
            throw new IllegalArgumentException("economy-enterprise-buyer-unavailable");
        if(EmeraldAccountService.countEmeralds(EmeraldAccountService.paymentInventory(world,wallet)).emeraldCount()<1)
            throw new IllegalStateException("economy-enterprise-buyer-no-cash");
        return new Buyer(wallet,buyer);
    }
    private static boolean availableResident(VillagerEntity resident) {
        return resident.isAlive()&&!resident.isRemoved()&&!resident.isBaby()&&!resident.isAiDisabled()
                &&!resident.isSleeping()&&!resident.hasCustomer()
                &&resident.getWorld() instanceof ServerWorld world&&!EmeraldLaborService.actorUnavailableForPrivateConversation(world,resident.getUuid());
    }
    private static List<Buyer> visibleBuyers(ServerWorld world,EmeraldEnterpriseState.Enterprise e,VillagerEntity operator) {
        var registry=EmeraldAccountRegistryState.lookup(world);var buyers=new ArrayList<Buyer>();
        if(registry==null||!registry.writable())return buyers;
        for(var a:registry.forCity(e.cityId())) {
            if(a.kind()!=Kind.PERSONAL || a.ownerId().equals(operator.getUuid()) || a.ownerId().equals(e.ownerId()))continue;
            if(!(world.getEntity(a.ownerId()) instanceof VillagerEntity resident) || !resident.isAlive() || resident.isBaby()
                    || EmeraldLaborService.actorUnavailableForPrivateConversation(world,resident.getUuid()) || !resident.getNavigation().isIdle() || !visible(operator,resident))continue;
            try {EmeraldAccountService.paymentInventory(world,a);buyers.add(new Buyer(a,resident));}
            catch(RuntimeException unavailable) {continue;}
            if(buyers.size()==2)break;
        }
        return List.copyOf(buyers);
    }
    /** Public identity/distance only. Never exposes prospective buyers' private inventories or balances. */
    public static List<Map<String,Object>> opportunities(ServerWorld world,EmeraldEnterpriseState.Enterprise e) {
        thread(world);if(!(world.getEntity(e.operatorId()) instanceof VillagerEntity operator))return List.of();
        var result=new ArrayList<Map<String,Object>>();var buyers=visibleBuyers(world,e,operator);
        for(int i=0;i<buyers.size();i++) {
            var resident=buyers.get(i).resident();
            result.add(Map.of("label","buyer_"+(i+1),"residentId",resident.getUuid().toString(),"profession",resident.getVillagerData().getProfession().toString(),
                    "nearMarket",resident.getPos().squaredDistanceTo(Vec3d.ofCenter(e.barrel()))<=16,"privateResources","unknown"));
        }
        return List.copyOf(result);
    }
    static boolean canCompleteOffer(List<Map<String,Object>> buyers,int requestsAfterManage) {
        return buyers.stream().anyMatch(b->requestsAfterManage>=(Boolean.TRUE.equals(b.get("nearMarket"))?3:4));
    }
    /** Administrator Java route verification only; it never asks a model or starts a purchase. */
    public static Map<String,Object> navigationProbe(ServerWorld world,UUID enterpriseId,UUID buyerId) {
        thread(world);var service=get(world.getServer());
        if(service.pending!=null)throw new IllegalStateException("economy-enterprise-market-busy");
        var state=EmeraldEnterpriseState.lookup(world);var e=state==null?null:state.get(enterpriseId);
        if(e==null)throw new IllegalArgumentException("economy-enterprise-not-found");
        EmeraldEnterpriseState.authorize(world,e,e.operatorId());
        var registry=EmeraldAccountRegistryState.lookup(world);var wallet=registry.personal(buyerId);var account=registry.enterprise(enterpriseId);
        if(wallet==null||account==null||!wallet.cityId().equals(e.cityId())||buyerId.equals(e.operatorId())
                ||!(world.getEntity(buyerId) instanceof VillagerEntity buyer)||!(world.getEntity(e.operatorId()) instanceof VillagerEntity operator)
                ||!visible(operator,buyer))throw new IllegalArgumentException("economy-enterprise-buyer-unavailable");
        var n=new Negotiation(e,operator,account,List.of(new Buyer(wallet,buyer)),EmeraldAccountService.paymentInventory(world,account),world.getTime());
        n.buyer=n.buyers.getFirst();n.walletBefore=image(EmeraldAccountService.paymentInventory(world,wallet));n.navigationProbe=true;n.stage=Stage.APPROACH;
        service.pending=n;
        service.event(world,Map.of("stage","navigation-probe","buyer",buyerId.toString(),"decisionProvider","admin-test","economicAcceptance",false));
        if(!((VillagerDebugAccess)buyer).jev$assignEnterprisePurchase(n.token,e.id(),e.operatorId(),e.version(),e.barrel())) {
            if(service.pending==n)service.fail(world,new IllegalStateException("economy-enterprise-purchase-navigation-unavailable"));
            throw new IllegalStateException("economy-enterprise-purchase-navigation-unavailable");
        }
        return Map.of("status","assigned","token",n.token.toString(),"decisionProvider","admin-test","economicAcceptance",false);
    }
    /** Called only after this operator's real APPROACH choice; arrival authorizes no asset transfer. */
    public static Map<String,Object> operatorApproach(ServerWorld world,UUID enterpriseId,UUID operatorId) {
        thread(world);var service=get(world.getServer());
        if(EmeraldLaborService.actorUnavailableForPrivateConversation(world,operatorId))throw new IllegalStateException("economy-enterprise-actor-public-busy");
        if(service.pending!=null)throw new IllegalStateException("economy-enterprise-market-busy");
        var state=EmeraldEnterpriseState.lookup(world);var e=state==null?null:state.get(enterpriseId);
        if(e==null)throw new IllegalArgumentException("economy-enterprise-not-found");
        EmeraldEnterpriseState.authorize(world,e,operatorId);
        var registry=EmeraldAccountRegistryState.lookup(world);
        var wallet=registry==null?null:registry.personal(operatorId);var account=registry==null?null:registry.enterprise(enterpriseId);
        if(wallet==null||account==null||wallet.kind()!=Kind.PERSONAL||!wallet.cityId().equals(e.cityId())
                ||!(world.getEntity(operatorId) instanceof VillagerEntity operator))
            throw new IllegalArgumentException("economy-enterprise-operator-unavailable");
        var debug=(VillagerDebugAccess)operator;
        if(!debug.jev$canEnterprisePurchase(e.id(),operatorId,e.version(),e.barrel()))
            throw new IllegalStateException("economy-enterprise-operator-route-unavailable");
        var n=new Negotiation(e,operator,account,List.of(new Buyer(wallet,operator)),
                EmeraldAccountService.paymentInventory(world,account),world.getTime());
        n.buyer=n.buyers.getFirst();n.walletBefore=image(EmeraldAccountService.paymentInventory(world,wallet));
        n.operatorApproach=true;n.stage=Stage.APPROACH;service.pending=n;service.error="none";
        service.event(world,Map.of("stage","operator-approach","enterprise",e.id().toString(),"actor",operatorId.toString(),
                "decisionProvider","jev-authorized","economicReceipt",false));
        if(!debug.jev$assignEnterprisePurchase(n.token,e.id(),operatorId,e.version(),e.barrel())) {
            if(service.pending==n)service.fail(world,new IllegalStateException("economy-enterprise-operator-route-unavailable"));
            throw new IllegalStateException("economy-enterprise-operator-route-unavailable");
        }
        return Map.of("status","assigned","token",n.token.toString(),"decisionProvider","jev-authorized","economicReceipt",false);
    }
    public static void tick(MinecraftServer server) {
        if(!server.getTickManager().shouldTick())return;
        var service=SERVICES.get(server);if(service==null||service.pending==null)return;
        var world=server.getOverworld();
        try {service.advance(world);}catch(RuntimeException failure){service.fail(world,failure);}
    }
    private void validate(ServerWorld world,Negotiation n) {
        var state=EmeraldEnterpriseState.lookup(world);var current=state==null?null:state.get(n.enterprise.id());
        if(current==null || current.version()!=n.enterprise.version()
                || world.getTime()<n.openedTick || world.getTime()-n.openedTick>LIFETIME_TICKS
                || System.nanoTime()-n.openedNanos>LIFETIME_NANOS)
            throw new IllegalStateException("economy-enterprise-quote-expired");
        EmeraldEnterpriseState.authorize(world,current,n.operator.getUuid());
        if(EmeraldLaborService.actorUnavailableForPrivateConversation(world,n.operator.getUuid())
                ||n.buyer!=null&&EmeraldLaborService.actorUnavailableForPrivateConversation(world,n.buyer.resident().getUuid())
                ||n.buyerRequestedQuote&&EmeraldLaborService.actorUnavailableForPrivateConversation(world,n.buyers.getFirst().resident().getUuid()))
            throw new IllegalStateException("economy-enterprise-actor-public-busy");
        if(n.buyerRequestedQuote) {
            var requester=n.buyers.getFirst();var checked=inquiryBuyer(world,current,requester.account().ownerId(),false);
            if(!checked.equals(requester)||n.stage==Stage.LOT&&!same(EmeraldAccountService.paymentInventory(world,checked.account()),n.walletBefore))
                throw new IllegalStateException("economy-enterprise-buyer-changed");
        }
        if(world.getEntity(n.operator.getUuid())!=n.operator || !same(EmeraldAccountService.paymentInventory(world,n.account),n.stockBefore))
            throw new IllegalStateException("economy-enterprise-stock-changed");
        if(n.carrots>EmeraldEnterpriseService.availableFood(world,n.enterprise.id(),EmeraldAccountService.paymentInventory(world,n.account)))
            throw new IllegalStateException("economy-enterprise-insufficient-unreserved-food");
        if(n.buyer!=null && (world.getEntity(n.buyer.account().ownerId())!=n.buyer.resident()
                || !n.buyer.resident().isAlive() || !n.operatorApproach&&!visible(n.operator,n.buyer.resident())
                || !same(EmeraldAccountService.paymentInventory(world,n.buyer.account()),n.walletBefore)))
            throw new IllegalStateException("economy-enterprise-buyer-changed");
        if(n.buyer!=null && n.stage!=Stage.PRICE && n.stage!=Stage.TRAVEL && n.stage!=Stage.APPROACH && !nearby(n))
            throw new IllegalStateException("economy-endpoints-too-far");
    }
    private void advance(ServerWorld world) {
        var n=pending;validate(world,n);
        if(n.stage==Stage.APPROACH)return;
        if(n.stage==Stage.LOT){
            if(n.lotRequest==null){submit(world,n);return;}
            if(!n.lotRequest.answer().isDone())return;
            if(!answerCurrent(n.requestTick,world.getTime(),n.lotRequest.started(),System.nanoTime()))
                throw new IllegalStateException("economy-enterprise-answer-expired");
            var decision=n.lotRequest.answer().join();var lot=approvedLot(decision,n.choices);
            recordLot(world,n,decision);n.lotRequest=null;
            if(lot==null){n.memory.answer(world.getTime(),"LOT","WAIT");waits++;end(world,n,"wait");return;}
            var selected=n.buyers.get(lot.buyerIndex());
            if(EmeraldLaborService.actorUnavailableForPrivateConversation(world,selected.resident().getUuid()))throw new IllegalStateException("economy-enterprise-actor-public-busy");
            n.carrots=lot.carrots();n.buyer=selected;
            n.walletBefore=image(EmeraldAccountService.paymentInventory(world,n.buyer.account()));
            n.memory.answer(world.getTime(),"LOT","LOT_"+(lot.buyerIndex()+1)+"_"+lot.carrots());
            n.memory.chosenBuyer(n.buyer.account().ownerId());n.stage=Stage.PRICE;remember(world,n);return;
        }
        if(n.stage==Stage.PRICE){
            if(n.priceRequest==null){submit(world,n);return;}
            if(!n.priceRequest.answer().isDone())return;
            if(!answerCurrent(n.requestTick,world.getTime(),n.priceRequest.started(),System.nanoTime()))
                throw new IllegalStateException("economy-enterprise-answer-expired");
            var decision=n.priceRequest.answer().join();
            int price=approvedPrice(decision,n.choices);
            recordPrice(world,n,decision);n.priceRequest=null;
            if(price==0){n.memory.answer(world.getTime(),"PRICE","WAIT");waits++;end(world,n,"wait");return;}
            n.price=price;n.askingCarrots=n.carrots;n.askingPrice=price;
            n.memory.answer(world.getTime(),"PRICE","PRICE_"+price);n.memory.posted(n.carrots,price);
            n.stage=nearby(n)?Stage.BUY:Stage.TRAVEL;remember(world,n);return;
        }
        if(n.request==null) {submit(world,n);return;}
        if(!n.request.answer().isDone())return;
        if(!answerCurrent(n.requestTick,world.getTime(),n.request.started(),System.nanoTime()))
            throw new IllegalStateException("economy-enterprise-answer-expired");
        var answer=n.request.answer().join();
        if(!n.choices.containsKey(answer.choice()))throw new IllegalArgumentException("economy-unoffered-choice");
        record(world,n,answer);n.request=null;
        var choice=answer.choice();
        n.memory.answer(world.getTime(),n.stage.name(),choice);
        if(choice.equals("WAIT") || choice.equals("DECLINE")) {
            if(choice.equals("WAIT"))waits++;else declines++;
            String response=n.stage==Stage.SELL_COUNTER?"SELLER_"+choice:n.stage==Stage.TRAVEL?"TRAVEL_"+choice:choice;
            feedback(world,n,response);end(world,n,choice.toLowerCase(Locale.ROOT));return;
        }
        switch(n.stage) {
            case TRAVEL -> {
                if(!choice.equals("APPROACH"))throw new IllegalArgumentException("economy-unoffered-choice");
                n.stage=Stage.APPROACH;
                if(!((VillagerDebugAccess)n.buyer.resident()).jev$assignEnterprisePurchase(n.token,n.enterprise.id(),
                        n.operator.getUuid(),n.enterprise.version(),n.enterprise.barrel()))
                    throw new IllegalStateException("economy-enterprise-purchase-navigation-unavailable");
            }
            case BUY -> {
                if(choice.equals("COUNTER")){n.memory.counter(n.carrots,null);n.stage=Stage.BID;remember(world,n);return;}
                if(choice.equals("COUNTER_QUANTITY")){n.memory.counter(null,null);n.smaller=true;n.stage=Stage.BID_LOT;remember(world,n);return;}
                settle(world,n);
            }
            case BID_LOT -> {n.carrots=Integer.parseInt(choice.substring(8));n.memory.counter(n.carrots,null);n.stage=Stage.BID;}
            case BID -> {n.price=Integer.parseInt(choice.substring(4));n.memory.counter(n.carrots,n.price);feedback(world,n,"COUNTER");n.stage=Stage.SELL_COUNTER;}
            case SELL_COUNTER -> settle(world,n);
            default -> throw new IllegalStateException("economy-enterprise-market-invalid-stage");
        }
        if(pending==n)remember(world,n);
    }
    private void submit(ServerWorld world,Negotiation n) {
        if(n.quoteRequestProbe)return;
        if(world.getServer().getTickManager().isSprinting() || !EmeraldDecisionService.available(world))return;
        var stock=EmeraldAccountService.paymentInventory(world,n.account);String instruction;
        var obs=sellerStage(n.stage)?sellerObservation(world,n):buyerObservation(world,n);
        var choices=new LinkedHashMap<String,String>();
        int remaining=EmeraldDecisionService.remaining(world);
        switch(n.stage) {
            case LOT -> {
                for(var candidate:n.buyers)if(EmeraldLaborService.actorUnavailableForPrivateConversation(world,candidate.resident().getUuid()))
                    throw new IllegalStateException("economy-enterprise-candidate-public-busy");
                if(remaining<3)throw new IllegalStateException("economy-enterprise-incomplete-request-budget");
                choices.putAll(lotChoices(ResidentFoodState.carrots(stock),
                        EmeraldEnterpriseService.availableFood(world,n.enterprise.id(),stock),buyerDistances(n),remaining));
                if(choices.isEmpty())throw new IllegalStateException("economy-enterprise-incomplete-request-budget");
                obs.put("visibleBuyers",visibleBuyerFacts(n));
                instruction=n.buyerRequestedQuote?INQUIRY_LOT_INSTRUCTIONS:LOT_INSTRUCTIONS;
                n.choices=Collections.unmodifiableMap(choices);
                n.lotRequest=EmeraldDecisionService.requestLot(world,marketObservation(obs),n.choices,instruction);
                if(n.lotRequest!=null)n.requestTick=world.getTime();
                return;
            }
            case PRICE -> {
                if(remaining<(nearby(n)?2:3))throw new IllegalStateException("economy-enterprise-incomplete-request-budget");
                choices.putAll(priceChoices(n.carrots));obs.put("batchCarrots",n.carrots);
                n.choices=Collections.unmodifiableMap(choices);
                n.priceRequest=EmeraldDecisionService.requestPrice(world,marketObservation(obs),n.choices,PRICE_INSTRUCTIONS);
                if(n.priceRequest!=null)n.requestTick=world.getTime();
                return;
            }
            case TRAVEL -> {
                if(remaining<2)throw new IllegalStateException("economy-enterprise-incomplete-request-budget");
                boolean reachable=((VillagerDebugAccess)n.buyer.resident()).jev$canEnterprisePurchase(n.enterprise.id(),n.operator.getUuid(),n.enterprise.version(),n.enterprise.barrel());
                var wallet=EmeraldAccountService.paymentInventory(world,n.buyer.account());
                if(reachable && (executable(wallet,stock,n.carrots,n.price) || !EmeraldMarketService.counterPriceChoices(wallet,stock,n.carrots,n.price,false).isEmpty()))
                    choices.put("APPROACH","Walk to this private farm's market; then independently buy, counter or refuse on arrival. No payment now.");
                choices.put("DECLINE","Refuse the market visit; keep your own money and food.");
                instruction=TRAVEL_INSTRUCTIONS;
            }
            case BUY -> {
                var options=EmeraldMarketService.buyerOptions(EmeraldAccountService.paymentInventory(world,n.buyer.account()),stock,n.carrots,n.price,remaining);
                choices.putAll(options.choices());n.bids=options.bids();n.lots=options.smallerLots();
                instruction=BUY_INSTRUCTIONS;
            }
            case BID_LOT -> {choices.putAll(n.lots);instruction=BID_LOT_INSTRUCTIONS;}
            case BID -> {
                n.bids=EmeraldMarketService.counterPriceChoices(EmeraldAccountService.paymentInventory(world,n.buyer.account()),stock,n.carrots,n.askingPrice,n.smaller);
                choices.putAll(n.bids);instruction=BID_INSTRUCTIONS;
            }
            case SELL_COUNTER -> {
                choices.put("ACCEPT","Sell "+n.carrots+" enterprise carrots for "+n.price+" total Emeralds.");
                choices.put("DECLINE","Refuse; keep enterprise assets.");
                instruction=COUNTER_INSTRUCTIONS;
            }
            default -> throw new IllegalStateException("economy-enterprise-market-invalid-stage");
        }
        choices.putIfAbsent("WAIT","Cancel this negotiation without moving money or food.");
        n.choices=Collections.unmodifiableMap(choices);
        n.request=EmeraldDecisionService.request(world,marketObservation(obs),n.choices,instruction);
        if(n.request!=null)n.requestTick=world.getTime();
    }
    private static boolean sellerStage(Stage stage) {return stage==Stage.LOT||stage==Stage.PRICE||stage==Stage.SELL_COUNTER;}
    private static LinkedHashMap<String,Object> sellerObservation(ServerWorld world,Negotiation n) {
        var stock=EmeraldAccountService.paymentInventory(world,n.account);var obs=base(world,n,"enterprise-seller");
        obs.putAll(EmeraldEnterpriseService.operatorMarketContext(world,n.enterprise));
        obs.put("enterpriseEmeralds",EmeraldAccountService.countEmeralds(stock).emeraldCount());
        obs.put("enterpriseCarrots",ResidentFoodState.carrots(stock));
        obs.put("availableCompanyCarrots",EmeraldEnterpriseService.availableFood(world,n.enterprise.id(),stock));
        var business=EmeraldEnterpriseState.lookup(world).stats(n.enterprise.id());
        obs.put("cashOperatingSales",business.sales());obs.put("cashOperatingWages",business.wages());
        obs.put("cashOperatingPurchases",business.purchases());
        obs.put("capitalIsNotSales",true);
        obs.put("enterpriseInventoryValueEmeralds","unknown until actual sale; seed has physical cost");
        if(n.buyerRequestedQuote)obs.put("buyerRequest",Map.of("buyer","buyer_1","expressedChoice","ASK_QUOTE","purchaseAccepted",false));
        return obs;
    }
    private static List<Map<String,String>> visibleBuyerFacts(Negotiation n){
        return n.buyers.stream().map(b->Map.of("label","buyer_"+(n.buyers.indexOf(b)+1),"residentId",b.resident().getUuid().toString(),
                "profession",b.resident().getVillagerData().getProfession().toString(),"privateResources","unknown")).toList();
    }
    /** Lossless row encoding keeps all history and candidates within the existing transport bound. */
    static Map<String,Object> marketObservation(Map<String,Object> facts){
        if("independent-buyer".equals(facts.get("role"))&&List.of("goal","ownNeeds","ownFoodHistory","ownMealClock","actualBusiness","recentOwnActions",
                "enterpriseEmeralds","enterpriseCarrots","availableCompanyCarrots","cashOperatingSales","cashOperatingWages",
                "cashOperatingPurchases","reservedWages","employmentEnabled","currentCashUses","ownProductionAvailability","ownYieldSeedAvailability","readyYieldWorkerVisible","workMethod","seedSource")
                .stream().anyMatch(facts::containsKey))throw new IllegalArgumentException("enterprise-market-private-context-role");
        if("enterprise-seller".equals(facts.get("role"))&&(facts.containsKey("buyerFood")||facts.containsKey("ownCashFlow")))
            throw new IllegalArgumentException("enterprise-market-buyer-food-role");
        if("independent-buyer".equals(facts.get("role"))&&facts.containsKey("ownCashFlow")
                &&(!(facts.get("ownCashFlow") instanceof Map<?,?> flow)
                    ||!(facts.get("buyerFood") instanceof Map<?,?> food)
                    ||!(flow.get("subjectResidentId") instanceof String subject)
                    ||!subject.equals(food.get("subjectResidentId"))))
            throw new IllegalArgumentException("enterprise-market-cash-flow-subject");
        var out=new LinkedHashMap<String,Object>(facts);
        for(var name:List.of("recentTrades","publicResponses","recentOwnActions","recentOwnPurchases"))
            if(out.get(name) instanceof List<?> history&&!history.isEmpty())out.put(name,EmeraldEnterpriseService.historyTable(history));
        return Collections.unmodifiableMap(out);
    }
    private static LinkedHashMap<String,Object> buyerObservation(ServerWorld world,Negotiation n) {
        var wallet=EmeraldAccountService.paymentInventory(world,n.buyer.account());
        var resident=n.buyer.resident();var food=((ResidentFoodAccess)resident).jev$foodState();
        var obs=base(world,n,"independent-buyer");
        int seed=resident.getVillagerData().getProfession()==VillagerProfession.FARMER?1:0;
        int cargo=EmeraldLaborState.publicCargo(world,n.enterprise.cityId(),resident.getUuid());
        obs.put("walletEmeralds",EmeraldAccountService.countEmeralds(wallet).emeraldCount());
        obs.put("privateCarrots",ResidentFoodState.carrots(wallet));obs.put("plantingReserve",seed);obs.put("protectedCargoCarrots",cargo);
        obs.put("consumableCarrots",Math.max(0,ResidentFoodState.carrots(wallet)-seed-cargo));
        obs.put("mealPending",food.pending());obs.put("carrotsPerMeal",1);
        obs.put("mealPendingMeaning","true means one own meal is already due; WAIT receives no food");
        obs.put("buyerFood",buyerFood(resident.getUuid(),ResidentFoodObservation.facts(world,n.buyer.account().cityId(),resident)));
        obs.put("distanceToMarket",Math.sqrt(resident.getPos().squaredDistanceTo(Vec3d.ofCenter(n.enterprise.barrel()))));
        var cashFlow=EmeraldPersonalCashFlow.observe(world,n.buyer.account(),resident.getUuid());obs.put("ownCashFlow",cashFlow);
        obs.put("income",cashFlow.get("income"));obs.put("expense",cashFlow.get("expense"));
        var brain=EmeraldEnterpriseBrainState.lookup(world);
        obs.put("farmId",n.enterprise.id().toString());
        obs.put("recentOwnPurchases",EmeraldEnterpriseBuyerMemory.facts(brain==null?List.of():brain.events(),resident.getUuid(),n.enterprise.id()));
        return obs;
    }
    /** The subject is the current buyer, never the operator's ownNeeds or meal clock. */
    static Map<String,Object> buyerFood(UUID subject,Map<String,Object> timing){
        return Map.of("subjectResidentId",subject.toString(),"ownFoodHistory",timing.get("ownFoodHistory"),
                "ownMealClock",timing.get("ownMealClock"));
    }
    private static LinkedHashMap<String,Object> base(ServerWorld world,Negotiation n,String role) {
        var obs=new LinkedHashMap<String,Object>();obs.put("schema","emerald-enterprise-market-v1");obs.put("role",role);
        obs.put("phase",n.stage.name());
        boolean batchPending=n.stage==Stage.LOT||n.stage==Stage.BID_LOT;
        boolean pricePending=n.stage==Stage.LOT||n.stage==Stage.PRICE||n.stage==Stage.BID_LOT||n.stage==Stage.BID;
        obs.putAll(quoteFacts(batchPending?0:n.carrots,pricePending?0:n.price,n.askingCarrots,n.askingPrice));
        var market=EmeraldEconomyState.lookup(world);
        obs.put("recentTrades",market==null?List.of():market.marketHistory(n.enterprise.cityId()));
        obs.put("publicResponses",market==null?List.of():market.marketFeedback(n.enterprise.cityId()));
        obs.put("futureIncomeForecast","unknown");return obs;
    }
    /** Unselected terms are unknown, never a zero-price sale. Original posted terms survive a counter. */
    static Map<String,Object> quoteFacts(int carrots,int price,int originalCarrots,int originalPrice) {
        var result=new LinkedHashMap<String,Object>();
        result.put("batchCarrots",carrots>0?carrots:null);result.put("totalEmeralds",price>0?price:null);
        result.put("originalCarrots",originalCarrots>0?originalCarrots:null);result.put("originalPrice",originalPrice>0?originalPrice:null);
        return Collections.unmodifiableMap(result);
    }
    static Map<String,String> lotChoices(int stock,int buyers) {
        return lotChoices(stock,Collections.nCopies(Math.max(0,Math.min(2,buyers)),true),3);
    }
    static Map<String,String> priceChoices(int carrots){
        var choices=new LinkedHashMap<String,String>();
        EmeraldMarketService.priceChoices(carrots).keySet().forEach(key->choices.put(key,key.substring(6)));
        return Collections.unmodifiableMap(choices);
    }
    /** Reserve enough remaining choices for LOT, PRICE, and BUY plus a remote TRAVEL choice. */
    static Map<String,String> lotChoices(int stock,List<Boolean> nearbyBuyers,int remaining) {
        return lotChoices(stock,stock,nearbyBuyers,remaining);
    }
    private static Map<String,String> lotChoices(int stock,int available,List<Boolean> nearbyBuyers,int remaining) {
        var choices=new LinkedHashMap<String,String>();
        for(int buyer=1;buyer<=Math.min(2,nearbyBuyers.size());buyer++) {
            if(remaining<(nearbyBuyers.get(buyer-1)?3:4))continue;
            for(int quantity=1;quantity<=Math.min(64,Math.min(stock,available));quantity++)
                choices.put("LOT_"+buyer+"_"+quantity,"buyer_"+buyer+": "+quantity);
        }
        return Collections.unmodifiableMap(choices);
    }
    static boolean answerCurrent(long submittedTick,long nowTick,long startedNanos,long nowNanos) {
        long elapsed=nowNanos-startedNanos;
        return submittedTick>=0&&nowTick>=submittedTick&&nowTick-submittedTick<=40&&elapsed>=0&&elapsed<=TimeUnit.SECONDS.toNanos(2);
    }
    private static List<Boolean> buyerDistances(Negotiation n) {
        return n.buyers.stream().map(b->b.resident().getPos().squaredDistanceTo(Vec3d.ofCenter(n.enterprise.barrel()))<=16).toList();
    }
    private void settle(ServerWorld world,Negotiation n) {
        var result=EmeraldEnterpriseTradeService.trade(world,n.enterprise.id(),n.operator.getUuid(),n.enterprise.version(),
                n.buyer.account().ownerId(),n.carrots,n.price,n.id,world.getTime());
        n.memory.transferred((String)result.get("status"),((Number)result.get("movedCarrots")).intValue(),((Number)result.get("movedEmeralds")).intValue());
        event(world,Map.of("stage","settled","negotiation",n.id.toString(),"enterprise",n.enterprise.id().toString(),
                "operator",n.operator.getUuid().toString(),"buyer",n.buyer.account().ownerId().toString(),"result",result));
        settled++;feedback(world,n,n.stage==Stage.SELL_COUNTER?"SELLER_ACCEPT":"ACCEPT");end(world,n,"duplicate".equals(result.get("status"))?"duplicate":"settled");
    }
    private static void feedback(ServerWorld world,Negotiation n,String response) {
        if(n.carrots>0&&n.price>0)EmeraldEconomyState.get(world).recordFeedback(n.enterprise.cityId(),world.getTime(),n.carrots,n.price,response);
    }
    /** Conditional price grants no permission. Zero means a genuine WAIT, never a default price. */
    static int approvedPrice(JevBusinessDecision decision,Map<String,String> prices){
        if(decision.action().choice().equals("WAIT"))return 0;
        if(!decision.action().choice().equals("PROCEED"))throw new IllegalArgumentException("economy-unoffered-choice");
        var conditional=decision.quantities().get("PROCEED");
        if(conditional==null||!prices.containsKey(conditional.choice()))throw new IllegalArgumentException("economy-unoffered-price");
        String key=conditional.choice();
        if(!key.startsWith("PRICE_"))throw new IllegalArgumentException("economy-unoffered-price");
        int price=Integer.parseInt(key.substring(6));
        if(price<1||price>128||!key.equals("PRICE_"+price))throw new IllegalArgumentException("economy-unoffered-price");
        return price;
    }
    record LotSelection(int buyerIndex,int carrots) { }
    /** Conditional buyer/batch alone grants no permission. Null is an actual WAIT, never a default lot. */
    static LotSelection approvedLot(JevBusinessDecision decision,Map<String,String> lots){
        if(decision.action().choice().equals("WAIT"))return null;
        if(!decision.action().choice().equals("PROCEED"))throw new IllegalArgumentException("economy-unoffered-choice");
        var conditional=decision.quantities().get("PROCEED");
        if(conditional==null||!lots.containsKey(conditional.choice()))throw new IllegalArgumentException("economy-unoffered-lot");
        String key=conditional.choice();var parts=key.split("_",-1);
        if(parts.length!=3||!parts[0].equals("LOT"))throw new IllegalArgumentException("economy-unoffered-lot");
        int buyer,carrots;
        try{buyer=Integer.parseInt(parts[1]);carrots=Integer.parseInt(parts[2]);}
        catch(NumberFormatException invalid){throw new IllegalArgumentException("economy-unoffered-lot");}
        if(buyer<1||buyer>2||carrots<1||carrots>64||!key.equals("LOT_"+buyer+"_"+carrots))
            throw new IllegalArgumentException("economy-unoffered-lot");
        return new LotSelection(buyer-1,carrots);
    }
    private void recordLot(ServerWorld world,Negotiation n,JevBusinessDecision decision){
        recordPermissionAnswer(world,n,"LOT_PERMISSION",decision.action(),false,n.lotRequest.id());
        recordPermissionAnswer(world,n,"LOT_CONDITIONAL",decision.quantities().get("PROCEED"),true,n.lotRequest.id());
    }
    private void recordPrice(ServerWorld world,Negotiation n,JevBusinessDecision decision){
        recordPermissionAnswer(world,n,"PRICE_PERMISSION",decision.action(),false,n.priceRequest.id());
        recordPermissionAnswer(world,n,"PRICE_CONDITIONAL",decision.quantities().get("PROCEED"),true,n.priceRequest.id());
    }
    private void recordPermissionAnswer(ServerWorld world,Negotiation n,String phase,JevChoiceAnswer answer,boolean conditional,UUID requestId){
        var detail=new LinkedHashMap<String,Object>();
        detail.put("stage","answer");detail.put("phase",phase);detail.put("negotiation",n.id.toString());
        detail.put("actor",n.operator.getUuid().toString());detail.put("choice",answer.choice());detail.put("model",answer.model());
        detail.put("confidence",answer.confidence());detail.put("probabilities",answer.probabilities());
        detail.put("conditional",conditional);detail.put("sharedRequestUsage",true);detail.put("requestId",requestId.toString());
        detail.put("inputTokens",answer.inputTokens());detail.put("outputTokens",answer.outputTokens());event(world,detail);
    }
    private void record(ServerWorld world,Negotiation n,JevChoiceAnswer answer) {
        event(world,Map.of("stage","answer","phase",n.stage.name(),"negotiation",n.id.toString(),
                "actor",(sellerStage(n.stage)?n.operator.getUuid():n.buyer.account().ownerId()).toString(),
                "choice",answer.choice(),"model",answer.model(),"confidence",answer.confidence(),"probabilities",answer.probabilities()));
    }
    private void event(ServerWorld world,Map<String,Object> detail) {var value=new LinkedHashMap<>(detail);value.put("seq",++seq);value.put("tick",world.getTime());events.addLast(Collections.unmodifiableMap(value));while(events.size()>64)events.removeFirst();}
    private void end(ServerWorld world,Negotiation n,String result) {
        if(n.memory!=null){n.memory.ended(world.getTime(),result);remember(world,n);}
        if(pending==n)pending=null;
        if(n.request!=null)n.request.answer().cancel(true);
        if(n.priceRequest!=null)n.priceRequest.answer().cancel(true);
        if(n.lotRequest!=null)n.lotRequest.answer().cancel(true);
        if(n.buyer!=null)((VillagerDebugAccess)n.buyer.resident()).jev$cancelPurchaseApproach(n.token);
        event(world,Map.of("stage",n.operatorApproach?"operator-navigation-end":"sale-end","enterprise",n.enterprise.id().toString(),"result",result));
    }
    private static void remember(ServerWorld world,Negotiation n){
        if(n.memory!=null)EmeraldEnterpriseBuyerMemory.market(EmeraldEnterpriseBrainState.get(world),n.openedTick,n.enterprise.id(),n.operator.getUuid(),n.id,n.memory);
    }
    private void fail(ServerWorld world,RuntimeException failure) {
        Throwable cause=failure;while(cause instanceof CompletionException&&cause.getCause()!=null)cause=cause.getCause();
        error=cause instanceof JevFailure jev?jev.category():cause.getMessage()!=null&&cause.getMessage().startsWith("economy-")?cause.getMessage():"economy-enterprise-market-unavailable";
        rejected++;if(pending!=null)end(world,pending,error);
    }
    public static Map<String,Object> inspect(ServerWorld world) {
        thread(world);var s=SERVICES.get(world.getServer());if(s==null)return Map.of("pending",false,"events",List.of());
        var result=new LinkedHashMap<String,Object>();result.put("pending",s.pending!=null);result.put("error",s.error);
        result.put("phase",s.pending==null?"none":s.pending.stage.name());result.put("settledThisBoot",s.settled);
        result.put("operatorApproach",s.pending!=null&&s.pending.operatorApproach);
        result.put("buyerRequestedQuote",s.pending!=null&&s.pending.buyerRequestedQuote);
        result.put("quoteRequestProbe",s.pending!=null&&s.pending.quoteRequestProbe);
        result.put("declinesThisBoot",s.declines);result.put("waitsThisBoot",s.waits);result.put("rejectedThisBoot",s.rejected);
        result.put("seq",s.seq);result.put("events",List.copyOf(s.events));return result;
    }
    public static boolean purchaseActive(ServerWorld world,UUID token,UUID buyer) {
        var s=SERVICES.get(world.getServer());var n=s==null?null:s.pending;
        return n!=null&&n.buyer!=null&&n.stage==Stage.APPROACH&&n.token.equals(token)&&n.buyer.account().ownerId().equals(buyer);
    }
    public static boolean interactionActive(ServerWorld world,UUID token,UUID buyer) {
        var s=SERVICES.get(world.getServer());var n=s==null?null:s.pending;
        return n!=null&&n.buyer!=null&&n.token.equals(token)&&n.buyer.account().ownerId().equals(buyer)
                && (n.stage==Stage.BUY||n.stage==Stage.BID_LOT||n.stage==Stage.BID||n.stage==Stage.SELL_COUNTER);
    }
    public static void purchaseFinished(ServerWorld world,UUID token,UUID buyer,String result,String diagnostic,long elapsed) {
        thread(world);if(!purchaseActive(world,token,buyer))return;var s=SERVICES.get(world.getServer());var n=s.pending;
        s.event(world,Map.of("stage",n.operatorApproach?"operator-navigation":"purchase-navigation","buyer",buyer.toString(),
                "result",result,"diagnostic",diagnostic,"elapsedTicks",elapsed,"economicReceipt",false));
        if(result.equals("arrived")){
            if(n.operatorApproach)s.end(world,n,"operator-arrived");
            else if(n.navigationProbe)s.end(world,n,"admin-navigation-arrived");else n.stage=Stage.BUY;
            return;
        }
        s.fail(world,new IllegalStateException("economy-enterprise-purchase-"+diagnostic));
    }
    public static void interactionFinished(ServerWorld world,UUID token,UUID buyer,String result,String diagnostic,long elapsed) {
        thread(world);if(!interactionActive(world,token,buyer))return;
        SERVICES.get(world.getServer()).fail(world,new IllegalStateException("economy-enterprise-interaction-"+diagnostic));
    }
    public static void stopping(MinecraftServer server) {
        var s=SERVICES.remove(server);if(s!=null&&s.pending!=null)s.end(server.getOverworld(),s.pending,"server-stopping");
    }
    private static boolean nearby(Negotiation n) {return n.buyer.resident().getPos().squaredDistanceTo(Vec3d.ofCenter(n.enterprise.barrel()))<=16;}
    private static boolean visible(VillagerEntity operator,VillagerEntity buyer) {return operator.squaredDistanceTo(buyer)<=24*24&&operator.canSee(buyer)&&buyer.canSee(operator);}
    private static List<ItemStack> image(Inventory inventory) {var result=new ArrayList<ItemStack>();for(int slot=0;slot<inventory.size();slot++)result.add(inventory.getStack(slot).copy());return List.copyOf(result);}
    private static boolean same(Inventory inventory,List<ItemStack> before) {if(before==null||inventory.size()!=before.size())return false;for(int slot=0;slot<inventory.size();slot++)if(!ItemStack.areEqual(inventory.getStack(slot),before.get(slot)))return false;return true;}
    static boolean executable(Inventory wallet,Inventory stock,int carrots,int price) {return EmeraldInventoryTrade.trade(copy(wallet),copy(stock),carrots,price).traded();}
    private static SimpleInventory copy(Inventory inventory) {var copy=new SimpleInventory(inventory.size());for(int slot=0;slot<inventory.size();slot++)copy.setStack(slot,inventory.getStack(slot).copy());return copy;}
}
