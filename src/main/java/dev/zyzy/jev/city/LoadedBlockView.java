package dev.zyzy.jev.city;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.fluid.FluidState;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockView;
import net.minecraft.world.chunk.WorldChunk;

/** Immediate server-thread view for one bounded read/raycast; never retained or sent asynchronously. */
public final class LoadedBlockView implements BlockView {
    private final ServerWorld world;
    private boolean complete = true;

    public LoadedBlockView(ServerWorld world) { this.world = world; }

    public boolean complete() { return complete; }

    private WorldChunk loadedChunk(BlockPos pos) {
        // isChunkLoaded rejects a stale cache entry whose holder is no longer FULL.
        // getWorldChunk is nonblocking and never creates/refreshes an UNKNOWN ticket.
        if (!isOutOfHeightLimit(pos) && world.isChunkLoaded(pos)) {
            WorldChunk chunk = world.getChunkManager().getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk != null) return chunk;
        }
        complete = false;
        return null;
    }

    @Override public BlockEntity getBlockEntity(BlockPos pos) {
        WorldChunk chunk = loadedChunk(pos);
        // WorldChunk's default CHECK can read its own saved block-entity NBT; it does not load a chunk.
        return chunk == null ? null : chunk.getBlockEntity(pos);
    }

    @Override public BlockState getBlockState(BlockPos pos) {
        WorldChunk chunk = loadedChunk(pos);
        return chunk == null ? Blocks.BARRIER.getDefaultState() : chunk.getBlockState(pos);
    }

    @Override public FluidState getFluidState(BlockPos pos) {
        WorldChunk chunk = loadedChunk(pos);
        return chunk == null ? Blocks.BARRIER.getDefaultState().getFluidState() : chunk.getFluidState(pos);
    }

    @Override public int getHeight() { return world.getHeight(); }
    @Override public int getBottomY() { return world.getBottomY(); }
}
