package ca.spottedleaf.moonrise.mixin.chunk_system;

import ca.spottedleaf.concurrentutil.map.concurrent.longs.ConcurrentChainedLong2ReferenceHashTable;
import ca.spottedleaf.concurrentutil.util.Priority;
import ca.spottedleaf.moonrise.common.PlatformHooks;
import ca.spottedleaf.moonrise.common.util.CoordinateUtils;
import ca.spottedleaf.moonrise.common.util.TickThread;
import ca.spottedleaf.moonrise.common.util.WorldUtil;
import ca.spottedleaf.moonrise.patches.chunk_system.level.ChunkSystemServerLevel;
import ca.spottedleaf.moonrise.patches.chunk_system.level.chunk.ChunkSystemLevelChunk;
import ca.spottedleaf.moonrise.patches.chunk_system.scheduling.ChunkHolderManager;
import ca.spottedleaf.moonrise.patches.chunk_system.scheduling.ChunkTaskScheduler;
import ca.spottedleaf.moonrise.patches.chunk_system.scheduling.NewChunkHolder;
import ca.spottedleaf.moonrise.patches.chunk_system.world.ChunkSystemServerChunkCache;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.ChunkResult;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LightChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.storage.SavedDataStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.io.IOException;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

@Mixin(ServerChunkCache.class)
abstract class ServerChunkCacheMixin extends ChunkSource implements ChunkSystemServerChunkCache {

    @Shadow
    @Final
    public ServerChunkCache.MainThreadExecutor mainThreadProcessor;


    @Shadow
    @Final
    public ServerLevel level;

    @Shadow
    @Final
    private SavedDataStorage savedDataStorage;

    @Shadow
    @Final
    private Set<ChunkHolder> chunkHoldersToBroadcast;

    @Shadow
    private void clearCache() {
        throw new UnsupportedOperationException("Implemented via mixin");
    }

    @Unique
    private final ConcurrentChainedLong2ReferenceHashTable<LevelChunk> fullChunks = ConcurrentChainedLong2ReferenceHashTable.createWithCapacity(ConcurrentChainedLong2ReferenceHashTable.defaultCapacity(), 0.25f);

    // advanced whenever Vanilla clears its last chunk cache, and after the ticket purge
    @Unique
    private long chunkCacheEpoch;

    @Override
    public final void moonrise$setFullChunk(final int chunkX, final int chunkZ, final LevelChunk chunk) {
        final long key = CoordinateUtils.getChunkKey(chunkX, chunkZ);
        if (chunk == null) {
            this.fullChunks.remove(key);
        } else {
            this.fullChunks.put(key, chunk);
        }
    }

    @Override
    public final LevelChunk moonrise$getFullChunkIfLoaded(final int chunkX, final int chunkZ) {
        return this.fullChunks.get(CoordinateUtils.getChunkKey(chunkX, chunkZ));
    }

    @Override
    public final void moonrise$chunkHolderUnload(final NewChunkHolder chunkHolder) {
        this.chunkHoldersToBroadcast.remove(chunkHolder.vanillaChunkHolder);
    }

    /**
     * Vanilla's getChunkFutureMainThread, which every loading getChunk and getChunkFuture goes through, holds the
     * requested chunk with an unknown ticket at the requested status's level.
     */
    @Unique
    private void addUnknownTicket(final int chunkX, final int chunkZ, final ChunkStatus toStatus) {
        ((ChunkSystemServerLevel)this.level).moonrise$getChunkTaskScheduler().chunkHolderManager
            .addTicketAtLevel(TicketType.UNKNOWN, CoordinateUtils.getChunkKey(chunkX, chunkZ), ChunkLevel.byStatus(toStatus), null);
    }

    /**
     * Vanilla adds an unknown ticket on every loading getChunk call that misses its last chunk cache, which is
     * cleared every tick, even when the chunk is already loaded. Only add it once per chunk until the cache would
     * have been cleared.
     */
    @Unique
    private void addUnknownTicket(final NewChunkHolder chunkHolder, final ChunkStatus toStatus) {
        // epoch and level in one field, so that a reader never sees the epoch of one add with the level of another
        final long key = (this.chunkCacheEpoch << 8) | (long)ChunkLevel.byStatus(toStatus);
        if (chunkHolder.lastUnknownTicket == key) {
            return;
        }
        chunkHolder.lastUnknownTicket = key;
        this.addUnknownTicket(chunkHolder.chunkX, chunkHolder.chunkZ, toStatus);
    }

    /**
     * @reason Track when Vanilla's last chunk cache is cleared, see {@link #addUnknownTicket}
     * @author Owen1212055
     */
    @Inject(
            method = "clearCache",
            at = @At("HEAD")
    )
    private void advanceChunkCacheEpoch(final CallbackInfo ci) {
        ++this.chunkCacheEpoch;
    }

