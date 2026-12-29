// Patatas Leaf prototype — battery-temperature load shedding.
// Gap not covered earlier: SimulationDistanceGovernor reacts to
// MSPT, but on the Honor 8X (Kirin 710, BENCHMARK.md already
// logs battery 39 C under load) MSPT only spikes AFTER the SoC
// throttles; shedding ticking chunks as temperature climbs can
// keep the phone under the throttle knee instead of oscillating
// across it. This is pure policy with no server caller yet,
// default-off (= stock: level 0, configured simulation distance
// verbatim). A future caller samples Android BatteryManager
// EXTRA_TEMPERATURE (tenths of a degree C) about once a minute,
// feeds decide() its current level, and caps simulation
// distance at maxSimulation(); combined with the MSPT governor
// the caller takes the lower of the two caps. Only simulation
// distance moves: loaded/sent chunks, world data and protocol
// are untouched, and level 0 restores stock exactly. Note the
// cap only bites when configured simulation >= 4 (app 6/3 is
// already at the floor of 3). Thresholds are planning values,
// not measured Kirin 710 throttle points: no gain is claimed
// until A/B on the Honor 8X (battery temp + MSPT p95 over a
// 30+ min loaded soak, shed on vs off) before any default
// changes.
package org.dreeam.leaf.chunk;

/** Thermal shed level for simulation distance. Never throws. */
public final class ThermalShedPolicy {
    public static final String KEY =
        "performance.chunk.thermal-shed";
    public static final boolean DEFAULT_ENABLED = false;

    /** Highest shed level (cap simulation at the floor). */
    public static final int MAX_LEVEL = 2;
    /** Enter level 1 at/above this battery temp (42.0 C). */
    public static final int ENTER_LEVEL1_TENTHS = 420;
    /** Leave level 1 only below this (40.0 C): hysteresis. */
    public static final int EXIT_LEVEL1_TENTHS = 400;
    /** Enter level 2 at/above this (45.0 C). */
    public static final int ENTER_LEVEL2_TENTHS = 450;
    /** Leave level 2 only below this (43.0 C): hysteresis. */
    public static final int EXIT_LEVEL2_TENTHS = 430;
    /** Plausible battery-temp window; outside = bad sensor. */
    public static final int MIN_VALID_TENTHS = -200;
    public static final int MAX_VALID_TENTHS = 1000;

    private ThermalShedPolicy() {}

    /**
     * Next shed level in [0, MAX_LEVEL]. Disabled always
     * returns 0, so turning it off restores stock exactly.
     * An implausible temperature (outside the valid window,
     * e.g. a missing-sensor sentinel) holds the current level:
     * a broken reading must neither shed nor unshed. Entry
     * thresholds are above exit thresholds, so a sensor
     * wobbling around one value cannot flap the level; cooling
     * steps down one band at a time, while a jump straight
     * past the level-2 entry sheds fully at once.
     */
    public static int decide(boolean enabled, int currentLevel,
                             int batteryTempTenths) {
        int current = Math.max(0, Math.min(MAX_LEVEL,
                                           currentLevel));
        if (!enabled) return 0;
        if (batteryTempTenths < MIN_VALID_TENTHS
                || batteryTempTenths > MAX_VALID_TENTHS) {
            return current;
        }
        if (batteryTempTenths >= ENTER_LEVEL2_TENTHS) return 2;
        if (current == 2
                && batteryTempTenths >= EXIT_LEVEL2_TENTHS) {
            return 2;
        }
        if (batteryTempTenths >= ENTER_LEVEL1_TENTHS) return 1;
        if (current >= 1
                && batteryTempTenths >= EXIT_LEVEL1_TENTHS) {
            return 1;
        }
        return 0;
    }

    /**
     * Simulation-distance cap for a shed level: level 0 is the
     * configured value (clamped to view, as stock), level 1
     * sheds one step, level 2 sheds to the documented floor.
     * Never above configured/view, never below the floor, so
     * shedding can only remove tick load, never add it.
     */
    public static int maxSimulation(int level,
                                    int configuredSimulation,
                                    int viewDistance) {
        int ceiling = ViewDistancePolicy.clampSimulation(
            configuredSimulation, viewDistance);
        if (level <= 0) return ceiling;
        if (level == 1) {
            return Math.max(ViewDistancePolicy.MIN, ceiling - 1);
        }
        return ViewDistancePolicy.MIN;
    }
}
