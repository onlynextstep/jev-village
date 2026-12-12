package dev.zyzy.jev.city.economy;

import java.util.UUID;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EmeraldMarketStateTest {
    @Test void normalReloadKeepsModesCooldownAndObservedBatchPrices() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldMarketStateChecks","normalReloadKeepsModesCooldownAndObservedBatchPrices");
    }
    @Test void feedbackReloadKeepsActualResponsesSeparateFromTradesAndLegacySaves() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldMarketStateChecks","feedbackReloadKeepsActualResponsesSeparateFromTradesAndLegacySaves");
    }
    @Test void feedbackIsBoundedCityScopedAndRejectsInvalidRecords() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldMarketStateChecks","feedbackIsBoundedCityScopedAndRejectsInvalidRecords");
    }
    @Test void travelAndAcceptedTermsPersistWithoutInventingATradeOrPrivateData() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldMarketStateChecks","travelAndAcceptedTermsPersistWithoutInventingATradeOrPrivateData");
    }
    @Test void quoteOriginSurvivesNormalReloadAndLegacyWaitDoesNotInventBuyerBid() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.EmeraldMarketStateChecks","quoteOriginSurvivesNormalReloadAndLegacyWaitDoesNotInventBuyerBid");
    }
}
class EmeraldMarketStateChecks {
    static void initializeRegistries(){SharedConstants.createGameVersion();Bootstrap.initialize();}
    void travelAndAcceptedTermsPersistWithoutInventingATradeOrPrivateData() {
        UUID city=new UUID(7,8);
        var state=new EmeraldEconomyState();
        var outcomes=java.util.List.of("TRAVEL_WAIT","TRAVEL_DECLINE","TRAVEL_UNAVAILABLE",
                "SELLER_ACCEPTED_TERMS","NAVIGATION_ARRIVED","NAVIGATION_UNAVAILABLE");
        for(int i=0;i<outcomes.size();i++)state.recordFeedback(city,i,4,1,outcomes.get(i));
        var loaded=EmeraldEconomyState.fromNbt(state.writeNbt(new NbtCompound(),null),null);
        assertEquals(outcomes,loaded.marketFeedback(city).stream().map(row->row.get("outcome")).toList());
        assertTrue(loaded.marketHistory(city).isEmpty());
        assertEquals(0,loaded.settlementEvidence(city).get("settledTradeCount"));
        assertNull(loaded.settlementEvidence(city).get("lastSettledBatch"));
        assertEquals("NO_RETAINED_SETTLEMENT",loaded.settlementEvidence(city).get("priceEvidence"));
        loaded.traded(city,100,3,2);
        var saved=EmeraldEconomyState.fromNbt(loaded.writeNbt(new NbtCompound(),null),null);
        assertEquals(1,saved.settlementEvidence(city).get("settledTradeCount"));
        assertEquals(java.util.Map.of("tick",100L,"carrots",3,"emeralds",2),saved.settlementEvidence(city).get("lastSettledBatch"));
        assertEquals(0,saved.settlementEvidence(new UUID(9,10)).get("settledTradeCount"));
        for(var row:loaded.marketFeedback(city))assertEquals(java.util.Set.of("tick","carrots","emeralds","outcome","termsOrigin"),row.keySet());
    }
    void quoteOriginSurvivesNormalReloadAndLegacyWaitDoesNotInventBuyerBid() {
        UUID city=new UUID(11,12);var state=new EmeraldEconomyState();
        state.recordFeedback(city,1,14,14,"TRAVEL_WAIT");
        state.recordFeedback(city,2,14,6,"COUNTER");
        state.recordFeedback(city,3,14,6,"TRAVEL_WAIT",EmeraldEconomyState.TermsOrigin.BUYER_COUNTER);
        var saved=state.writeNbt(new NbtCompound(),null);
        var loaded=EmeraldEconomyState.fromNbt(saved,null);
        assertEquals(java.util.List.of("SELLER_QUOTE","BUYER_COUNTER","BUYER_COUNTER"),
                loaded.marketFeedback(city).stream().map(row->row.get("termsOrigin")).toList());
        assertTrue(loaded.marketHistory(city).isEmpty());
        var legacy=saved.copy();for(var row:legacy.getList("quoteFeedback",10))((NbtCompound)row).remove("termsOrigin");
        var old=EmeraldEconomyState.fromNbt(legacy,null);
        assertTrue(old.marketFeedback(city).stream().allMatch(row->row.get("termsOrigin").equals("UNKNOWN")));
        var invalid=saved.copy();invalid.getList("quoteFeedback",10).getCompound(0).putString("termsOrigin","BUYER_BALANCE");
        assertThrows(IllegalArgumentException.class,()->EmeraldEconomyState.fromNbt(invalid,null));
    }
    void normalReloadKeepsModesCooldownAndObservedBatchPrices() {
        UUID city=new UUID(1,2),owner=new UUID(3,4),otherCity=new UUID(5,6);
        var state=new EmeraldEconomyState();state.enable(city,true);state.defer(owner,1200);
        state.enableMarket(city,true);state.deferMarket(owner,2400);state.traded(city,1250,16,2);state.traded(otherCity,1300,4,1);
        var saved=state.writeNbt(new NbtCompound(),null);var loaded=EmeraldEconomyState.fromNbt(saved,null);
        assertTrue(loaded.enabled(city));assertTrue(loaded.marketEnabled(city));assertEquals(1200,loaded.nextDecision(owner));assertEquals(2400,loaded.nextMarketDecision(owner));
        assertEquals(state.marketHistory(city),loaded.marketHistory(city));assertEquals(1,loaded.marketHistory(city).size());
        assertEquals(2,loaded.marketHistory(city).getFirst().get("emeralds"));
        var legacy=saved.copy();legacy.remove("marketCities");legacy.remove("nextMarketDecision");legacy.remove("trades");
        var upgraded=EmeraldEconomyState.fromNbt(legacy,null);assertTrue(upgraded.enabled(city));assertEquals(1200,upgraded.nextDecision(owner));
        assertFalse(upgraded.anyMarketEnabled());assertEquals(0,upgraded.nextMarketDecision(owner));assertTrue(upgraded.marketHistory(city).isEmpty());
    }
    void feedbackReloadKeepsActualResponsesSeparateFromTradesAndLegacySaves() {
        UUID city = new UUID(1, 2);
        var state = new EmeraldEconomyState(); state.traded(city, 10, 16, 2);
        state.recordFeedback(city, 20, 32, 4, "DECLINE");
        state.recordFeedback(city, 21, 16, 2, "WAIT");
        state.recordFeedback(city, 22, 8, 1, "ACCEPT");
        state.recordFeedback(city, 23, 8, 1, "COUNTER");
        state.recordFeedback(city, 24, 8, 1, "SELLER_DECLINE");
        state.recordFeedback(city, 25, 16, 2, "SELLER_WAIT");
        state.recordFeedback(city, 26, 16, 2, "SELLER_ACCEPT");
        var saved = state.writeNbt(new NbtCompound(), null);
        var loaded = EmeraldEconomyState.fromNbt(saved, null);
        assertEquals(state.marketFeedback(city), loaded.marketFeedback(city));
        assertEquals(7, loaded.marketFeedback(city).size());
        assertEquals(java.util.List.of("DECLINE", "WAIT", "ACCEPT", "COUNTER", "SELLER_DECLINE", "SELLER_WAIT", "SELLER_ACCEPT"),
                loaded.marketFeedback(city).stream().map(row -> row.get("outcome")).toList());
        assertEquals("DECLINE", loaded.marketFeedback(city).getFirst().get("outcome"));
        assertEquals(java.util.Set.of("tick", "carrots", "emeralds", "outcome", "termsOrigin"), loaded.marketFeedback(city).getFirst().keySet());
        assertEquals(state.marketHistory(city), loaded.marketHistory(city));
        assertEquals(1, loaded.marketHistory(city).size(), "counteroffers and participant responses are not actual settlement");
        var legacy = saved.copy(); legacy.remove("quoteFeedback");
        var old = EmeraldEconomyState.fromNbt(legacy, null);
        assertTrue(old.marketFeedback(city).isEmpty()); assertEquals(state.marketHistory(city), old.marketHistory(city));
        assertEquals(1, old.writeNbt(new NbtCompound(), null).getInt("schema"));
    }
    void feedbackIsBoundedCityScopedAndRejectsInvalidRecords() {
        UUID city = new UUID(1, 2), other = new UUID(3, 4);
        var state = new EmeraldEconomyState(); state.recordFeedback(city, 0, 16, 1, "DECLINE");
        for (int tick = 1; tick <= 64; tick++) state.recordFeedback(other, tick, 8, 1, "WAIT");
        var saved = state.writeNbt(new NbtCompound(), null);
        assertEquals(64, saved.getList("quoteFeedback", 10).size());
        var loaded = EmeraldEconomyState.fromNbt(saved, null);
        assertTrue(loaded.marketFeedback(city).isEmpty()); assertEquals(8, loaded.marketFeedback(other).size());
        assertEquals(57L, loaded.marketFeedback(other).getFirst().get("tick"));
        assertEquals(64L, loaded.marketFeedback(other).getLast().get("tick"));
        assertTrue(loaded.marketHistory(other).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> loaded.recordFeedback(city, 65, 8, 1, "TOO_EXPENSIVE"));
        assertThrows(IllegalArgumentException.class, () -> loaded.recordFeedback(city, 65, 0, 1, "DECLINE"));
        assertThrows(IllegalArgumentException.class, () -> loaded.recordFeedback(city, -1, 8, 1, "WAIT"));
        assertEquals(saved, loaded.writeNbt(new NbtCompound(), null));
    }
}
