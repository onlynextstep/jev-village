package dev.zyzy.jev.city.economy;

import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.World;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Small, newest-first pages. No snapshot is stored and no candidate list is built for an observer. */
final class LaborReport {
    private static final int PAGE_SIZE = 2;
    private static final List<String> EVENT_FIELDS = List.of(
            "sequence", "eventTick", "stage", "operation", "status", "action", "phase", "choice",
            "contract", "actor", "buyerOwner", "mealsAtTrade", "pendingMealAtTrade", "requestId",
            "movedCarrots", "movedEmeralds", "actualGross", "actuallyMoved", "deliveryActivity", "wage");

    private LaborReport() { }

    static Map<String, Object> read(ServerWorld world, String section, int page) {
        if (world.getRegistryKey() != World.OVERWORLD) throw new IllegalStateException("economy-overworld-only");
        if (section.equals("events")) {
            var events = EmeraldLaborService.recentEvents(world).stream().map(LaborReport::compact).toList();
            return page("eventsThisBoot", events, page);
        }
        var state = EmeraldLaborState.lookup(world);
        List<Map<String, Object>> contracts = state == null ? List.of()
                : state.contracts().stream().map(EmeraldLaborState.Contract::view).toList();
        return page("contracts", contracts, page);
    }

    static Map<String, Object> compact(Map<String, Object> event) {
        var row = new LinkedHashMap<String, Object>();
        for (String key : EVENT_FIELDS) {
            Object value = event.get(key);
            if (value instanceof String s && s.length() <= 128 || value instanceof Number || value instanceof Boolean)
                row.put(key, value);
        }
        return row;
    }

    static Map<String, Object> page(String field, List<Map<String, Object>> rows, int page) {
        int pages = Math.max(1, Math.ceilDiv(rows.size(), PAGE_SIZE));
        if (page < 1 || page > pages) throw new IllegalArgumentException("economy-last-page-" + pages);
        int end = rows.size() - (page - 1) * PAGE_SIZE;
        var items = rows.subList(Math.max(0, end - PAGE_SIZE), end).reversed();
        return Map.of("page", page, "pages", pages, field, List.copyOf(items));
    }
}
