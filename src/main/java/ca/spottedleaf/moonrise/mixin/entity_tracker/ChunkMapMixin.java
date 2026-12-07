package ca.spottedleaf.moonrise.mixin.entity_tracker;

import ca.spottedleaf.moonrise.common.list.ReferenceList;
import ca.spottedleaf.moonrise.patches.chunk_system.entity.ChunkSystemEntity;
import ca.spottedleaf.moonrise.patches.entity_tracker.EntityTrackerEntity;
import ca.spottedleaf.moonrise.patches.entity_tracker.EntityTrackerTrackedEntity;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.datafixers.DataFixer;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.GeneratingChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import net.minecraft.world.level.chunk.storage.SimpleRegionStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.nio.file.Path;
import java.util.Iterator;

@Mixin(ChunkMap.class)
abstract class ChunkMapMixin extends SimpleRegionStorage implements ChunkHolder.PlayerProvider, GeneratingChunkMap {
    @Shadow
    @Final
    public ServerLevel level;

    public ChunkMapMixin(final RegionStorageInfo info, final Path folder, final DataFixer fixerUpper, final boolean sync, final DataFixTypes dataFixType) {
        super(info, folder, fixerUpper, sync, dataFixType);
    }

    @Unique
    private static final Entity[] EMPTY_ENTITY_ARRAY = new Entity[0];
    @Unique
    private ReferenceList<Entity> trackerEntities = new ReferenceList<>(EMPTY_ENTITY_ARRAY);
    @Unique
    private boolean iteratingTrackerEntities = false;

    @Unique
    private void checkIteratingTrackerEntities() {
        if (!this.iteratingTrackerEntities) {
            return;
        }

        this.trackerEntities = this.trackerEntities.copy();
        this.iteratingTrackerEntities = false;
    }

    /**
     * @reason The new tracker tick method will perform the necessary tracker updates.
     * @author Spottedleaf
     */
    @Redirect(
            method = "move",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/Iterator;hasNext()Z",
                    ordinal = 0
            )
    )
    private boolean skipMoveTrackerUpdate(final Iterator<?> iterator) {
        return false;
    }

    /**
     * @reason New entity tracker tick method which scales better.
     * @author Spottedleaf
     */
    @Redirect(
            method = "tick()V",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/Iterator;hasNext()Z",
                    ordinal = 1
            )
    )
    private boolean newTrackerTick(final Iterator<?> iterator) {
        this.iteratingTrackerEntities = true;
        try {
            final ReferenceList<Entity> trackerEntities = this.trackerEntities;
            final Entity[] trackerEntitiesRaw = trackerEntities.getRawDataUnchecked();
            for (int i = 0, len = trackerEntities.size(); i < len; ++i) {
                final Entity entity = trackerEntitiesRaw[i];
                final ChunkMap.TrackedEntity tracker = ((EntityTrackerEntity)entity).moonrise$getTrackedEntity();
                if (tracker == null) {
                    continue;
                }
                ((EntityTrackerTrackedEntity)tracker).moonrise$tick(((ChunkSystemEntity)entity).moonrise$getChunkData().nearbyPlayers);
            }
        } finally {
            this.iteratingTrackerEntities = false;
        }

        return false;
    }

    /**
     * @reason Send entity changes using the tracker entity list, once per tick after entities tick.
     * @author Spottedleaf
     */
    @Redirect(
            method = "sendEntityChanges",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/Iterator;hasNext()Z",
                    ordinal = 0
            )
    )
    private boolean newSendEntityChanges(final Iterator<?> iterator) {
        this.iteratingTrackerEntities = true;
        try {
            final ReferenceList<Entity> trackerEntities = this.trackerEntities;
            final Entity[] trackerEntitiesRaw = trackerEntities.getRawDataUnchecked();
            for (int i = 0, len = trackerEntities.size(); i < len; ++i) {
                final Entity entity = trackerEntitiesRaw[i];
                final ChunkMap.TrackedEntity tracker = ((EntityTrackerEntity)entity).moonrise$getTrackedEntity();
                if (tracker == null) {
                    continue;
                }
                if (((EntityTrackerTrackedEntity)tracker).moonrise$hasPlayers()
                    || ((ChunkSystemEntity)entity).moonrise$getChunkStatus().isOrAfter(FullChunkStatus.ENTITY_TICKING)) {
                    tracker.serverEntity.sendChanges();
                }
            }
        } finally {
            this.iteratingTrackerEntities = false;
        }

        return false;
    }

    /**
     * @reason Update tracker field
     * @author Spottedleaf
     */
    @Inject(
            method = "addEntity",
            at = @At(
                    value = "INVOKE",
                    target = "Lit/unimi/dsi/fastutil/ints/Int2ObjectMap;put(ILjava/lang/Object;)Ljava/lang/Object;",
                    shift = At.Shift.AFTER
            )
    )
    private void addEntityTrackerField(final Entity entity, final CallbackInfo ci,
                                       @Local(ordinal = 0) final ChunkMap.TrackedEntity trackedEntity) {
        if (((EntityTrackerEntity)entity).moonrise$getTrackedEntity() != null) {
            throw new IllegalStateException("Entity is already tracked");
        }
        ((EntityTrackerEntity)entity).moonrise$setTrackedEntity(trackedEntity);
        // note: the tick loop is OK when adding entities
        this.trackerEntities.add(entity);
    }

    /**
     * @reason Update tracker field
     * @author Spottedleaf
     */
    @Inject(
            method = "removeEntity",
            at = @At(
                    value = "RETURN"
            )
    )
    private void removeEntityTrackerField(final Entity entity, final CallbackInfo ci) {
        ((EntityTrackerEntity)entity).moonrise$setTrackedEntity(null);
        this.checkIteratingTrackerEntities();
        this.trackerEntities.remove(entity);
    }
}
