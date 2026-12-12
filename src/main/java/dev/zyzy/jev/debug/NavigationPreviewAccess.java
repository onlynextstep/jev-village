package dev.zyzy.jev.debug;

import java.util.function.Supplier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3i;

/** Server-thread path previews preserve the running navigator's target and timeout bookkeeping. */
public interface NavigationPreviewAccess {
    record Snapshot(BlockPos target,int distance,Vec3i lastNode,long nodeTicks,double nodeTimeout,boolean nearStart) { }
    Snapshot jev$navigationPreviewSnapshot();
    <T> T jev$withNavigationPreview(Supplier<T> preview);
}
