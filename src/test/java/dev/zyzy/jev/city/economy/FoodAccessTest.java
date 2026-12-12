package dev.zyzy.jev.city.economy;

import java.util.List;
import java.util.UUID;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoodAccessTest {
    @Test void arrivalsAndBlockedGrantsRevisitWithoutForcingAnyone() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.FoodAccessChecks","arrivalsAndBlockedGrantsRevisitWithoutForcingAnyone");
    }
    @Test void onlyCurrentRequestCanRecordAQuoteAndRealFood() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.FoodAccessChecks","onlyCurrentRequestCanRecordAQuoteAndRealFood");
    }
    @Test void anotherPersonsPlanCannotResolveMyRequest() throws Throwable {
        EmeraldCodecTestRuntime.run("dev.zyzy.jev.city.economy.FoodAccessChecks","anotherPersonsPlanCannotResolveMyRequest");
    }
}

class FoodAccessChecks {
    void arrivalsAndBlockedGrantsRevisitWithoutForcingAnyone() {
        state.enable(town,true);
        state.defer(town,31125);
        state.reviewFood(town,25134,EmeraldLaborState.FoodTrigger.UNAVAILABLE);
        assertEquals(25234,state.next(town));
        state.reviewFood(town,25151,EmeraldLaborState.FoodTrigger.ARRIVED);
        assertEquals(25171,state.next(town));
        assertTrue(state.publicRequests(town).isEmpty());
        assertTrue(state.grants(town).isEmpty());
        assertNull(state.foodRequest(town,bram,25171));
        state.express(town,bram,"ASK_PUBLIC",25172);
        assertNotNull(state.foodRequest(town,bram,25172));
        assertNull(state.foodRequest(town,bram,49172));
        assertEquals(1,state.foodAccess(town,25173,1,null).get("deferredResidents"));
        assertTrue(EmeraldLaborService.quotePreviewAllowed("choice.foodRequestOffer"));
        assertTrue(EmeraldLaborService.quotePreviewAllowed("choice.contactOffer"));
        assertFalse(EmeraldLaborService.quotePreviewAllowed("choice.successionOffer"));
        assertFalse(EmeraldLaborService.quotePreviewAllowed("choice.privateSeedOffer"));
    }
    void onlyCurrentRequestCanRecordAQuoteAndRealFood() {
        state.enable(town,true);
        var old=state.express(town,bram,"ASK_PUBLIC",20);
        var ask=state.express(town,bram,"ASK_PUBLIC",30);
        var other=state.express(town,sage,"ASK_PUBLIC",31);
        assertFalse(state.foodOutcome(old.id(),town,bram,32,"TRADED",1,1,"settled"));
        assertFalse(state.foodOutcome(ask.id(),town,sage,32,"GRANTED",1,0,"delivered"));
        assertTrue(state.foodOutcome(ask.id(),town,bram,40,"QUOTED",2,2,"buyer-replied"));
        assertEquals(2,state.foodAccess(town,41,0,null).get("activeFoodRequests"));
        assertTrue(state.foodOutcome(ask.id(),town,bram,42,"TRADED",1,1,"settled"));
        var restored=EmeraldLaborState.fromNbt(state.writeNbt(new NbtCompound(),null),null);
        assertEquals(1,restored.foodAccess(town,43,0,null).get("activeFoodRequests"));
        assertEquals("TRADED",restored.publicRequest(ask.id()).response());
        assertEquals("UNOBSERVED",restored.publicRequest(other.id()).response());
        assertFalse(restored.foodOutcome(ask.id(),town,bram,44,"FAILED",1,1,"stale"));
        assertTrue(restored.foodOutcome(ask.id(),town,bram,45,"ATE",0,0,"meal-observed"));
        assertEquals("ATE",restored.publicRequest(ask.id()).response());
        assertFalse(restored.foodAccess(town,46,0,null).containsKey("uncoveredToday"));
    }
    static void initializeRegistries() { SharedConstants.createGameVersion(); Bootstrap.initialize(); }
    private final UUID town=UUID.randomUUID(), bram=UUID.randomUUID(), sage=UUID.randomUUID();
    private final EmeraldLaborState state=new EmeraldLaborState();
    void anotherPersonsPlanCannotResolveMyRequest() {
        state.enable(town,true);
        var first=state.express(town,sage,"ASK_PUBLIC",25053);
        var second=state.express(town,bram,"ASK_PUBLIC",25095);
        state.observedRequests(List.of(first.id(),second.id()),"PLANNED",25134);
        assertEquals("UNOBSERVED",state.publicRequest(second.id()).response());
    }
}
