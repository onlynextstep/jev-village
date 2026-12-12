package dev.zyzy.jev.city.economy;

import dev.zyzy.jev.city.CityRegistryState;
import dev.zyzy.jev.city.ResidentFoodAccess;
import dev.zyzy.jev.city.ResidentFoodState;
import dev.zyzy.jev.network.JevChoiceAnswer;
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
import static dev.zyzy.jev.city.economy.EmeraldAccountRegistryState.*;

/** Nearby residents negotiate real carrot batches. All entity access and settlement run on the server thread. */
public final class EmeraldMarketService {
    private static final Map<MinecraftServer,EmeraldMarketService> SERVICES=new IdentityHashMap<>();
    private static final long THINK_TICKS=1200;
    private static final long QUOTE_TICKS=300;
    private static final long QUOTE_NANOS=TimeUnit.SECONDS.toNanos(15);
    private static final String SELL_INSTRUCTIONS="You are this villager at a local market. Decide OFFER if you want to sell some of your own carrots to a visible nearby resident, or WAIT. "
            +"Consider your own meals, food reserves and earning Emeralds for future purchases. Other villagers' private resources are unknown. "
            +"There is no mandated sale or reserve ratio. If you choose OFFER, you will next select the buyer, batch size and price; the buyer may refuse.";
    private static final String LOT_INSTRUCTIONS="Having chosen to offer your carrots, select the visible buyer and exact batch quantity for that offer. Consider your own meals, reserves and earning Emeralds for future purchases. "
            +"All option quantities are carrots: sell is the offered batch, keep is your remaining private food. Other villagers' private money and food are unknown. There is no required sale, reserve ratio or recommended quantity.";
    private static final String PRICE_INSTRUCTIONS="You are the seller of the selected carrot batch. Choose its total price in real integer Emeralds. "
            +"Consider your inventory, needs, observed trades and actual buyer responses to recent offers. A declined offer is public feedback, not knowledge of the buyer's wallet. "
            +"Quantity does not imply a currency conversion. Integer payment applies to the whole batch; per-carrot value can be below one Emerald. "
            +"An unaccepted offer earns nothing and transfers nothing. Assess the chance of refusal using actual public responses; their cause remains unknown. "
            +"No fixed price is provided. You may retain or revise your quote; the buyer may refuse.";
    private static final String BUY_INSTRUCTIONS="You are this buyer. Decide whether to ACCEPT this seller's exact carrot batch and total Emerald price, COUNTER with a lower price for that batch, COUNTER_QUANTITY to propose a smaller batch and its total price, DECLINE or WAIT. "
            +"Consider your own meals, food, wallet, uncertainty and observed market history. Bought carrots can satisfy normal daily meals. "
            +"COUNTER keeps the quantity and selects a lower affordable total. COUNTER_QUANTITY selects a smaller quantity, then an affordable total no greater than the original ask. The seller must approve the exact new terms and may refuse. "
            +"Do not assume future free income. There is no mandated purchase or spending ratio; Java only checks whether an action is executable.";
    private static final String BID_INSTRUCTIONS="Having chosen COUNTER, choose the total integer Emerald price you offer for this exact carrot batch. "
            +"Use your own needs, wallet and observed quotes. All options are executable lower bids, not recommended prices. The seller may accept or refuse; no payment happens before consent.";
    private static final String BID_LOT_INSTRUCTIONS="Having chosen COUNTER_QUANTITY, choose the smaller carrot quantity you want to buy from this public offer. "
            +"Use your own meals, reserves, wallet and needs. Every option has at least one executable total price, which you will select next. No quantity or spending ratio is recommended. The seller must approve and may refuse.";
    private static final String BID_QUANTITY_PRICE_INSTRUCTIONS="Choose the integer Emerald total you offer for the smaller carrot batch you just selected. "
            +"Use your own needs, wallet and observed quotes. Every option is executable and no greater than the original batch's asking total, including the same total when feasible. No proportional price is imposed. The seller must approve this exact quantity and price; no payment happens before consent.";
    private static final String COUNTER_INSTRUCTIONS="You are the seller. This buyer proposes the stated carrot quantity and total Emerald price. Compare these exact terms with your original offered quantity and asking total. "
            +"Decide ACCEPT, DECLINE or WAIT using your own food, money, needs and observed market responses. "
            +"The offer is public; the buyer's private wealth remains unknown. No sale or discount is required.";
    private enum Stage { SELL, LOT, PRICE, BUY, BID_LOT, BID, SELL_COUNTER }
    private record Actor(Account account,VillagerEntity resident,List<ItemStack> before) { }
    private static final class Negotiation {
        final UUID id=UUID.randomUUID(); final Actor seller; final List<Actor> buyers;
        final long tick,started; long requestTick; final Map<String,String> lotChoices;
        Stage stage=Stage.SELL; Actor buyer; int carrots,price,askingPrice,askingCarrots;
        boolean quantityCounter;
        Map<String,String> bids=Map.of();
        Map<String,String> smallerLots=Map.of();
        EmeraldDecisionService.Request request;
        Negotiation(Actor seller,List<Actor> buyers,long tick,Map<String,String> choices) {
            this.seller=seller;this.buyers=buyers;this.tick=tick;this.started=System.nanoTime();this.lotChoices=choices;
        }
    }
    private Negotiation pending;
    private long settled,waits,declines,rejected;
    private String error="none";
    private final LinkedHashMap<UUID,Map<String,Object>> decisions=new LinkedHashMap<>();
    private EmeraldMarketService() { }
    private static EmeraldMarketService get(MinecraftServer server) {return SERVICES.computeIfAbsent(server,ignored->new EmeraldMarketService());}
    public static boolean actorConversationBusy(ServerWorld world,UUID actor){var s=SERVICES.get(world.getServer());var n=s==null?null:s.pending;return n!=null&&(n.seller.account().ownerId().equals(actor)||n.buyer!=null&&n.buyer.account().ownerId().equals(actor));}
    private static void thread(ServerWorld world) {
        if(!world.getServer().isOnThread() || world!=world.getServer().getOverworld())
            throw new IllegalStateException("economy-overworld-server-thread-required");
    }
    public static Map<String,Object> enable(ServerWorld world,String name,boolean value) {
        thread(world);var registry=CityRegistryState.lookup(world);var city=registry==null?null:registry.find(name);
        if(city==null || !registry.writable()) throw new IllegalArgumentException("city-not-found");
        EmeraldEconomyState.get(world).enableMarket(city.id(),value);return get(world.getServer()).status(world);
    }
    public static Map<String,Object> inspect(ServerWorld world) {thread(world);return get(world.getServer()).status(world);}
    public static void tick(MinecraftServer server) {
        if(!server.getTickManager().shouldTick())return;
        var world=server.getOverworld();var state=EmeraldEconomyState.lookup(world);var service=SERVICES.get(server);
        if(service==null && state!=null && state.anyMarketEnabled()) service=get(server);
        if(service!=null) service.advance(world,state);
    }
    private void advance(ServerWorld world,EmeraldEconomyState state) {
        try {
            if(pending!=null) {pump(world,state);return;}
            if(state==null || !state.anyMarketEnabled() || !EmeraldDecisionService.available(world)) return;
            if(EmeraldDecisionService.remaining(world)<4) {error="economy-market-incomplete-request-budget";return;}
            var registry=EmeraldAccountRegistryState.lookup(world);if(registry==null || !registry.writable()) return;
            for(var account:registry.all()) {
                if(account.kind()!=Kind.PERSONAL || !state.marketEnabled(account.cityId()) || world.getTime()<state.nextMarketDecision(account.ownerId())) continue;
                Actor seller=actor(world,account);if(seller==null) continue;
                int available=ResidentFoodState.carrots(EmeraldAccountService.paymentInventory(world,account));
                if(available==0) continue;
                var buyers=new ArrayList<Actor>();
                for(var candidate:registry.all()) {
                    if(candidate.kind()!=Kind.PERSONAL || !candidate.cityId().equals(account.cityId()) || candidate.ownerId().equals(account.ownerId())) continue;
                    Actor buyer=actor(world,candidate);if(buyer!=null && nearby(seller,buyer)) buyers.add(buyer);
                    if(buyers.size()==2) break;
                }
                if(buyers.isEmpty()) continue;
                var choices=lotChoices(available,buyers.size());var negotiation=new Negotiation(seller,List.copyOf(buyers),world.getTime(),choices);
                var observation=own(world,seller,state,"seller-intent");
                observation.put("visibleBuyers",visibleBuyers(buyers));
                negotiation.request=EmeraldDecisionService.request(world,observation,intentChoices(),SELL_INSTRUCTIONS);
                if(negotiation.request==null) return;
                negotiation.requestTick=world.getTime();
                state.deferMarket(account.ownerId(),Math.addExact(world.getTime(),THINK_TICKS));
                pending=negotiation;error="none";return;
            }
        } catch(RuntimeException invalid) {fail(invalid);}
    }
    private void pump(ServerWorld world,EmeraldEconomyState state) {
        var n=pending;
        if(state==null || !state.marketEnabled(n.seller.account().cityId()) || world.getTime()<n.tick || world.getTime()-n.tick>QUOTE_TICKS
                || System.nanoTime()-n.started>QUOTE_NANOS || !unchanged(world,n.seller)
                || n.buyer!=null && (!unchanged(world,n.buyer) || !nearby(n.seller,n.buyer)))
            throw new IllegalStateException("economy-quote-changed-or-expired");
        if(n.request==null) {
            int minimum=n.stage==Stage.LOT || n.stage==Stage.BID_LOT?3:n.stage==Stage.PRICE || n.stage==Stage.BID?2:1;
            if(EmeraldDecisionService.remaining(world)<minimum) throw new IllegalStateException("economy-market-incomplete-request-budget");
            if(!EmeraldDecisionService.available(world)) return;
            if(n.stage==Stage.LOT) {
                var observation=own(world,n.seller,state,"seller-lot");observation.put("visibleBuyers",visibleBuyers(n.buyers));
                n.request=EmeraldDecisionService.request(world,observation,n.lotChoices,LOT_INSTRUCTIONS);
            } else if(n.stage==Stage.PRICE) {
                var observation=own(world,n.seller,state,"seller-price");observation.put("batchCarrots",n.carrots);
                n.request=EmeraldDecisionService.request(world,observation,priceChoices(n.carrots),PRICE_INSTRUCTIONS);
            } else if(n.stage==Stage.BID_LOT) {
                var observation=own(world,n.buyer,state,"buyer-counter-quantity");
                observation.put("offer",Map.of("originalCarrots",n.askingCarrots,"askingEmeralds",n.askingPrice));
                n.request=EmeraldDecisionService.request(world,observation,n.smallerLots,BID_LOT_INSTRUCTIONS);
            } else if(n.stage==Stage.BID) {
                var observation=own(world,n.buyer,state,"buyer-counter-price");
                observation.put("offer",Map.of("originalCarrots",n.askingCarrots,"carrots",n.carrots,"askingEmeralds",n.askingPrice));
                n.request=EmeraldDecisionService.request(world,observation,n.bids,n.quantityCounter?BID_QUANTITY_PRICE_INSTRUCTIONS:BID_INSTRUCTIONS);
            } else if(n.stage==Stage.SELL_COUNTER) {
                var observation=own(world,n.seller,state,"seller-counter-accept");
                observation.put("offer",Map.of("originalCarrots",n.askingCarrots,"carrots",n.carrots,"askingEmeralds",n.askingPrice,"bidEmeralds",n.price));
                int ownCarrots=ResidentFoodState.carrots(EmeraldAccountService.paymentInventory(world,n.seller.account()));
                var choices=Map.of("ACCEPT","Receive "+n.price+" Emeralds; sell "+n.carrots+" carrots; keep "+(ownCarrots-n.carrots)+" carrots.","DECLINE","Refuse; keep all your existing food and money.","WAIT","Wait without selling.");
                n.request=EmeraldDecisionService.request(world,observation,choices,COUNTER_INSTRUCTIONS);
            } else {
                var observation=own(world,n.buyer,state,"buyer-accept");observation.put("offer",Map.of("carrots",n.carrots,"totalEmeralds",n.price));
                var buyerInventory=EmeraldAccountService.paymentInventory(world,n.buyer.account());
                var sellerInventory=EmeraldAccountService.paymentInventory(world,n.seller.account());
                var options=buyerOptions(buyerInventory,sellerInventory,n.carrots,n.askingPrice,EmeraldDecisionService.remaining(world));
                n.bids=options.bids();n.smallerLots=options.smallerLots();
                n.request=EmeraldDecisionService.request(world,observation,options.choices(),BUY_INSTRUCTIONS);
                if(n.request!=null) state.deferMarket(n.buyer.account().ownerId(),Math.addExact(world.getTime(),THINK_TICKS));
            }
            if(n.request!=null)n.requestTick=world.getTime();
            return;
        }
        if(!n.request.answer().isDone()) return;
        if(world.getTime()<n.requestTick || world.getTime()-n.requestTick>40
                || System.nanoTime()-n.request.started()>TimeUnit.SECONDS.toNanos(2))
            throw new IllegalStateException("economy-market-answer-expired");
        var answer=n.request.answer().join();String choice=answer.choice();
        record(n,answer);
        if(choice.equals("WAIT")) {
            if(n.stage==Stage.BUY) state.recordFeedback(n.seller.account().cityId(),world.getTime(),n.carrots,n.price,"WAIT");
            else if(n.stage==Stage.SELL_COUNTER) state.recordFeedback(n.seller.account().cityId(),world.getTime(),n.carrots,n.price,"SELLER_WAIT");
            waits++;pending=null;return;
        }
        if(n.stage==Stage.SELL) {
            if(!choice.equals("OFFER")) throw new IllegalArgumentException("economy-unoffered-choice");
            n.stage=Stage.LOT;n.request=null;
        } else if(n.stage==Stage.LOT) {
            if(!n.lotChoices.containsKey(choice)) throw new IllegalArgumentException("economy-unoffered-choice");
            String[] parts=choice.split("_");int index=Integer.parseInt(parts[1])-1; n.carrots=Integer.parseInt(parts[2]);n.buyer=n.buyers.get(index);
            if(!unchanged(world,n.buyer) || !nearby(n.seller,n.buyer)) throw new IllegalStateException("economy-buyer-unavailable");
            n.stage=Stage.PRICE;n.request=null;
        } else if(n.stage==Stage.PRICE) {
            if(!priceChoices(n.carrots).containsKey(choice)) throw new IllegalArgumentException("economy-unoffered-choice");
            n.price=Integer.parseInt(choice.substring(6));n.askingPrice=n.price;n.askingCarrots=n.carrots;n.stage=Stage.BUY;n.request=null;
        } else if(n.stage==Stage.BID_LOT) {
            if(!n.smallerLots.containsKey(choice)) throw new IllegalArgumentException("economy-unoffered-choice");
            n.carrots=Integer.parseInt(choice.substring(8));
            var buyerInventory=EmeraldAccountService.paymentInventory(world,n.buyer.account());
            var sellerInventory=EmeraldAccountService.paymentInventory(world,n.seller.account());
            n.bids=counterPriceChoices(buyerInventory,sellerInventory,n.carrots,n.askingPrice,true);
            if(n.bids.isEmpty()) throw new IllegalStateException("economy-counter-batch-unavailable");
            n.stage=Stage.BID;n.request=null;
        } else if(n.stage==Stage.BID) {
            if(!n.bids.containsKey(choice)) throw new IllegalArgumentException("economy-unoffered-choice");
            n.price=Integer.parseInt(choice.substring(4));
            state.recordFeedback(n.seller.account().cityId(),world.getTime(),n.carrots,n.price,"COUNTER");
            n.stage=Stage.SELL_COUNTER;n.request=null;
        } else {
            if(n.stage==Stage.BUY && choice.equals("COUNTER_QUANTITY")) {
                if(n.smallerLots.isEmpty()) throw new IllegalArgumentException("economy-unoffered-choice");
                n.quantityCounter=true;n.stage=Stage.BID_LOT;n.request=null;return;
            }
            if(n.stage==Stage.BUY && choice.equals("COUNTER")) {
                if(n.bids.isEmpty()) throw new IllegalArgumentException("economy-unoffered-choice");
                n.stage=Stage.BID;n.request=null;return;
            }
            if(choice.equals("DECLINE")) {
                state.recordFeedback(n.seller.account().cityId(),world.getTime(),n.carrots,n.price,n.stage==Stage.BUY?"DECLINE":"SELLER_DECLINE");
                declines++;pending=null;return;
            }
            if(!choice.equals("ACCEPT")) throw new IllegalArgumentException("economy-unoffered-choice");
            var result=EmeraldTradeService.trade(world,n.buyer.account().ownerId(),n.seller.account().ownerId(),
                    n.buyer.account().accountId(),n.seller.account().accountId(),n.carrots,n.price,n.id,world.getTime());
            state.traded(n.seller.account().cityId(),world.getTime(),n.carrots,n.price);
            state.recordFeedback(n.seller.account().cityId(),world.getTime(),n.carrots,n.price,n.stage==Stage.BUY?"ACCEPT":"SELLER_ACCEPT");
            decisions.put(n.id,Map.of("stage","settled","carrots",n.carrots,"emeralds",n.price,
                    "originalCarrots",n.askingCarrots,"askingEmeralds",n.askingPrice,"result",result));
            settled++;pending=null;
        }
    }
    private static Actor actor(ServerWorld world,Account account) {
        if(EmeraldLaborService.actorUnavailableForPrivateConversation(world,account.ownerId())||!(world.getEntity(account.ownerId()) instanceof VillagerEntity resident) || !resident.isAlive() || resident.isBaby() || !resident.getNavigation().isIdle()) return null;
        try {return new Actor(account,resident,image(EmeraldAccountService.paymentInventory(world,account)));}
        catch(RuntimeException unavailable) {return null;}
    }
    private static boolean nearby(Actor seller,Actor buyer) {
        return seller.resident().squaredDistanceTo(buyer.resident())<=16 && seller.resident().canSee(buyer.resident()) && buyer.resident().canSee(seller.resident());
    }
    private static boolean unchanged(ServerWorld world,Actor actor) {
        if(EmeraldLaborService.actorUnavailableForPrivateConversation(world,actor.account().ownerId())||world.getEntity(actor.account().ownerId())!=actor.resident() || !actor.resident().isAlive() || !actor.resident().getNavigation().isIdle()) return false;
        var inventory=EmeraldAccountService.paymentInventory(world,actor.account());
        for(int slot=0;slot<inventory.size();slot++) if(!ItemStack.areEqual(inventory.getStack(slot),actor.before().get(slot))) return false;
        return true;
    }
    private static LinkedHashMap<String,Object> own(ServerWorld world,Actor actor,EmeraldEconomyState state,String role) {
        var inventory=EmeraldAccountService.paymentInventory(world,actor.account());var food=((ResidentFoodAccess)actor.resident()).jev$foodState();
        var observation=new LinkedHashMap<String,Object>();observation.put("schema","emerald-carrot-market-v2");observation.put("role",role);
        observation.put("walletEmeralds",EmeraldAccountService.countEmeralds(inventory).emeraldCount());observation.put("carrots",ResidentFoodState.carrots(inventory));
        observation.put("mealPending",food.pending());observation.put("profession",actor.resident().getVillagerData().getProfession().toString());
        observation.put("carrotsPerMeal",1);
        observation.put("plantingReserve",actor.resident().getVillagerData().getProfession()==net.minecraft.village.VillagerProfession.FARMER?1:0);
        observation.put("recentLocalTrades",state.marketHistory(actor.account().cityId()));
        observation.put("recentPublicQuoteResponses",state.marketFeedback(actor.account().cityId()));
        observation.put("futureIncomeForecast","unknown");return observation;
    }
    static Map<String,String> lotChoices(int available,int buyers) {
        var choices=new LinkedHashMap<String,String>();
        for(int buyer=1;buyer<=buyers;buyer++) for(int n=1;n<=Math.min(64,available);n++) choices.put("LOT_"+buyer+"_"+n,"buyer_"+buyer+": sell "+n+"; keep "+(available-n));
        return Collections.unmodifiableMap(choices);
    }
    static Map<String,String> priceChoices(int carrots) {
        if(carrots<1 || carrots>64) throw new IllegalArgumentException("economy-invalid-batch");
        var choices=new LinkedHashMap<String,String>();
        for(int price=1;price<=128;price++) choices.put("PRICE_"+price,price+" total; "+String.format(Locale.ROOT,"%.3f",(double)price/carrots)+"/carrot");return Collections.unmodifiableMap(choices);
    }
    record BuyerOptions(Map<String,String> choices,Map<String,String> bids,Map<String,String> smallerLots) { }
    static BuyerOptions buyerOptions(Inventory buyer,Inventory seller,int carrots,int ask,int remaining) {
        var choices=new LinkedHashMap<String,String>();
        choices.put("WAIT","Wait; receive no food and keep your current money.");
        choices.put("DECLINE","Refuse this offer; receive no food and keep your current money.");
        long ownCoins=EmeraldAccountService.countEmeralds(buyer).emeraldCount();
        if(EmeraldInventoryTrade.trade(copy(buyer),copy(seller),carrots,ask).traded())
            choices.put("ACCEPT","Pay "+ask+" Emeralds; receive "+carrots+" carrots; keep "+(ownCoins-ask)+" Emeralds.");
        var bids=counterPriceChoices(buyer,seller,carrots,ask,false);
        var smaller=remaining>=4?quantityChoices(buyer,seller,carrots,ask):Map.<String,String>of();
        if(!bids.isEmpty() && remaining>=3)
            choices.put("COUNTER","Propose one executable lower price for these "+carrots+" carrots; choose exact amount next; seller may refuse.");
        if(!smaller.isEmpty()) choices.put("COUNTER_QUANTITY","Propose fewer than "+carrots+" carrots; choose quantity, then total price; seller may refuse.");
        return new BuyerOptions(Collections.unmodifiableMap(choices),bids,smaller);
    }
    static Map<String,String> counterPriceChoices(Inventory buyer,Inventory seller,int carrots,int ask,boolean smallerBatch) {
        var choices=new LinkedHashMap<String,String>();
        long coins=EmeraldAccountService.countEmeralds(buyer).emeraldCount();
        int limit=(int)Math.min(128,Math.min((long)ask-(smallerBatch?0:1),coins));
        for(int price=1;price<=limit;price++)
            if(EmeraldInventoryTrade.trade(copy(buyer),copy(seller),carrots,price).traded())
                choices.put("BID_"+price,price+" total; keep "+(coins-price)+" Emeralds");
        return Collections.unmodifiableMap(choices);
    }
    static Map<String,String> quantityChoices(Inventory buyer,Inventory seller,int originalCarrots,int ask) {
        var choices=new LinkedHashMap<String,String>();
        int limit=(int)Math.min(128,Math.min((long)ask,EmeraldAccountService.countEmeralds(buyer).emeraldCount()));
        for(int carrots=1;carrots<originalCarrots;carrots++) {
            for(int price=1;price<=limit;price++) {
                if(!EmeraldInventoryTrade.trade(copy(buyer),copy(seller),carrots,price).traded()) continue;
                choices.put("BID_LOT_"+carrots,"Propose "+carrots+" carrots; choose executable total next.");break;
            }
        }
        return Collections.unmodifiableMap(choices);
    }
    private static Map<String,String> intentChoices() {return Map.of("WAIT","Do not offer food now.","OFFER","Offer some food for Emeralds; choose terms next.");}
    private static List<Map<String,String>> visibleBuyers(List<Actor> buyers) {
        return buyers.stream().map(b->Map.of("label","buyer_"+(buyers.indexOf(b)+1),"profession",b.resident().getVillagerData().getProfession().toString(),"privateResources","unknown")).toList();
    }
    private void record(Negotiation n,JevChoiceAnswer answer) {
        UUID actor=n.stage==Stage.BUY || n.stage==Stage.BID_LOT || n.stage==Stage.BID?n.buyer.account().ownerId():n.seller.account().ownerId();
        int recordedCarrots=n.carrots,recordedEmeralds=n.price;String choice=answer.choice();
        if(n.stage==Stage.LOT && choice.startsWith("LOT_")) recordedCarrots=Integer.parseInt(choice.substring(choice.lastIndexOf('_')+1));
        else if(n.stage==Stage.BID_LOT && choice.startsWith("BID_LOT_")) recordedCarrots=Integer.parseInt(choice.substring(8));
        if(n.stage==Stage.PRICE && choice.startsWith("PRICE_")) recordedEmeralds=Integer.parseInt(choice.substring(6));
        else if(n.stage==Stage.BID && choice.startsWith("BID_")) recordedEmeralds=Integer.parseInt(choice.substring(4));
        var detail=new LinkedHashMap<String,Object>();detail.put("negotiation",n.id.toString());detail.put("actor",actor.toString());detail.put("stage",n.stage.toString());
        detail.put("choice",answer.choice());detail.put("model",answer.model());detail.put("confidence",answer.confidence());detail.put("probabilities",answer.probabilities());
        detail.put("originalCarrots",n.askingCarrots);detail.put("askingEmeralds",n.askingPrice);
        detail.put("carrots",recordedCarrots);detail.put("emeralds",recordedEmeralds);
        decisions.put(UUID.randomUUID(),detail);
        while(decisions.size()>32) decisions.remove(decisions.keySet().iterator().next());
    }
    private void fail(RuntimeException invalid) {
        if(pending!=null && pending.request!=null) pending.request.answer().cancel(true);
        Throwable failure=invalid;while(failure instanceof CompletionException && failure.getCause()!=null) failure=failure.getCause();
        error=failure instanceof JevFailure remote?remote.category():failure.getMessage()!=null && failure.getMessage().startsWith("economy-")?failure.getMessage():"economy-market-unavailable";
        rejected++;pending=null;
    }
    private Map<String,Object> status(ServerWorld world) {
        var result=new LinkedHashMap<>(EmeraldDecisionService.inspect(world));var state=EmeraldEconomyState.lookup(world);
        result.put("marketEnabled",state!=null && state.anyMarketEnabled());result.put("marketPending",pending!=null);
        result.put("marketError",error);result.put("settledThisBoot",settled);result.put("marketWaitThisBoot",waits);
        result.put("declinedThisBoot",declines);result.put("marketRejectedThisBoot",rejected);result.put("decisions",new LinkedHashMap<>(decisions));
        return result;
    }
    private static List<ItemStack> image(Inventory inventory) {var image=new ArrayList<ItemStack>();for(int n=0;n<inventory.size();n++) image.add(inventory.getStack(n).copy());return List.copyOf(image);}
    private static SimpleInventory copy(Inventory inventory) {var copy=new SimpleInventory(inventory.size());for(int n=0;n<inventory.size();n++)copy.setStack(n,inventory.getStack(n).copy());return copy;}
    public static void stopping(MinecraftServer server) {
        var service=SERVICES.remove(server);if(service!=null && service.pending!=null && service.pending.request!=null) service.pending.request.answer().cancel(true);
    }
}
