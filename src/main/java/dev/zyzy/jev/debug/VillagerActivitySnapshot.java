package dev.zyzy.jev.debug;

import dev.zyzy.jev.ai.Action;

/** Current controller state. IDLE means no Jev action, not that vanilla AI is idle. */
public record VillagerActivitySnapshot(Action action, String provider, boolean initialized) {
    public static final VillagerActivitySnapshot UNAVAILABLE =
            new VillagerActivitySnapshot(Action.IDLE, "unknown", false);
}
