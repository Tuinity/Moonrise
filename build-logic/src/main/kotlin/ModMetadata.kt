object ModMetadata {
    val disabledLithiumOptions = listOf(
        "mixin.ai.poi",
        "mixin.alloc.deep_passengers",
        "mixin.alloc.entity_tracker",
        "mixin.block.flatten_states",
        "mixin.chunk.entity_class_groups",
        "mixin.chunk.no_validation",
        "mixin.chunk.serialization",
        "mixin.collections.chunk_tickets",
        "mixin.collections.entity_ticking",
        "mixin.entity.collisions.intersection",
        "mixin.entity.collisions.movement",
        "mixin.entity.collisions.unpushable_cramming",
        "mixin.entity.replace_entitytype_predicates",
        "mixin.math.fast_blockpos",
        "mixin.math.fast_util",
        "mixin.minimal_nonvanilla.collisions.empty_space",
        "mixin.minimal_nonvanilla.spawning",
        "mixin.minimal_nonvanilla.world.expiring_chunk_tickets",
        "mixin.shapes.blockstate_cache",
        "mixin.shapes.optimized_matching",
        "mixin.shapes.specialized_shapes",
        "mixin.util.block_tracking",
        "mixin.util.entity_movement_tracking",
        "mixin.world.block_entity_ticking.chunk_tickable",
        "mixin.world.chunk_access",
        "mixin.world.chunk_ticking.random_block_ticking",
        "mixin.world.explosions.block_raycast",
        "mixin.world.temperature_cache",
        "mixin.world.tick_scheduler",
    )

    val disabledFerriteCoreOptions = listOf(
        "replaceNeighborLookup",
        "replacePropertyMap",
    )
}
