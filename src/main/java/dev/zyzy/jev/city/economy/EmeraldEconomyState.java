package dev.zyzy.jev.city.economy;

import java.util.*;
import net.minecraft.datafixer.DataFixTypes;
import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.PersistentState;

/** Current-save opt-in and decision cooldown, not balances or offline simulation. */
public final class EmeraldEconomyState extends PersistentState {
    private static final String ID = "jev_emerald_economy_v1";
    private static final Type<EmeraldEconomyState> TYPE = new Type<>(EmeraldEconomyState::new,
            EmeraldEconomyState::fromNbt, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);
    private final Set<UUID> enabled = new HashSet<>();
    private final Map<UUID, Long> nextDecision = new HashMap<>();
    private final Set<UUID> marketCities = new HashSet<>();
    private final Map<UUID, Long> nextMarketDecision = new HashMap<>();
    private final ArrayDeque<Trade> trades = new ArrayDeque<>();
    private final ArrayDeque<QuoteFeedback> quoteFeedback = new ArrayDeque<>();
    private final Map<UUID,Long> nextPublicPurchase=new HashMap<>();
    private final ArrayDeque<PublicCarrotPurchase> publicPurchases=new ArrayDeque<>();
    public record PublicCarrotPurchase(UUID city,UUID termsId,UUID paymentId,UUID seller,UUID chief,long tick,
                                       int carrots,int emeralds,List<UUID> sellerRequests,int chiefRequestOrdinal) {
        public PublicCarrotPurchase {
            Objects.requireNonNull(city);Objects.requireNonNull(termsId);Objects.requireNonNull(paymentId);Objects.requireNonNull(seller);Objects.requireNonNull(chief);
            sellerRequests=List.copyOf(sellerRequests);
            if(tick<0||carrots<1||carrots>64||emeralds<1||emeralds>128||sellerRequests.isEmpty()||sellerRequests.size()>3||chiefRequestOrdinal<1)
                throw new IllegalArgumentException("economy-invalid-public-purchase-history");
        }
        Map<String,Object> view(){
            var v=new LinkedHashMap<String,Object>();v.put("operation","PUBLIC_CARROT_PURCHASE");v.put("incomeMeaning","SALE_NOT_WAGE");
            v.put("termsId",termsId.toString());v.put("paymentId",paymentId.toString());v.put("seller",seller.toString());v.put("chief",chief.toString());
            v.put("tick",tick);v.put("carrots",carrots);v.put("emeralds",emeralds);v.put("sellerRequestIds",sellerRequests.stream().map(UUID::toString).toList());v.put("chiefRequestOrdinal",chiefRequestOrdinal);
            return Collections.unmodifiableMap(v);
        }
    }
    public long nextPublicPurchase(UUID owner){return nextPublicPurchase.getOrDefault(owner,0L);}
    public void deferPublicPurchase(UUID owner,long tick){
        if(tick<0||nextPublicPurchase.size()>=EmeraldAccountRegistryState.MAX_ACCOUNTS&&!nextPublicPurchase.containsKey(owner))throw new IllegalStateException("economy-resident-capacity");
        nextPublicPurchase.put(owner,tick);markDirty();
    }
    public void recordPublicPurchase(PublicCarrotPurchase receipt){publicPurchases.addLast(receipt);while(publicPurchases.size()>64)publicPurchases.removeFirst();markDirty();}
    public List<Map<String,Object>> publicPurchases(UUID city){var rows=publicPurchases.stream().filter(p->p.city().equals(city)).toList();return rows.stream().skip(Math.max(0,rows.size()-8)).map(PublicCarrotPurchase::view).toList();}
    public record Trade(UUID city, long tick, int carrots, int emeralds) { }
    /** Public batch response only; it carries no trader identities, private assets or inferred motive. */
    public enum TermsOrigin { SELLER_QUOTE, BUYER_COUNTER, UNKNOWN }
    public record QuoteFeedback(UUID city, long tick, int carrots, int emeralds, String outcome, TermsOrigin termsOrigin) {
        public QuoteFeedback {
            if (city == null || tick < 0 || carrots <= 0 || emeralds <= 0 || outcome == null || termsOrigin == null
                    || !Set.of("ACCEPT", "DECLINE", "WAIT", "COUNTER", "SELLER_ACCEPT", "SELLER_DECLINE", "SELLER_WAIT",
                            "TRAVEL_WAIT", "TRAVEL_DECLINE", "TRAVEL_UNAVAILABLE", "SELLER_ACCEPTED_TERMS",
                            "NAVIGATION_ARRIVED", "NAVIGATION_UNAVAILABLE").contains(outcome))
                throw new IllegalArgumentException("economy-invalid-quote-feedback");
        }
    }
    public static EmeraldEconomyState lookup(ServerWorld world) { return world.getPersistentStateManager().get(TYPE, ID); }
    public static EmeraldEconomyState get(ServerWorld world) { return world.getPersistentStateManager().getOrCreate(TYPE, ID); }
    public boolean enabled(UUID city) { return enabled.contains(city); }
    public boolean anyEnabled() { return !enabled.isEmpty(); }
    public void enable(UUID city, boolean value) {
        if (value) {
            if (!enabled.contains(city) && enabled.size() >= dev.zyzy.jev.city.CityRegistryState.MAX_CITIES)
                throw new IllegalArgumentException("economy-city-capacity");
            enabled.add(city);
        } else enabled.remove(city);
        markDirty();
    }
    public long nextDecision(UUID owner) { return nextDecision.getOrDefault(owner, 0L); }
    public void defer(UUID owner, long tick) {
        if (nextDecision.size() >= EmeraldAccountRegistryState.MAX_ACCOUNTS && !nextDecision.containsKey(owner))
            throw new IllegalStateException("economy-resident-capacity");
        nextDecision.put(owner, tick); markDirty();
    }
    public boolean marketEnabled(UUID city) { return marketCities.contains(city); }
    public boolean anyMarketEnabled() { return !marketCities.isEmpty(); }
    public void enableMarket(UUID city, boolean value) {
        if (value) {
            if (!marketCities.contains(city) && marketCities.size() >= dev.zyzy.jev.city.CityRegistryState.MAX_CITIES)
                throw new IllegalArgumentException("economy-city-capacity");
            marketCities.add(city);
        } else marketCities.remove(city);
        markDirty();
    }
    public long nextMarketDecision(UUID owner) { return nextMarketDecision.getOrDefault(owner, 0L); }
    public void deferMarket(UUID owner, long tick) {
        if (nextMarketDecision.size() >= EmeraldAccountRegistryState.MAX_ACCOUNTS && !nextMarketDecision.containsKey(owner))
            throw new IllegalStateException("economy-resident-capacity");
        nextMarketDecision.put(owner, tick); markDirty();
    }
    public void traded(UUID city, long tick, int carrots, int emeralds) {
        trades.addLast(new Trade(city, tick, carrots, emeralds));
        while (trades.size() > 64) trades.removeFirst();
        markDirty();
    }
    public List<Map<String,Object>> marketHistory(UUID city) {
        return trades.stream().filter(t -> t.city().equals(city)).skip(Math.max(0, trades.stream().filter(t -> t.city().equals(city)).count()-8))
                .map(t -> Map.<String,Object>of("tick",t.tick(),"carrots",t.carrots(),"emeralds",t.emeralds())).toList();
    }
    /** Derived from retained real settlements only; asking prices and consents are not receipts. */
    public Map<String,Object> settlementEvidence(UUID city) {
        var history=marketHistory(city);var evidence=new LinkedHashMap<String,Object>();
        evidence.put("scope","latest-up-to-8-retained-settlements");
        evidence.put("settledTradeCount",history.size());
        evidence.put("lastSettledBatch",history.isEmpty()?null:history.getLast());
        evidence.put("priceEvidence",history.isEmpty()?"NO_RETAINED_SETTLEMENT":"ACTUAL_SETTLED_BATCHES");
        return Collections.unmodifiableMap(evidence);
    }
    public void recordFeedback(UUID city, long tick, int carrots, int emeralds, String outcome) {
        recordFeedback(city,tick,carrots,emeralds,outcome,
                outcome!=null&&Set.of("COUNTER","SELLER_ACCEPT","SELLER_DECLINE","SELLER_WAIT","SELLER_ACCEPTED_TERMS").contains(outcome)
                        ?TermsOrigin.BUYER_COUNTER:TermsOrigin.SELLER_QUOTE);
    }
    public void recordFeedback(UUID city, long tick, int carrots, int emeralds, String outcome, TermsOrigin termsOrigin) {
        var feedback = new QuoteFeedback(city, tick, carrots, emeralds, outcome, termsOrigin);
        quoteFeedback.addLast(feedback);
        while (quoteFeedback.size() > 64) quoteFeedback.removeFirst();
        markDirty();
    }
    public List<Map<String,Object>> marketFeedback(UUID city) {
        var selected = quoteFeedback.stream().filter(feedback -> feedback.city().equals(city)).toList();
        return selected.stream().skip(Math.max(0, selected.size() - 8))
                .map(feedback -> Map.<String,Object>of("tick", feedback.tick(), "carrots", feedback.carrots(),
                        "emeralds", feedback.emeralds(), "outcome", feedback.outcome(), "termsOrigin",feedback.termsOrigin().name())).toList();
    }
    static EmeraldEconomyState fromNbt(NbtCompound n, RegistryWrapper.WrapperLookup ignored) {
        if (n.getInt("schema") != 1) throw new IllegalArgumentException("economy-state-schema");
        var state = new EmeraldEconomyState();
        var cities = n.getList("enabledCities", NbtElement.INT_ARRAY_TYPE);
        for (var city : cities) state.enabled.add(net.minecraft.nbt.NbtHelper.toUuid(city));
        var due = n.getList("nextDecision", NbtElement.COMPOUND_TYPE);
        if (cities.size() > dev.zyzy.jev.city.CityRegistryState.MAX_CITIES || due.size() > EmeraldAccountRegistryState.MAX_ACCOUNTS)
            throw new IllegalArgumentException("economy-state-capacity");
        for (var entry : due) {
            var row = (NbtCompound) entry;
            long tick = row.getLong("tick"); if (tick < 0) throw new IllegalArgumentException("economy-state-tick");
            state.nextDecision.put(row.getUuid("owner"), tick);
        }
        var market = n.getList("marketCities", NbtElement.INT_ARRAY_TYPE);
        var nextMarket = n.getList("nextMarketDecision", NbtElement.COMPOUND_TYPE);
        var history = n.getList("trades", NbtElement.COMPOUND_TYPE);
        if (market.size() > dev.zyzy.jev.city.CityRegistryState.MAX_CITIES || nextMarket.size() > EmeraldAccountRegistryState.MAX_ACCOUNTS || history.size()>64)
            throw new IllegalArgumentException("economy-market-capacity");
        for (var city : market) state.marketCities.add(NbtHelper.toUuid(city));
        for (var entry : nextMarket) {
            var row=(NbtCompound)entry; long tick=row.getLong("tick");
            if(tick<0) throw new IllegalArgumentException("economy-state-tick");
            state.nextMarketDecision.put(row.getUuid("owner"),tick);
        }
        for(var entry : history) {
            var row=(NbtCompound)entry; long tick=row.getLong("tick"); int carrots=row.getInt("carrots"),emeralds=row.getInt("emeralds");
            if(tick<0 || carrots<=0 || emeralds<=0) throw new IllegalArgumentException("economy-invalid-trade-history");
            state.trades.addLast(new Trade(row.getUuid("city"),tick,carrots,emeralds));
        }
        if (n.contains("quoteFeedback")) {
            if (!n.contains("quoteFeedback", NbtElement.LIST_TYPE)) throw new IllegalArgumentException("economy-invalid-quote-feedback");
            var feedback = (NbtList)n.get("quoteFeedback");
            if (feedback.size() > 64 || !feedback.isEmpty() && feedback.getHeldType() != NbtElement.COMPOUND_TYPE)
                throw new IllegalArgumentException("economy-feedback-capacity-or-type");
            for (var entry : feedback) {
                var row = (NbtCompound)entry;
                if (!row.contains("city", NbtElement.INT_ARRAY_TYPE) || row.getIntArray("city").length != 4
                        || !row.contains("tick", NbtElement.LONG_TYPE) || !row.contains("carrots", NbtElement.INT_TYPE)
                        || !row.contains("emeralds", NbtElement.INT_TYPE) || !row.contains("outcome", NbtElement.STRING_TYPE))
                    throw new IllegalArgumentException("economy-invalid-quote-feedback");
                if(row.contains("termsOrigin")&&!row.contains("termsOrigin",NbtElement.STRING_TYPE))
                    throw new IllegalArgumentException("economy-invalid-quote-feedback");
                var origin=row.contains("termsOrigin")?TermsOrigin.valueOf(row.getString("termsOrigin")):TermsOrigin.UNKNOWN;
                state.quoteFeedback.addLast(new QuoteFeedback(row.getUuid("city"), row.getLong("tick"),
                        row.getInt("carrots"), row.getInt("emeralds"), row.getString("outcome"),origin));
            }
        }
        if(n.contains("nextPublicPurchase")){
            if(!n.contains("nextPublicPurchase",NbtElement.LIST_TYPE))throw new IllegalArgumentException("economy-public-purchase-history-type");
            var rows=(NbtList)n.get("nextPublicPurchase");if(!rows.isEmpty()&&rows.getHeldType()!=NbtElement.COMPOUND_TYPE||rows.size()>EmeraldAccountRegistryState.MAX_ACCOUNTS)throw new IllegalArgumentException("economy-resident-capacity");
            for(var element:rows){var row=(NbtCompound)element;long tick=row.getLong("tick");if(tick<0||!row.contains("tick",NbtElement.LONG_TYPE)||state.nextPublicPurchase.put(row.getUuid("owner"),tick)!=null)throw new IllegalArgumentException("economy-state-tick");}
        }
        if(n.contains("publicPurchases")){
            if(!n.contains("publicPurchases",NbtElement.LIST_TYPE))throw new IllegalArgumentException("economy-public-purchase-history-type");
            var rows=(NbtList)n.get("publicPurchases");if(rows.size()>64||!rows.isEmpty()&&rows.getHeldType()!=NbtElement.COMPOUND_TYPE)throw new IllegalArgumentException("economy-public-purchase-history-type");
            for(var element:rows){var row=(NbtCompound)element;var requests=row.getList("sellerRequests",NbtElement.INT_ARRAY_TYPE);var ids=new ArrayList<UUID>();for(var request:requests)ids.add(NbtHelper.toUuid(request));
                if(!row.contains("tick",NbtElement.LONG_TYPE)||!row.contains("carrots",NbtElement.INT_TYPE)||!row.contains("emeralds",NbtElement.INT_TYPE)||!row.contains("chiefRequestOrdinal",NbtElement.INT_TYPE))throw new IllegalArgumentException("economy-invalid-public-purchase-history");
                state.publicPurchases.addLast(new PublicCarrotPurchase(row.getUuid("city"),row.getUuid("termsId"),row.getUuid("paymentId"),row.getUuid("seller"),row.getUuid("chief"),row.getLong("tick"),row.getInt("carrots"),row.getInt("emeralds"),ids,row.getInt("chiefRequestOrdinal")));}
        }
        return state;
    }
    @Override public NbtCompound writeNbt(NbtCompound n, RegistryWrapper.WrapperLookup ignored) {
        n.putInt("schema", 1); var cities = new NbtList(); var due = new NbtList();
        enabled.forEach(id -> cities.add(net.minecraft.nbt.NbtHelper.fromUuid(id)));
        nextDecision.forEach((id, tick) -> { var row = new NbtCompound(); row.putUuid("owner", id); row.putLong("tick", tick); due.add(row); });
        n.put("enabledCities", cities); n.put("nextDecision", due);
        var market=new NbtList(); var nextMarket=new NbtList(); var history=new NbtList();
        marketCities.forEach(id -> market.add(NbtHelper.fromUuid(id)));
        nextMarketDecision.forEach((id,tick)->{var row=new NbtCompound();row.putUuid("owner",id);row.putLong("tick",tick);nextMarket.add(row);});
        trades.forEach(t->{var row=new NbtCompound();row.putUuid("city",t.city());row.putLong("tick",t.tick());row.putInt("carrots",t.carrots());row.putInt("emeralds",t.emeralds());history.add(row);});
        n.put("marketCities",market);n.put("nextMarketDecision",nextMarket);n.put("trades",history);
        var publicDue=new NbtList();nextPublicPurchase.forEach((id,tick)->{var row=new NbtCompound();row.putUuid("owner",id);row.putLong("tick",tick);publicDue.add(row);});if(!publicDue.isEmpty())n.put("nextPublicPurchase",publicDue);else n.remove("nextPublicPurchase");
        var purchases=new NbtList();publicPurchases.forEach(p->{var row=new NbtCompound();row.putUuid("city",p.city());row.putUuid("termsId",p.termsId());row.putUuid("paymentId",p.paymentId());row.putUuid("seller",p.seller());row.putUuid("chief",p.chief());row.putLong("tick",p.tick());row.putInt("carrots",p.carrots());row.putInt("emeralds",p.emeralds());row.putInt("chiefRequestOrdinal",p.chiefRequestOrdinal());var ids=new NbtList();p.sellerRequests().forEach(id->ids.add(NbtHelper.fromUuid(id)));row.put("sellerRequests",ids);purchases.add(row);});if(!purchases.isEmpty())n.put("publicPurchases",purchases);else n.remove("publicPurchases");
        if (!quoteFeedback.isEmpty()) {
            var feedback = new NbtList();
            quoteFeedback.forEach(value -> {
                var row = new NbtCompound(); row.putUuid("city", value.city()); row.putLong("tick", value.tick());
                row.putInt("carrots", value.carrots()); row.putInt("emeralds", value.emeralds());
                row.putString("outcome", value.outcome());row.putString("termsOrigin",value.termsOrigin().name()); feedback.add(row);
            });
            n.put("quoteFeedback", feedback);
        } else n.remove("quoteFeedback");
        return n;
    }
}
