package dev.zyzy.jev.city.durability;

import java.util.*;

/** Fixed obligations precede old boot reproofs. A cancelled predecessor must
 * not occupy the only owner while its real, active successor waits in a queue. */
public final class FoodActiveChildPickupDeathRecoveryOrder {
    private FoodActiveChildPickupDeathRecoveryOrder() { }
    public static List<UUID> pending(FoodTransactionJournalIndex index) {
        Objects.requireNonNull(index);
        return index.childPickups().values().stream().filter(p->p.death()!=null&&!index.childDeathVerifiedCurrent(p.plan().transactionId()))
                .sorted(Comparator.comparingInt((FoodTransactionJournalIndex.ChildPickup p)->p.death().seal()==null?0:1)
                        .thenComparingLong(p->p.death().plan().requiredWalSequence()).thenComparing(p->p.plan().transactionId()))
                .map(p->p.plan().transactionId()).toList();
    }
}
