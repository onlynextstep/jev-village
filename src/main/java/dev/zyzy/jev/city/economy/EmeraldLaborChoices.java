package dev.zyzy.jev.city.economy;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import net.minecraft.inventory.Inventory;
import net.minecraft.inventory.SimpleInventory;

/** Finite model choices for labor negotiations; observations never spend real inventory. */
public final class EmeraldLaborChoices {
    private EmeraldLaborChoices() { }

    /** Only sale candidacy crosses the public boundary. A possible bid is neither a price nor consent. */
    public static boolean canBid(Inventory buyer) {
        var coins = EmeraldAccountService.countEmeralds(buyer);
        return coins.known() && buyer.size() == 8 && coins.emeraldCount() > 0;
    }

    /** Current personal food only; this observation never moves items or grants access. */
    public static Map<String,Object> ownFoodInventory(Inventory carried,int reserve,int publicCargo){
        var raw=dev.zyzy.jev.city.CityFoodItems.raw(carried,8);
        var consumable=dev.zyzy.jev.city.CityFoodItems.consumable(carried,reserve,publicCargo);
        var facts=new LinkedHashMap<String,Object>();
        facts.put("status",raw!=null&&consumable!=null?"known":"unknown");
        facts.put("raw",foodCounts(raw));facts.put("consumable",foodCounts(consumable));
        facts.put("consumablePortions",consumable==null?null:consumable.total());
        facts.put("portionRule",dev.zyzy.jev.city.CityFoodItems.PORTION_RULE);
        facts.put("meaning","Current personal supported-food counts only. Raw includes protected seed/public cargo; consumable excludes them. Null quantities are unknown. Legacy carriedCarrots/consumableCarrots are carrot subtotals, not all food. Not public stock or food allocated to others.");
        return Collections.unmodifiableMap(facts);
    }
    private static Map<String,Integer> foodCounts(dev.zyzy.jev.city.CityFoodItems.Counts counts){
        return counts==null?null:Map.of("minecraft:carrot",counts.carrots(),"minecraft:potato",counts.potatoes(),
                "minecraft:beetroot",counts.beetroots(),"minecraft:bread",counts.bread());
    }

