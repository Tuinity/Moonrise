package ca.spottedleaf.moonrise.compat.lithium;

import net.caffeinemc.mods.lithium.common.block.entity.TickingBlockEntityWrapper;
import net.caffeinemc.mods.lithium.common.world.chunk.ChunkStatusTracker;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.TickingBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

public final class LithiumHooks {
    private LithiumHooks() {}

    public static void onChunkInaccessible(final ServerLevel serverLevel, final ChunkPos pos) {
        ChunkStatusTracker.onChunkInaccessible(serverLevel, pos);
    }

    public static void onChunkAccessible(final ServerLevel serverLevel, final LevelChunk chunk) {
        ChunkStatusTracker.onChunkAccessible(serverLevel, chunk);
    }

    /**
     * Called before ticking a block entity ticker in place of Lithium's injection into the vanilla block entity
     * tick loop, which Moonrise replaces. Records the tick time Lithium uses for sleeping hoppers.
     *
     * @return whether the ticker is sleeping, in which case its tick is a no-op and may be skipped
     */
    public static boolean beforeBlockEntityTick(final TickingBlockEntity ticker, final long gameTime) {
        if (ticker instanceof TickingBlockEntityWrapper wrapper) {
            wrapper.lithium$setLastTickTime(gameTime);
            return wrapper.lithium$isSleeping();
        }
        return false;
    }
}
