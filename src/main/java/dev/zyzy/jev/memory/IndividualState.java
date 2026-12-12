package dev.zyzy.jev.memory;

import java.util.*;

/** Entity-owned, server-thread-only bounded domain state. No Minecraft references. */
public final class IndividualState {
    public static final int SOCIAL_CAPACITY = 8, MEMORY_CAPACITY = 16;
    public static final long SOCIAL_TTL = 36_000, MEMORY_TTL = 12_000;
    enum Personality { CAUTIOUS, BALANCED, BOLD }
    record Social(UUID subject, int score, long occurred, long expires) {}
    record Memory(UUID subject, double strength, long occurred, long expires) {}
    private final UUID owner;
    Personality personality;
    double bravery, aggression;
    final Map<UUID, Social> relationships = new HashMap<>(), reputations = new HashMap<>();
    final Map<UUID, Memory> memories = new HashMap<>();
    private long observedTick = -1;
    private final LinkedHashSet<String> diagnostics = new LinkedHashSet<>();

    private IndividualState(UUID owner) {
        this.owner = Objects.requireNonNull(owner);
        int kind = Math.floorMod(owner.getMostSignificantBits() ^ owner.getLeastSignificantBits(), 3);
        personality = Personality.values()[kind];
        bravery = aggression = .25 + .25 * kind;
    }
    public static IndividualState defaults(UUID owner) { return new IndividualState(owner); }
    public UUID owner() { return owner; }
    public void attacked(UUID subject, long now) {
        prune(now);
        if (subject == null || subject.equals(owner)) return;
        if (now < 0 || now > Long.MAX_VALUE - SOCIAL_TTL) { note("invalid-clock"); return; }
        var relationship = relationships.get(subject);
        var reputation = reputations.get(subject);
        var memory = memories.get(subject);
        relationships.put(subject, new Social(subject, Math.max(-100, (relationship == null ? 0 : relationship.score) - 15), now, now + SOCIAL_TTL));
        reputations.put(subject, new Social(subject, Math.min(100, (reputation == null ? 0 : reputation.score) + 20), now, now + SOCIAL_TTL));
        memories.put(subject, new Memory(subject, Math.min(1, (memory == null ? 0 : memory.strength) + .35), now, now + MEMORY_TTL));
        trim();
    }
    public void prune(long now) {
        if (now < 0 || observedTick >= 0 && now < observedTick) {
            relationships.clear(); reputations.clear(); memories.clear(); note("clock-rollback");
        }
        observedTick = now;
        relationships.values().removeIf(e -> !validTime(e.occurred, e.expires, now, SOCIAL_TTL));
        reputations.values().removeIf(e -> !validTime(e.occurred, e.expires, now, SOCIAL_TTL));
        memories.values().removeIf(e -> !validTime(e.occurred, e.expires, now, MEMORY_TTL));
    }
    public MemorySnapshot snapshot(UUID target, long now) {
        prune(now);
        Social relationship = relationships.get(target), reputation = reputations.get(target);
        Memory memory = memories.get(target);
        int relation = relationship == null ? 0 : relationship.score;
        int rep = reputation == null ? 0 : reputation.score;
        double strength = memory == null ? 0 : memory.strength;
        double danger = memory == null ? 0 : .60 * strength + .30 * rep / 100 + .10 * Math.max(0, -relation) / 100;
        double tolerance = .45 + .35 * bravery + .10 * aggression + switch (personality) {
            case CAUTIOUS -> -.10; case BALANCED -> 0; case BOLD -> .10;
        };
        return new MemorySnapshot(personality.name(), bravery, aggression, relation, rep, strength,
                danger, tolerance, target != null && memory != null && danger >= tolerance);
    }
    public String diagnostic() { return diagnostics.isEmpty() ? "ok" : String.join(",", diagnostics); }
    void note(String reason) { if (diagnostics.size() < 8) diagnostics.add(reason); }
    static boolean validTime(long occurred, long expires, long now, long ttl) {
        return occurred >= 0 && now >= occurred && expires > occurred && expires - occurred <= ttl && now < expires;
    }
    void trim() {
        trimSocial(relationships); trimSocial(reputations);
        while (memories.size() > MEMORY_CAPACITY) {
            Memory oldest = memories.values().stream().min(Comparator.comparingLong(Memory::occurred)
                    .thenComparing(e -> e.subject.toString())).orElseThrow();
            memories.remove(oldest.subject);
        }
    }
    private static void trimSocial(Map<UUID, Social> values) {
        while (values.size() > SOCIAL_CAPACITY) {
            Social oldest = values.values().stream().min(Comparator.comparingLong(Social::occurred)
                    .thenComparing(e -> e.subject.toString())).orElseThrow();
            values.remove(oldest.subject);
        }
    }
}
