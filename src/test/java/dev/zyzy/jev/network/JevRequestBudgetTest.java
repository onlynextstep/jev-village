package dev.zyzy.jev.network;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class JevRequestBudgetTest {
    @Test void absentZeroOrUnlimitedSelectsUnlimitedAndFiniteValuesKeepTheirMeaning() {
        for (String configured : new String[]{null, "", "  ", "0", " unlimited ", "UNLIMITED"})
            assertEquals(0, JevRequestBudget.parse(configured));
        assertEquals(1, JevRequestBudget.parse("1"));
        assertEquals(40, JevRequestBudget.parse(" 40 "));
        assertEquals(512, JevRequestBudget.parse("512"));
    }
    @Test void invalidOrNegativeConfigurationNeverSilentlyGrantsUnlimited() {
        for (String configured : new String[]{"-1", "513", "unlimitedly", "NaN", "999999999999"})
            assertThrows(IllegalArgumentException.class, () -> JevRequestBudget.parse(configured));
    }
}