    public static Map<String,Object> observedLaborPolicy(){
        return Map.of("crop","CARROTS","seedModes",Map.of("PRIVATE_SEED",dev.zyzy.jev.village.LaborSnapshot.workTerms(dev.zyzy.jev.village.LaborSnapshot.SeedSource.PRIVATE_SEED),
                "HARVEST_YIELD",dev.zyzy.jev.village.LaborSnapshot.workTerms(dev.zyzy.jev.village.LaborSnapshot.SeedSource.HARVEST_YIELD)),
                "limitsTicks",Map.of("farm",900,"store",600,"deliveryFromAcceptance",1200),
                "meaning","Past sight; resources now unknown. withinTimeWindow is recency only, not work authority. Independent worker consent covers both legs. Distances are straight-line estimates, not route length.",
                "onChange","Original resources/permissions are checked on arrival; cancel rather than replace or give free goods. Unavailable actual payment remains owed; proposals/movement pay nothing.");
    }
    /** The chief's shared-funding wire shape keeps every field/seed option without repeating policy text. */
    public static Map<String,Object> observedOfferTerms(net.minecraft.util.math.Vec3d workerPosition,
            EmeraldLaborState.AssetObservation privateField,EmeraldLaborState.AssetObservation yieldField,
            EmeraldLaborState.AssetObservation treasury,long now){
        var fields=new LinkedHashMap<String,Object>();
        for(var mode:dev.zyzy.jev.village.LaborSnapshot.SeedSource.values()){
            var field=mode==dev.zyzy.jev.village.LaborSnapshot.SeedSource.PRIVATE_SEED?privateField:yieldField;
            if(field!=null)fields.put(mode.name(),Map.of("fieldObservation",field.view(now),
                    "toFieldStraightDistance",workerPosition.distanceTo(net.minecraft.util.math.Vec3d.ofCenter(field.site())),
                    "fieldToStoreStraightDistance",Math.sqrt(field.site().getSquaredDistance(treasury.site()))));
        }
        return Map.of("conditional",true,"fieldOptions",Collections.unmodifiableMap(fields),
                "store",EmeraldLaborState.AssetObservation.position(treasury.site()),"fundingRef","observation.lastObservedTreasury",
                "policyRef","observation.conditionalLaborPolicy");
    }
    /** Complete conditional terms; the two past observations never imply current resources or paid wages. */
    public static Map<String,Object> observedLaborTerms(Integer wage,net.minecraft.util.math.Vec3d workerPosition,
            EmeraldLaborState.AssetObservation field,EmeraldLaborState.AssetObservation treasury,
            dev.zyzy.jev.village.LaborSnapshot.SeedSource source,long now){
        double toField=workerPosition.distanceTo(net.minecraft.util.math.Vec3d.ofCenter(field.site()));
        var terms=new LinkedHashMap<String,Object>(laborTerms(wage==null?1:wage,toField,source));
        terms.put("emeraldWageAfterFullDelivery",wage);terms.put("conditional",true);terms.put("crop","CARROTS");
        terms.put("field",EmeraldLaborState.AssetObservation.position(field.site()));
        terms.put("store",EmeraldLaborState.AssetObservation.position(treasury.site()));
        terms.put("fieldObservation",field.view(now));terms.put("fundingObservation",treasury.view(now));
        terms.put("fieldToStoreStraightDistance",Math.sqrt(field.site().getSquaredDistance(treasury.site())));
        terms.put("distanceMeaning","Straight-line geometry only; route length and duration are unknown.");
        terms.put("onArrivalChange","Cancel this original job if actual resources or permissions no longer allow it; no replacement or free goods.");
        terms.put("limitsTicks",Map.of("farm",900,"store",600,"deliveryFromAcceptance",1200));
        terms.put("paymentState","Not paid. Actual performance earns the agreed wage under the original rules; unavailable cash remains owed.");
        return Collections.unmodifiableMap(terms);
    }
    public static String observedLaborInstruction(dev.zyzy.jev.village.LaborSnapshot.SeedSource source){
        return laborInstruction(source).replace("offered mature plot","previously observed plot")
                .replace("harvest this mature carrot once","inspect this previously observed carrot and harvest once only if still mature")
                +" This is a conditional two-leg contract for the exact field/store coordinates in laborTerms. "
                +"Field and treasury reports are past actual local sight, not current resources. Arrive and recheck before harvesting, then deliver to the original store. "
                +"The proposed wage and counter range use past observed funds, not a live treasury cash ceiling. withinTimeWindow is recency only, not work authority. Choose freely; permissions/resources may have changed. "
                +"An accepted job is not cancelled merely because its observation ages out; original time limits and safety interruptions remain. This is a temporary public manual job; your original profession is unchanged.";
    }
    public static String laborInstruction(dev.zyzy.jev.village.LaborSnapshot.SeedSource source){
        if(source==dev.zyzy.jev.village.LaborSnapshot.SeedSource.PRIVATE_SEED)return laborInstruction();
        return dev.zyzy.jev.village.LaborSnapshot.workTerms(source)+" Independently ACCEPT, counter WAGE_N for the same exact work, DECLINE or WAIT. No new private meal from this job. Pay only from existing treasury cash after actual full performance; unavailable payment remains owed, never mints coins. Public cargo cannot be eaten. Danger, schedule and permission changes may interrupt. No required action or wage.";
    }
    public static Map<String,Object> laborTerms(int wage,double distance,dev.zyzy.jev.village.LaborSnapshot.SeedSource source){
        if(source==dev.zyzy.jev.village.LaborSnapshot.SeedSource.PRIVATE_SEED)return laborTerms(wage,distance);
        var terms=new LinkedHashMap<String,Object>(laborTerms(wage,distance));terms.put("seedInputCarrots",0);
        terms.put("seedSource",source.name());terms.put("workTerms",dev.zyzy.jev.village.LaborSnapshot.workTerms(source));return Collections.unmodifiableMap(terms);
    }
    static String laborInstruction() {
        return "Choose for this resident's own meals, future production and finances using the supplied facts. "
                + "Walk to the offered mature plot, harvest/replant with one carried seed, then deliver gross harvest minus one carrot to the public barrel. Gross yield and duration are unknown. "
                + "After successful full delivery, this job alone leaves your personal carrot count unchanged: one harvested carrot offsets the planted seed; it gives no new private meal. Separate meals or interruptions can change your inventory. "
                + "Only full delivery earns the wage from existing treasury cash; unavailable payment waits, never creates coins. Public cargo cannot be eaten. Danger, schedule or permission changes can interrupt work. "
                + "ACCEPT binds the quoted wage. Each WAGE_N is your binding proposal for exactly N Emeralds for the same work if the chief accepts; refusal starts no work. "
                + "WAIT/DECLINE end this offer with no new pay or food. Future jobs, prices and purchases are not guaranteed. Recent own jobs and settled food trades are actual evidence, not promised returns. No required action, wage or saving ratio.";
    }

