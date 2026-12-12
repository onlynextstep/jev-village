package dev.zyzy.jev.memory;

/** Immutable current-target summary. No entity references or identity table. */
public record MemorySnapshot(String personality, double bravery, double aggression,
                             int relationship, int reputation, double strength,
                             double danger, double tolerance, boolean wary) {
    public static MemorySnapshot neutral() {
        return new MemorySnapshot("BALANCED", .5, .5, 0, 0, 0, 0, .675, false);
    }
}
