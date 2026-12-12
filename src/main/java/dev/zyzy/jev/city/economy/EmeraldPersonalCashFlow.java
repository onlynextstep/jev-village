package dev.zyzy.jev.city.economy;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.server.world.ServerWorld;
import static dev.zyzy.jev.city.economy.EmeraldAccountRegistryState.*;

/** The current actor's recorded settled cash flow, never another balance or future income. */
final class EmeraldPersonalCashFlow {
    static final String MEANING="Cumulative recorded settled Emerald cash flow, including recorded capital, wages and trades; not profit, balance or future income. Initial inventory is not inferred.";
    private EmeraldPersonalCashFlow() { }

    static Map<String,Object> observe(ServerWorld world,Account account,UUID subject) {
        requireSubject(account,subject);
        // Retain the existing current-save, loaded custody and food-lock checks before reading history.
        EmeraldAccountService.paymentInventory(world,account);
        return facts(account,subject,()->EmeraldPaymentState.lookup(world));
    }
    static Map<String,Object> facts(Account account,UUID subject,Supplier<EmeraldPaymentState> readHistory) {
        requireSubject(account,subject);
        var history=readHistory.get();
        // lookup rejects an existing unreadable file. Null here means confirmed no history.
        var totals=history==null?new EmeraldPaymentState.Totals(0,0):history.totals(account.accountId());
        var facts=new LinkedHashMap<String,Object>();
        facts.put("subjectResidentId",subject.toString());facts.put("accountId",account.accountId().toString());
        facts.put("income",totals.income());facts.put("expense",totals.expense());
        facts.put("history","ordinary-payments-only");facts.put("meaning",MEANING);
        return Collections.unmodifiableMap(facts);
    }
    private static void requireSubject(Account account,UUID subject) {
        if(account==null||subject==null||account.kind()!=Kind.PERSONAL
                ||!subject.equals(account.residentId())||!subject.equals(account.ownerId()))
            throw new IllegalArgumentException("enterprise-cash-flow-personal-subject");
    }
}