    /** Expected successful job flows, not guaranteed yield, inventory or future purchasing power. */
    static Map<String,Object> laborTerms(int wage, double distanceToPlot) {
        if(wage<1||wage>64||!Double.isFinite(distanceToPlot)||distanceToPlot<0)
            throw new IllegalArgumentException("economy-invalid-labor-terms");
        return Map.of("seedInputCarrots",1,"grossHarvest","unknown until actual harvest",
                "publicDelivery","actual gross harvest minus one planted carrot",
                "privateCarrotNetChangeOnFullDeliveryExcludingMeals",0,
                "emeraldWageAfterFullDelivery",wage,"distanceToPlot",distanceToPlot,
                "duration","unknown; work may be interrupted", "privateFoodFromThisJob",0);
    }

    /** Travel consents only to a visit; actual receiving is a fresh independent choice. */
    public static Map<String,String> grantOptions(boolean remote,boolean reachable){
        var choices=new LinkedHashMap<String,String>();choices.put("WAIT","Receive nothing and make no new movement.");
        choices.put("DECLINE","Refuse this proposed public-food grant; no food or currency moves.");
        if(remote){if(reachable)choices.put("APPROACH","Walk to inspect this grant, then separately choose receiving or refusing; no food moves yet.");}
        else choices.put("ACCEPT","Receive this exact authorized public-food batch; no Emerald movement and no debt.");
        return Collections.unmodifiableMap(choices);
    }
    public record WageOptions(Map<String,String> choices, Map<String,String> bids) {
        public WageOptions { choices=immutable(choices);bids=immutable(bids); }
    }

    /** One personal decision names exact wage terms; employer consent is still separate. */
    public static WageOptions wageOptions(int wage,int availableWage,int jevRemaining,int chiefRemaining) {
        if(jevRemaining<0||chiefRemaining<0)throw new IllegalArgumentException("economy-invalid-budget");
        var feasible=wageBids(wage,availableWage);
        var choices=new LinkedHashMap<String,String>();
        choices.put("WAIT","End this offer; receive no wage or food and do no work.");
        choices.put("DECLINE","Reject this offer; no job income or resource transfer.");
        choices.put("ACCEPT","Complete this job for "+wage+" Emeralds; no net private carrot gain or loss from the completed job alone.");
        var bids=jevRemaining>=1&&chiefRemaining>=1?feasible:Map.<String,String>of();
        choices.putAll(bids);
        return new WageOptions(choices,bids);
    }