    /**
     * @reason The purge expires the unknown tickets added before it. Vanilla's last chunk cache only holds 4
     *         chunks and is cleared whenever the ticket updates after the purge change anything, so a chunk read
     *         again later in the tick almost always gets a new unknown ticket, see {@link #addUnknownTicket}
     * @author Owen1212055
     */
    @Inject(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/TicketStorage;purgeStaleTickets(Lnet/minecraft/server/level/ChunkMap;)V",
                    shift = At.Shift.AFTER
            )
    )
    private void advanceChunkCacheEpochOnPurge(final BooleanSupplier haveTime, final boolean tickChunks, final CallbackInfo ci) {
        ++this.chunkCacheEpoch;
    }

    @Unique
    private ChunkAccess syncLoad(final int chunkX, final int chunkZ, final ChunkStatus toStatus) {
        final ChunkTaskScheduler chunkTaskScheduler = ((ChunkSystemServerLevel)this.level).moonrise$getChunkTaskScheduler();
        final CompletableFuture<ChunkAccess> completable = new CompletableFuture<>();
        this.addUnknownTicket(chunkX, chunkZ, toStatus);
        chunkTaskScheduler.scheduleChunkLoad(
                chunkX, chunkZ, toStatus, true, Priority.BLOCKING,
                completable::complete
        );

        if (!completable.isDone() && chunkTaskScheduler.hasShutdown()) {
            throw new IllegalStateException(
                "Chunk system has shut down, cannot process chunk requests in world '" + WorldUtil.getWorldName(this.level) + "' at "
                    + "(" + chunkX + "," + chunkZ + ") status: " + toStatus
            );
        }

        if (TickThread.isTickThreadFor(this.level, chunkX, chunkZ)) {
            ChunkTaskScheduler.pushChunkWait(this.level, chunkX, chunkZ);
            this.mainThreadProcessor.managedBlock(completable::isDone);
            ChunkTaskScheduler.popChunkWait();
        }

        final ChunkAccess ret = completable.join();
        if (ret == null) {
            throw new IllegalStateException("Chunk not loaded when requested");
        }

        return ret;
    }

    @Unique
    private ChunkAccess getChunkFallback(final int chunkX, final int chunkZ, final ChunkStatus toStatus,
                                         final boolean load) {
        final ChunkTaskScheduler chunkTaskScheduler = ((ChunkSystemServerLevel)this.level).moonrise$getChunkTaskScheduler();
        final ChunkHolderManager chunkHolderManager = chunkTaskScheduler.chunkHolderManager;

        final NewChunkHolder currentChunk = chunkHolderManager.getChunkHolder(CoordinateUtils.getChunkKey(chunkX, chunkZ));

        final ChunkAccess ifPresent = currentChunk == null ? null : currentChunk.getChunkIfPresent(toStatus);

        if (ifPresent != null && (toStatus != ChunkStatus.FULL || currentChunk.isFullChunkReady())) {
            if (load) {
                this.addUnknownTicket(currentChunk, toStatus);
            }
            return ifPresent;
        }

        final PlatformHooks platformHooks = PlatformHooks.get();

        if (platformHooks.hasCurrentlyLoadingChunk() && currentChunk != null) {
            final ChunkAccess loading = platformHooks.getCurrentlyLoadingChunk(currentChunk.vanillaChunkHolder);
            if (loading != null && TickThread.isTickThread()) {
                return loading;
            }
        }

        return load ? this.syncLoad(chunkX, chunkZ, toStatus) : null;
    }

    /**
     * @reason Optimise impl and support new chunk system
     * @author Spottedleaf
     */
    @Override
    @Overwrite
    public ChunkAccess getChunk(final int chunkX, final int chunkZ, final ChunkStatus toStatus,
                                final boolean load) {
        if (toStatus == ChunkStatus.FULL) {
            final LevelChunk ret = this.fullChunks.get(CoordinateUtils.getChunkKey(chunkX, chunkZ));

            if (ret != null) {
                if (load) {
                    this.addUnknownTicket(((ChunkSystemLevelChunk)ret).moonrise$getChunkHolder(), toStatus);
                }
                return ret;
            }

            return load ? this.getChunkFallback(chunkX, chunkZ, toStatus, load) : null;
        }

        return this.getChunkFallback(chunkX, chunkZ, toStatus, load);
    }

    /**
     * @reason Support new chunk system
     * @author Spottedleaf
     */
    @Override
    @Overwrite
    public LevelChunk getChunkNow(final int chunkX, final int chunkZ) {
        final LevelChunk ret = this.fullChunks.get(CoordinateUtils.getChunkKey(chunkX, chunkZ));
        if (!PlatformHooks.get().hasCurrentlyLoadingChunk()) {
            return ret;
        }

        if (ret != null || !TickThread.isTickThread()) {
            return ret;
        }

        final NewChunkHolder holder = ((ChunkSystemServerLevel)this.level).moonrise$getChunkTaskScheduler()
            .chunkHolderManager.getChunkHolder(chunkX, chunkZ);
        if (holder == null) {
            return ret;
        }

        return PlatformHooks.get().getCurrentlyLoadingChunk(holder.vanillaChunkHolder);
    }

    /**
     * @reason Support new chunk system
     * @author Spottedleaf
     */
    @Override
    @Overwrite
    public boolean hasChunk(final int chunkX, final int chunkZ) {
        return this.getChunkNow(chunkX, chunkZ) != null;
    }

    /**
     * @reason Support new chunk system
     * @author Spottedleaf
     */
    @Overwrite
    public CompletableFuture<ChunkResult<ChunkAccess>> getChunkFutureMainThread(final int chunkX, final int chunkZ,
                                                                                final ChunkStatus toStatus,
                                                                                final boolean create) {
        return this.getChunkFutureInternal(chunkX, chunkZ, toStatus, create, false);
    }

    /**
     * @reason Support new chunk system
     * @author Spottedleaf
     */
    @Overwrite
    public CompletableFuture<ChunkResult<ChunkAccess>> getChunkFuture(final int chunkX, final int chunkZ,
                                                                      final ChunkStatus toStatus,
                                                                      final boolean create) {
        if (TickThread.isTickThreadFor(this.level, chunkX, chunkZ)) {
            final CompletableFuture<ChunkResult<ChunkAccess>> ret = this.getChunkFutureInternal(chunkX, chunkZ, toStatus, create, true);
            this.mainThreadProcessor.managedBlock(ret::isDone);
            return ret;
        } else {
            final CompletableFuture<ChunkResult<ChunkAccess>> ret = new CompletableFuture<>();
            ((ChunkSystemServerLevel)this.level).moonrise$getChunkTaskScheduler().scheduleChunkTask(chunkX, chunkZ, () -> {
                ServerChunkCacheMixin.this.getChunkFutureInternal(chunkX, chunkZ, toStatus, create, false).whenComplete((c, t) -> {
                    if (t != null) {
                        ret.completeExceptionally(t);
                    } else {
                        ret.complete(c);
                    }
                });
            });
            return ret;
        }
    }

    @Unique
    public CompletableFuture<ChunkResult<ChunkAccess>> getChunkFutureInternal(final int chunkX, final int chunkZ,
                                                                              final ChunkStatus toStatus,
                                                                              final boolean create, final boolean intendingToBlock) {
        TickThread.ensureTickThread(this.level, chunkX, chunkZ, "Scheduling chunk load off-main");

        if (create) {
            this.addUnknownTicket(chunkX, chunkZ, toStatus);
        }

        final int minLevel = ChunkLevel.byStatus(toStatus);
        final NewChunkHolder chunkHolder = ((ChunkSystemServerLevel)this.level).moonrise$getChunkTaskScheduler().chunkHolderManager.getChunkHolder(chunkX, chunkZ);

        final boolean needsFullScheduling = toStatus == ChunkStatus.FULL && (chunkHolder == null || !chunkHolder.getChunkStatus().isOrAfter(FullChunkStatus.FULL));

        if ((chunkHolder == null || chunkHolder.getTicketLevel() > minLevel || needsFullScheduling) && !create) {
            return ChunkHolder.UNLOADED_CHUNK_FUTURE;
        }

        final ChunkAccess ifPresent = chunkHolder == null ? null : chunkHolder.getChunkIfPresent(toStatus);
        if (needsFullScheduling || ifPresent == null) {
            // schedule
            final CompletableFuture<ChunkResult<ChunkAccess>> ret = new CompletableFuture<>();
            final Consumer<ChunkAccess> complete = (ChunkAccess chunk) -> {
                if (chunk == null) {
                    ret.complete(ChunkHolder.UNLOADED_CHUNK);
                } else {
                    ret.complete(ChunkResult.of(chunk));
                }
            };

            ((ChunkSystemServerLevel)this.level).moonrise$getChunkTaskScheduler().scheduleChunkLoad(
                chunkX, chunkZ, toStatus, true,
                intendingToBlock ? Priority.BLOCKING : Priority.NORMAL,
                complete
            );

            return ret;
        } else {
            // can return now
            return CompletableFuture.completedFuture(ChunkResult.of(ifPresent));
        }
    }

    /**
     * @reason Support new chunk system
     * @author Spottedleaf
     */
    @Override
    @Overwrite
    public LightChunk getChunkForLighting(final int chunkX, final int chunkZ) {
        final NewChunkHolder newChunkHolder = ((ChunkSystemServerLevel)this.level).moonrise$getChunkTaskScheduler().chunkHolderManager.getChunkHolder(chunkX, chunkZ);
        if (newChunkHolder == null) {
            return null;
        }
        return newChunkHolder.getChunkIfPresentUnchecked(ChunkStatus.INITIALIZE_LIGHT.getParent());
    }

    /**
     * @reason Support new chunk system
     * @author Spottedleaf
     */
    @Overwrite
    public boolean runDistanceManagerUpdates() {
        final boolean updated = ((ChunkSystemServerLevel)this.level).moonrise$getChunkTaskScheduler().chunkHolderManager.processTicketUpdates();
        if (updated) {
            this.clearCache();
        }
        return updated;
    }

    /**
     * @reason Support new chunk system
     * @author Spottedleaf
     */
    @Overwrite
    public boolean isPositionTicking(final long los) {
        final NewChunkHolder newChunkHolder = ((ChunkSystemServerLevel)this.level).moonrise$getChunkTaskScheduler().chunkHolderManager.getChunkHolder(los);
        return newChunkHolder != null && newChunkHolder.isTickingReady();
    }

    /**
     * @reason Support new chunk system
     * @author Spottedleaf
     */
    @Override
    @Overwrite
    public void close() throws IOException {
        this.savedDataStorage.close();
        ((ChunkSystemServerLevel)this.level).moonrise$getChunkTaskScheduler().chunkHolderManager.close(true, true);
    }

    /**
     * @reason Add hook to tick player chunk loader
     * @author Spottedleaf
     */
    @Inject(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ServerChunkCache;tickChunks()V"
            )
    )
    private void tickHook(final CallbackInfo ci) {
        ((ChunkSystemServerLevel)this.level).moonrise$getPlayerChunkLoader().tick();
    }

    /**
     * @reason Support new chunk system
     * @author Spottedleaf
     */
    @Overwrite
    public void getFullChunk(final long pos, final Consumer<LevelChunk> consumer) {
        // note: bypass currentlyLoaded from getChunkNow
        final LevelChunk fullChunk = this.fullChunks.get(pos);
        if (fullChunk != null) {
            consumer.accept(fullChunk);
        }
    }

    /**
     * @reason Do not run distance manager updates on save. They are not required to run in the new chunk system.
     * Additionally, distance manager updates may not complete if some error has occurred in the propagator
     * code or there is deadlock. Thus, on shutdown we want to avoid stalling.
     * @author Spottedleaf
     */
    @Redirect(
            method = "save",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ServerChunkCache;runDistanceManagerUpdates()Z"
            )
    )
    private boolean skipSaveTicketUpdates(final ServerChunkCache instance) {
        return false;
    }


    /**
     * @reason We need to use {@link ChunkHolder#getChunkToSend()} as the new chunk system will not bring every chunk
     *         sent to players up to block ticking.
     * @author Spottedleaf
     */
    @Redirect(
        method = "broadcastChangedChunks",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/server/level/ChunkHolder;getTickingChunk()Lnet/minecraft/world/level/chunk/LevelChunk;")
    )
    private LevelChunk redirectTickingChunk(final ChunkHolder instance) {
        return instance.getChunkToSend();
    }

    /**
     * @reason In the chunk system, spawn chunks will return only entity ticking chunks - we can elide the
     *         entity ticking range check.
     * @author Spottedleaf
     */
    @Redirect(
        method = "tickSpawningChunk",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/server/level/DistanceManager;inEntityTickingRange(J)Z"
        )
    )
    private boolean shortTickThunder(final DistanceManager instance, final long pos) {
        return true;
    }

    /**
     * @reason In the chunk system, spawn chunks will return only entity ticking chunks - we can elide the
     *         entity ticking check.
     * @author Spottedleaf
     */
    @Redirect(
        method = "tickSpawningChunk",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;canSpawnEntitiesInChunk(Lnet/minecraft/world/level/ChunkPos;)Z"
        )
    )
    private boolean onlyCheckWBForSpawning(final ServerLevel instance, final ChunkPos pos) {
        return instance.getWorldBorder().isWithinBounds(pos);
    }

    /**
     * @reason Support new chunk system
     * @author Spottedleaf
     */
    @Overwrite
    public CompletableFuture<?> addTicketAndLoadWithRadius(final TicketType ticketType, final ChunkPos chunkPos, final int radius) {
        return ((ChunkSystemServerLevel)this.level).moonrise$getChunkTaskScheduler().chunkHolderManager.addTicketAndLoadWithRadius(
            ticketType, chunkPos, radius, ChunkStatus.FULL, Priority.NORMAL
        );
    }
}
