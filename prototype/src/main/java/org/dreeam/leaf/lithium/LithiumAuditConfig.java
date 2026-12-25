// Patatas Leaf prototype — Lithium (LGPL-3.0) audit registry.
// Leaf 26.1.2 already carries Lithium-derived patches (see
// LITHIUM-AUDIT.md). This class is the double-port guard: modules
// already present can never be "enabled" again as a Patatas patch;
// candidate gaps need benchmark + behaviour-parity gates first.
// NOT wired into any tick path; config/audit surface only.
package org.dreeam.leaf.lithium;

import java.util.Set;

public final class LithiumAuditConfig {
    public static final String KEY = "performance.lithium-audit";
    public static final boolean DEFAULT_ENABLED = false;

    /** Upstream Lithium modules already in Leaf (patch numbers in audit doc). */
    public static final Set<String> PRESENT = Set.of(
            "alloc.explosion_behavior",          // 0043
            "shapes.precompute_shape_arrays",    // 0047+0048
            "entity.fast_powder_snow_check",     // 0049
            "ai.raid",                           // 0050
            "gen.cached_generator_settings",     // 0051
            "ai.sensor.secondary_poi",           // 0052
            "entity.fast_elytra_check",          // 0169
            "entity.fast_hand_swing",            // 0169
            "math.fast_util",                    // 0170
            "util.cached_iterate_outwards",      // 0171
            "entity.equipment_tracking",         // 0249 (+0306 array)
            "world.combined_heightmap_update",   // 0255
            "chunk.palette",                     // 0283
            "world.block_entity_ticking.sleeping", // 0307+0308
            "block.hopper"                       // 0307 sleeping; 0309 vanilla-behaviour fixup
    );

    /** Candidate gaps: audit/benchmark first, no port claimed. */
    public static final Set<String> CANDIDATES = Set.of(
            "entity.collisions",
            "ai.pathing",
            "block.fluid_state_caching",
            "world.tick_scheduler"
    );

    private static volatile boolean benchmarkProven = false;
    private static volatile boolean parityVerified = false;
    private LithiumAuditConfig() {}

    public static void setBenchmarkProven(boolean v) { benchmarkProven = v; }
    public static void setParityVerified(boolean v) { parityVerified = v; }

    public static boolean isPresent(String module) {
        return module != null && PRESENT.contains(module);
    }

    /**
     * A module may be ported only if it is a named candidate (never
     * already-present = double-port), configured on, and both gates
     * proven on an entity-heavy A/B world.
     */
    public static boolean portAllowed(String module, boolean configured) {
        return configured && module != null && CANDIDATES.contains(module)
                && !PRESENT.contains(module)
                && benchmarkProven && parityVerified;
    }
}