    static String purchaseInstruction(boolean remote) {
        return remote
                ? "You are this resident deciding whether to approach the visible public food market or propose terms before walking. APPROACH walks and briefly stays for your market decision, moving no goods or money; it does not agree to the asking price. Each BID_N proposes this entire batch for exactly N integer Emeralds, not a unit price. COUNTER_QUANTITY instead chooses a different batch and price next. The chief may refuse any proposal. Even if accepted, you separately choose APPROACH and make a fresh BUY/WAIT/DECLINE choice on arrival for those exact terms. Compare consumableCarrots (excludes planting seed), mealPending (already due), own wallet and needs. No required action or automatic free food; WAIT/DECLINE keep resources."
                : "You are this resident choosing whether to buy public food. BUY transfers exactly the quoted batch for the whole quoted integer price. Each BID_N consents to this entire batch for N integer Emeralds if the chief accepts; it proposes terms, not immediate payment. COUNTER_QUANTITY instead chooses a different batch and price next. The chief may refuse; no payment happens without agreement and Java validation. Compare carried meals/seed, own income and expense, actual prior trades and future needs. WAIT/DECLINE retain resources. No required purchase, price, saving ratio or automatic free food.";
    }

    public static Map<String,String> wageBids(int currentWage, int availableWage) {
        if (currentWage < 1 || currentWage > 64 || availableWage < 0)
            throw new IllegalArgumentException("economy-invalid-wage");
        var choices = new LinkedHashMap<String,String>();
        for (int wage = 1; wage <= Math.min(64, availableWage); wage++)
            if (wage != currentWage) choices.put("WAGE_" + wage,
                    wage + " Emeralds for this job; chief must agree.");
        return immutable(choices);
    }

    public record SaleOptions(Map<String,String> choices, Map<String,String> bids,
                              Map<String,String> lots) {
        public SaleOptions {
            choices = immutable(choices); bids = immutable(bids); lots = immutable(lots);
        }
    }

    /** Walking consents only to inspect this quote; arrival requires a fresh buying decision. */
    public static Map<String,String> approachOptions(Inventory buyer, Inventory treasury, int carrots,
                                                     int price, int jevRemaining, int chiefRemaining,
                                                     boolean reachable) {
        validSale(buyer, treasury, carrots, price);
        if (jevRemaining < 0 || chiefRemaining < 0)
            throw new IllegalArgumentException("economy-invalid-budget");
        var choices = new LinkedHashMap<String,String>();
        choices.put("WAIT", "Wait without walking, purchasing or spending anything.");
        choices.put("DECLINE", "Reject this invitation; keep your goods and money.");
        if (reachable && jevRemaining >= 2) {
            var arrival = saleOptions(buyer, treasury, carrots, price, jevRemaining - 1, chiefRemaining).choices();
            if (executableSale(arrival))
                choices.put("APPROACH", "Walk beside the public barrel to inspect the quoted " + carrots
                        + " carrots for " + price + " total Emeralds. This approves only walking, not the original price: choose whether to buy, negotiate, wait or decline after arrival; no purchase or payment yet.");
        }
        return immutable(choices);
    }

    /** A distant buyer may publish binding terms before separately consenting to travel and purchase. */
    public static SaleOptions remoteSaleOptions(Inventory buyer, Inventory treasury, int carrots,
                                                int price, int jevRemaining, int chiefRemaining,
                                                boolean reachable) {
        var choices = new LinkedHashMap<>(approachOptions(buyer, treasury, carrots, price,
                jevRemaining, chiefRemaining, reachable));
        var bids = reachable && chiefRemaining >= 1 && jevRemaining >= 3
                ? saleBids(buyer, treasury, carrots, price, false) : Map.<String,String>of();
        var lots = reachable && chiefRemaining >= 1 && jevRemaining >= 5
                ? quantityBids(buyer, treasury, carrots, price) : Map.<String,String>of();
        addPriceProposals(choices, bids, carrots);
        if (!lots.isEmpty()) choices.put("COUNTER_QUANTITY", "Propose a different batch and exact affordable total price before walking. The chief must accept those terms, then you separately decide to approach and buy after arrival; no movement or payment now.");
        return new SaleOptions(choices, bids, lots);
    }

