package dev.zyzy.jev.perception;

import dev.zyzy.jev.memory.MemorySnapshot;
import java.util.UUID;

/** Server-thread bridge to entity-owned persistent state; providers receive only the snapshot. */
public interface PillagerMemoryAccess {
    MemorySnapshot jev$memory(UUID target);
    void jev$rememberAttack(UUID attacker);
    void jev$forgetIndividual();
}
