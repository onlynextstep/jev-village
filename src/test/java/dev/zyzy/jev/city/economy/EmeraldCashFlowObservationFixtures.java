package dev.zyzy.jev.city.economy;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Maximum-width synthetic values for HTTP encoding only, never runtime money or history. */
final class EmeraldCashFlowObservationFixtures {
    private EmeraldCashFlowObservationFixtures() { }
    static Map<String,Object> full(UUID subject) {
        var account=EmeraldAccountRegistryState.Account.personal(UUID.randomUUID(),subject,null);
        var flow=new LinkedHashMap<>(EmeraldPersonalCashFlow.facts(account,subject,()->null));
        flow.put("income",Long.MAX_VALUE);flow.put("expense",Long.MAX_VALUE);
        return Collections.unmodifiableMap(flow);
    }
}