    /** Jev budget includes this choice and its price/quantity choices; chief reviews separately. */
    public static SaleOptions saleOptions(Inventory buyer, Inventory treasury, int carrots, int price,
                                         int jevRemaining, int chiefRemaining) {
        validSale(buyer, treasury, carrots, price);
        if (jevRemaining < 0 || chiefRemaining < 0)
            throw new IllegalArgumentException("economy-invalid-budget");
        var choices = new LinkedHashMap<String,String>();
        choices.put("WAIT", "Wait; receive no food and keep your money.");
        choices.put("DECLINE", "Reject these terms; receive no food and keep your money.");
        if (EmeraldInventoryTrade.trade(copy(buyer), copy(treasury), carrots, price).traded())
            choices.put("BUY", "Pay " + price + " real Emeralds for the entire batch of " + carrots + " carrots.");
        var bids = chiefRemaining >= 1 && jevRemaining >= 1
                ? saleBids(buyer, treasury, carrots, price, false) : Map.<String,String>of();
        var lots = chiefRemaining >= 1 && jevRemaining >= 3
                ? quantityBids(buyer, treasury, carrots, price) : Map.<String,String>of();
        addPriceProposals(choices, bids, carrots);
        if (!lots.isEmpty()) choices.put("COUNTER_QUANTITY", "Propose a different batch, larger or smaller; choose quantity and affordable total next; the chief may refuse.");
        return new SaleOptions(choices, bids, lots);
    }

    /** WAIT and DECLINE alone are evidence of an unavailable trade, never a buyer's refusal. */
    static boolean executableSale(Map<String,String> choices) {
        return choices.containsKey("BUY") || choices.containsKey("APPROACH")
                || choices.containsKey("COUNTER_QUANTITY") || choices.keySet().stream().anyMatch(k -> k.startsWith("BID_"));
    }

    /** Explicit feasible terms avoid an abstract choice followed by a second price choice. */
    private static void addPriceProposals(Map<String,String> choices, Map<String,String> bids, int carrots) {
        for (var key : bids.keySet()) choices.put(key, carrots + " carrots / " + key.substring(4) + " Emeralds");
    }

    /** A different batch may retain the quoted total; the original batch must bid strictly lower. */
    public static Map<String,String> saleBids(Inventory buyer, Inventory treasury, int carrots,
                                             int askingPrice, boolean changedBatch) {
        validSale(buyer, treasury, carrots, askingPrice);
        return immutable(EmeraldMarketService.counterPriceChoices(buyer, treasury, carrots, askingPrice, changedBatch));
    }

    /** Integer currency can express a lower unit price by buying more goods for the same coin. */
    private static Map<String,String> quantityBids(Inventory buyer, Inventory treasury, int original, int askingPrice) {
        var choices=new LinkedHashMap<String,String>();
        int stock=Math.min(64,dev.zyzy.jev.city.ResidentFoodState.carrots(treasury));
        int limit=(int)Math.min(askingPrice,EmeraldAccountService.countEmeralds(buyer).emeraldCount());
        for(int carrots=1;carrots<=stock;carrots++) {
            if(carrots==original)continue;
            for(int price=1;price<=limit;price++) {
                if(!EmeraldInventoryTrade.trade(copy(buyer),copy(treasury),carrots,price).traded())continue;
                choices.put("BID_LOT_"+carrots,"Propose "+carrots+" carrots; choose a whole-batch price next, at most "+askingPrice+" Emeralds. The chief may refuse.");
                break;
            }
        }
        return immutable(choices);
    }

    private static void validSale(Inventory buyer, Inventory treasury, int carrots, int price) {
        Objects.requireNonNull(buyer); Objects.requireNonNull(treasury);
        if (buyer == treasury || carrots < 1 || carrots > 64 || price < 1 || price > 128)
            throw new IllegalArgumentException("economy-invalid-sale");
        if (!EmeraldAccountService.countEmeralds(buyer).known() || !EmeraldAccountService.countEmeralds(treasury).known())
            throw new IllegalArgumentException("economy-invalid-inventory");
    }
    private static SimpleInventory copy(Inventory inventory) {
        var copy = new SimpleInventory(inventory.size());
        for (int slot = 0; slot < inventory.size(); slot++) copy.setStack(slot, inventory.getStack(slot).copy());
        return copy;
    }
    private static Map<String,String> immutable(Map<String,String> choices) {
        return Collections.unmodifiableMap(new LinkedHashMap<>(choices));
    }
}
