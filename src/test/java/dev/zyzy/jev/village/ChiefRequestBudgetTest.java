package dev.zyzy.jev.village;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ChiefRequestBudgetTest {
    @Test void defaultAndExplicitUnlimitedAllowNoRequestCountLimit() {
        for(String raw:new String[]{null,""," ","0","unlimited"," UNLIMITED "})
            assertEquals(0,ChiefRequestBudget.parse(raw));
        assertEquals(Integer.MAX_VALUE-1,ChiefRequestBudget.remaining(0,0));
        assertEquals(Integer.MAX_VALUE-1,ChiefRequestBudget.remaining(0,4096));
    }
    @Test void extendedExperimentMustBeExplicitAndStaysBounded() {
        assertEquals(3,ChiefRequestBudget.parse("3"));
        assertEquals(256,ChiefRequestBudget.parse("256"));
        assertEquals(512,ChiefRequestBudget.parse("512"));
        assertEquals(512,ChiefRequestBudget.parse("513"));
        assertEquals(512,ChiefRequestBudget.parse(" 512 "));
    }
    @Test void invalidOrOverflowedConfigurationDoesNotMasqueradeAsUnlimited() {
        for(String raw:new String[]{"-2","2147483648","NaN","8.5"})
            assertEquals(1,ChiefRequestBudget.parse(raw));
    }
    @Test void restoredFiniteAllowanceStillCountsUnacknowledgedReservations() {
        assertEquals(2,ChiefRequestBudget.remaining(24,22));
        assertEquals(0,ChiefRequestBudget.remaining(24,24));
        assertEquals(0,ChiefRequestBudget.remaining(24,25));
        assertEquals(0,ChiefRequestBudget.remaining(1,1));
        assertThrows(IllegalArgumentException.class,()->ChiefRequestBudget.remaining(-1,0));
        assertThrows(IllegalArgumentException.class,()->ChiefRequestBudget.remaining(0,-1));
    }
}
