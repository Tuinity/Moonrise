package ca.spottedleaf.moonrise.mixin.collisions;

import ca.spottedleaf.moonrise.patches.collisions.block.CollisionBlockState;
import ca.spottedleaf.moonrise.patches.collisions.shape.CollisionVoxelShape;
import ca.spottedleaf.moonrise.patches.collisions.shape.ShapeInterner;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import it.unimi.dsi.fastutil.HashCommon;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.piston.MovingPistonBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateHolder;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.concurrent.atomic.AtomicInteger;

@Mixin(BlockBehaviour.BlockStateBase.class)
abstract class BlockStateBaseMixin extends StateHolder<Block, BlockState> implements CollisionBlockState {

    @Shadow
    protected BlockBehaviour.BlockStateBase.Cache cache;

    @Shadow
    public abstract boolean isAir();

    @Shadow
    public VoxelShape[] occlusionShapesByFace;

    @Shadow
    public VoxelShape occlusionShape;

    protected BlockStateBaseMixin(final Block owner, final Property<?>[] propertyKeys, final Comparable<?>[] propertyValues) {
        super(owner, propertyKeys, propertyValues);
    }

    @Unique
    private static final int RANDOM_OFFSET = 704237939;

    @Unique
    private static final Direction[] DIRECTIONS_CACHED = Direction.values();

    @Unique
    private static final AtomicInteger ID_GENERATOR = new AtomicInteger();

    @Unique
    private final int id1 = HashCommon.murmurHash3(HashCommon.murmurHash3(ID_GENERATOR.getAndIncrement() + RANDOM_OFFSET) + RANDOM_OFFSET);
    @Unique
    private final int id2 = HashCommon.murmurHash3(HashCommon.murmurHash3(ID_GENERATOR.getAndIncrement() + RANDOM_OFFSET) + RANDOM_OFFSET);

    @Unique
    private boolean occludesFullBlock;

    @Unique
    private boolean emptyCollisionShape;

    @Unique
    private boolean emptyConstantCollisionShape;

    @Unique
    private VoxelShape constantCollisionShape;

    @Unique
    private boolean isSpecialCollidingBlock;

    @Unique
    private static void initCaches(final VoxelShape shape, final boolean neighbours) {
        ((CollisionVoxelShape)shape).moonrise$isFullBlock();
        ((CollisionVoxelShape)shape).moonrise$occludesFullBlock();
        shape.toAabbs();
        if (!shape.isEmpty()) {
            shape.bounds();
        }
        if (neighbours) {
            for (final Direction direction : DIRECTIONS_CACHED) {
                initCaches(((CollisionVoxelShape)shape).moonrise$getFaceShapeClamped(direction), false);
                initCaches(shape.getFaceShape(direction), false);
            }
        }
    }

    @Unique
    private static boolean isSpecialCollidingBlock(final net.minecraft.world.level.block.state.BlockBehaviour.BlockStateBase block) {
        return block.hasLargeCollisionShape() || block.getBlock() instanceof MovingPistonBlock;
    }

    /**
     * @reason Deduplicate occlusion shapes across states
     * @author jpenilla
     */
    @ModifyExpressionValue(
            method = "initCache",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/block/Block;getOcclusionShape(Lnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/world/phys/shapes/VoxelShape;"
            )
    )
    private VoxelShape internOcclusionShape(final VoxelShape shape) {
        return ShapeInterner.intern(shape);
    }

    /**
     * @reason Deduplicate occlusion face shapes across states
     * @author jpenilla
     */
    @ModifyExpressionValue(
            method = "initCache",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/phys/shapes/VoxelShape;getFaceShape(Lnet/minecraft/core/Direction;)Lnet/minecraft/world/phys/shapes/VoxelShape;"
            )
    )
    private VoxelShape internOcclusionFaceShape(final VoxelShape shape) {
        return ShapeInterner.intern(shape);
    }

    /**
     * @reason Init collision state only after cache is set up
     * @author Spottedleaf
     */
    @Inject(
            method = "initCache",
            at = @At(
                    value = "RETURN"
            )
    )
    private void initCollisionState(final CallbackInfo ci) {
        this.isSpecialCollidingBlock = isSpecialCollidingBlock((BlockBehaviour.BlockStateBase)(Object)this);
        if (this.cache != null) {
            final VoxelShape collisionShape = this.cache.collisionShape;
            if (this.isAir()) {
                this.constantCollisionShape = Shapes.empty();
            } else {
                this.constantCollisionShape = null;
            }
            this.occludesFullBlock = ((CollisionVoxelShape)collisionShape).moonrise$occludesFullBlock();
            this.emptyCollisionShape = collisionShape.isEmpty();
            this.emptyConstantCollisionShape = this.constantCollisionShape != null && this.constantCollisionShape.isEmpty();
            // init caches
            initCaches(collisionShape, true);
            if (this.constantCollisionShape != null) {
                initCaches(this.constantCollisionShape, true);
            }
        } else {
            this.occludesFullBlock = false;
            this.emptyCollisionShape = false;
            this.emptyConstantCollisionShape = false;
            this.constantCollisionShape = null;
        }

        if (this.occlusionShape != null) {
            initCaches(this.occlusionShape, true);
        }
        if (this.occlusionShapesByFace != null) {
            for (final VoxelShape shape : this.occlusionShapesByFace) {
                initCaches(shape, true);
            }
        }
    }

    @Override
    public final boolean moonrise$hasCache() {
        return this.cache != null;
    }

    @Override
    public final boolean moonrise$occludesFullBlock() {
        return this.occludesFullBlock;
    }

    @Override
    public final boolean moonrise$emptyCollisionShape() {
        return this.emptyCollisionShape;
    }

    @Override
    public final boolean moonrise$emptyContextCollisionShape() {
        return this.emptyConstantCollisionShape;
    }

    @Override
    public final int moonrise$uniqueId1() {
        return this.id1;
    }

    @Override
    public final int moonrise$uniqueId2() {
        return this.id2;
    }

    @Override
    public final VoxelShape moonrise$getConstantContextCollisionShape() {
        return this.constantCollisionShape;
    }

    @Override
    public final boolean moonrise$isSpecialCollidingBlock() {
        return this.isSpecialCollidingBlock;
    }
}
