package dev.zyzy.jev.perception;

/** Server event bridge; never exposes damage-source or attacker references to a provider. */
public interface PillagerPerceptionAccess {
    void jev$recordAttack();
    void jev$clearPerception();
}
