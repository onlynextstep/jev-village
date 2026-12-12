package dev.zyzy.jev.city.economy;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class LaborReportTest {
    @Test void keepsNewestReceiptsTogetherAndDoesNotDuplicateTheLastOne() {
        Map<String, Object> a = Map.of("id", "a"), b = Map.of("id", "b"), c = Map.of("id", "c");
        var rows = List.of(a, b, c);
        assertEquals(List.of(c, b), LaborReport.page("contracts", rows, 1).get("contracts"));
        assertEquals(List.of(a), LaborReport.page("contracts", rows, 2).get("contracts"));
        assertThrows(IllegalArgumentException.class, () -> LaborReport.page("contracts", rows, 3));
        assertEquals(List.of(), LaborReport.page("contracts", List.of(), 1).get("contracts"));
    }

    @Test void publicSaleCanBeMatchedToAPersonWithoutDumpingTheModelContext() {
        var row = LaborReport.compact(Map.of("buyerOwner", "a", "mealsAtTrade", 2,
                "status", "traded", "movedEmeralds", 1, "privateContext", "x".repeat(50_000)));
        assertEquals(Map.of("buyerOwner", "a", "mealsAtTrade", 2, "status", "traded", "movedEmeralds", 1), row);
    }
}
