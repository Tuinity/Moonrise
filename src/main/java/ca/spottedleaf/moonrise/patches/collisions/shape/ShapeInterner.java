package ca.spottedleaf.moonrise.patches.collisions.shape;

import it.unimi.dsi.fastutil.Hash;
import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.objects.ObjectOpenCustomHashSet;
import net.minecraft.world.phys.shapes.ArrayVoxelShape;
import net.minecraft.world.phys.shapes.CubeVoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import java.util.Arrays;

/**
 * Deduplicates block state shapes. Shapes are only considered equal if they are of the same class and have
 * identical coordinates and voxel data, as the behavior of shape operations (such as collide) depends on the
 * coordinate grid and not just on the geometry.
 */
public final class ShapeInterner {

    private static final Hash.Strategy<VoxelShape> STRUCTURAL_STRATEGY = new Hash.Strategy<>() {
        @Override
        public int hashCode(final VoxelShape shape) {
            if (shape == null) {
                return 0;
            }

            final CachedShapeData data = ((CollisionVoxelShape)shape).moonrise$getCachedVoxelData();
            final CollisionVoxelShape collisionShape = (CollisionVoxelShape)shape;

            int hash = shape.getClass().hashCode();
            hash = 31 * hash + data.sizeX();
            hash = 31 * hash + data.sizeY();
            hash = 31 * hash + data.sizeZ();
            hash = 31 * hash + Arrays.hashCode(data.voxelSet());
            hash = 31 * hash + hashCoords(collisionShape.moonrise$rootCoordinatesX(), collisionShape.moonrise$offsetX());
            hash = 31 * hash + hashCoords(collisionShape.moonrise$rootCoordinatesY(), collisionShape.moonrise$offsetY());
            hash = 31 * hash + hashCoords(collisionShape.moonrise$rootCoordinatesZ(), collisionShape.moonrise$offsetZ());

            return HashCommon.mix(hash);
        }

        @Override
        public boolean equals(final VoxelShape a, final VoxelShape b) {
            if (a == b) {
                return true;
            }
            if (a == null || b == null || a.getClass() != b.getClass()) {
                return false;
            }

            final CachedShapeData dataA = ((CollisionVoxelShape)a).moonrise$getCachedVoxelData();
            final CachedShapeData dataB = ((CollisionVoxelShape)b).moonrise$getCachedVoxelData();
            final CollisionVoxelShape shapeA = (CollisionVoxelShape)a;
            final CollisionVoxelShape shapeB = (CollisionVoxelShape)b;

            return dataA.sizeX() == dataB.sizeX() && dataA.sizeY() == dataB.sizeY() && dataA.sizeZ() == dataB.sizeZ()
                    && Arrays.equals(dataA.voxelSet(), dataB.voxelSet())
                    && coordsEqual(shapeA.moonrise$rootCoordinatesX(), shapeA.moonrise$offsetX(), shapeB.moonrise$rootCoordinatesX(), shapeB.moonrise$offsetX())
                    && coordsEqual(shapeA.moonrise$rootCoordinatesY(), shapeA.moonrise$offsetY(), shapeB.moonrise$rootCoordinatesY(), shapeB.moonrise$offsetY())
                    && coordsEqual(shapeA.moonrise$rootCoordinatesZ(), shapeA.moonrise$offsetZ(), shapeB.moonrise$rootCoordinatesZ(), shapeB.moonrise$offsetZ());
        }
    };

    // canonical instances are added first so that they are always the instance returned
    private static final ObjectOpenCustomHashSet<VoxelShape> SHAPES = new ObjectOpenCustomHashSet<>(STRUCTURAL_STRATEGY);
    static {
        SHAPES.add(Shapes.empty());
        SHAPES.add(Shapes.block());
    }

    private static int hashCoords(final double[] coords, final double offset) {
        int hash = 1;
        for (final double coord : coords) {
            hash = 31 * hash + Long.hashCode(Double.doubleToLongBits(coord + offset));
        }
        return hash;
    }

    // compares the effective coordinates (coord + offset), as that is what all shape operations use
    private static boolean coordsEqual(final double[] coordsA, final double offsetA, final double[] coordsB, final double offsetB) {
        if (coordsA.length != coordsB.length) {
            return false;
        }
        for (int i = 0; i < coordsA.length; ++i) {
            if (Double.doubleToLongBits(coordsA[i] + offsetA) != Double.doubleToLongBits(coordsB[i] + offsetB)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Returns a shared shape structurally identical to the specified shape, or the specified shape if it
     * may not be interned.
     */
    public static VoxelShape intern(final VoxelShape shape) {
        // do not intern shape types we do not know, as they may carry extra state or behavior
        if (shape == null || (shape.getClass() != ArrayVoxelShape.class && shape.getClass() != CubeVoxelShape.class)) {
            return shape;
        }

        synchronized (SHAPES) {
            return SHAPES.addOrGet(shape);
        }
    }

    private ShapeInterner() {}
}
