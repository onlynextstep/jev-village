package dev.zyzy.jev.city;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CityFoodDemandTest {
    private CityFoodDemand known(int publicCarrots) { return new CityFoodDemand(20,0,publicCarrots,0,0,true); }
    @Test void twoAndFourDayEdgesPreserveTheMiddleStateWithoutOscillation() {
        assertEquals(40,known(0).warning());assertEquals(80,known(0).target());
        assertTrue(known(39).nextReplenishing(false));
        assertFalse(known(40).nextReplenishing(false));assertTrue(known(40).nextReplenishing(true));
        assertFalse(known(79).nextReplenishing(false));assertTrue(known(79).nextReplenishing(true));
        assertFalse(known(80).nextReplenishing(true));
        boolean running=false;
        for(int stock:new int[]{39,45,70,79}){running=known(stock).nextReplenishing(running);assertTrue(running);}
        running=known(80).nextReplenishing(running);assertFalse(running);
        assertFalse(known(60).nextReplenishing(running));assertTrue(known(39).nextReplenishing(running));
    }
    @Test void unknownCannotInventAZeroOrOverrideThePersistedHysteresis() {
        for(var demand:new CityFoodDemand[]{new CityFoodDemand(20,0,0,0,0,false),
                new CityFoodDemand(10,10,100,0,0,false),new CityFoodDemand(0,20,0,0,0,false)}) {
            assertFalse(demand.nextReplenishing(false));assertTrue(demand.nextReplenishing(true));
        }
        assertTrue(known(0).nextReplenishing(false));
        assertFalse(new CityFoodDemand(0,0,4,0,0,true).nextReplenishing(true));
    }
    @Test void privateFoodIsNotPublicReserveUntilActuallyTransferred() {
        var before=new CityFoodDemand(20,0,30,40,20,true);
        var afterTransfer=new CityFoodDemand(20,0,50,20,20,true);
        assertEquals(30,before.effectiveReserve());assertEquals(50,afterTransfer.effectiveReserve());
        assertEquals(before.aggregateAfterPending(),afterTransfer.aggregateAfterPending());
        var afterEating=new CityFoodDemand(20,0,30,20,0,true);
        assertEquals(before.effectiveReserve(),afterEating.effectiveReserve());
        assertEquals(0,new CityFoodDemand(20,0,0,2,20,true).effectiveReserve());
        assertFalse(known(50).nextReplenishing(false));
        assertTrue(new CityFoodDemand(20,0,50,0,20,true).nextReplenishing(false));
    }
    @Test void privateAbundanceDoesNotCoverAnEmptyResidentOrStopPublicProduction() {
        var demand=new CityFoodDemand(3,0,0,0,1,true,0,0,0,13,1);
        assertEquals(0,demand.effectiveReserve());
        assertEquals(12,demand.aggregateAfterPending());
        assertEquals(1,demand.pendingResidentsWithoutOwnMeal());assertEquals(1,demand.minimumUncoveredMeals());
        assertTrue(demand.nextReplenishing(false));
        var unknownDistribution=new CityFoodDemand(3,0,12,0,1,true,0,0,12,13);
        assertNull(unknownDistribution.pendingResidentsWithoutOwnMeal());assertNull(unknownDistribution.minimumUncoveredMeals());
        assertTrue(unknownDistribution.nextReplenishing(false));
        assertTrue(new CityFoodDemand(3,0,12,0,1,true,0,0,12,13,1).nextReplenishing(false));
        assertFalse(new CityFoodDemand(3,0,12,0,1,true,0,0,12,13,0).nextReplenishing(true));
    }
    @Test void invalidOrInconsistentCountsCannotBecomeACompleteObservation() {
        assertThrows(IllegalArgumentException.class,()->new CityFoodDemand(-1,0,0,0,0,true));
        assertThrows(IllegalArgumentException.class,()->new CityFoodDemand(129,0,0,0,0,true));
        assertThrows(IllegalArgumentException.class,()->new CityFoodDemand(128,1,0,0,0,false));
        assertThrows(IllegalArgumentException.class,()->new CityFoodDemand(1,1,0,0,0,true));
        assertThrows(IllegalArgumentException.class,()->new CityFoodDemand(1,0,-1,0,0,true));
        assertThrows(IllegalArgumentException.class,()->new CityFoodDemand(1,0,13825,0,0,true));
        assertThrows(IllegalArgumentException.class,()->new CityFoodDemand(1,0,0,513,0,true));
        assertThrows(IllegalArgumentException.class,()->new CityFoodDemand(1,0,0,0,2,true));
        assertThrows(IllegalArgumentException.class,()->new CityFoodDemand(3,0,0,0,1,true,0,0,0,13,2));
        assertThrows(IllegalArgumentException.class,()->new CityFoodDemand(Integer.MAX_VALUE,0,0,0,0,true));
        var maximum=new CityFoodDemand(128,0,13824,65536,0,true);
        assertEquals(13824,maximum.effectiveReserve());assertEquals(512,maximum.target());
    }
}
