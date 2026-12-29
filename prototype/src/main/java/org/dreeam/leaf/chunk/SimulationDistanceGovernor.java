// Patatas Leaf prototype — MSPT-aware simulation-distance
// governor. Gap from VIEW-DISTANCE-AUDIT.md: the app auto-TPS
// watcher only lowers view-distance, which does not fix a
// simulation-bound tick (view cuts RAM/chunk-send, simulation
// cuts ticking chunks: sim 4->3 is 81->49 ticking chunks per
// player, -40%, with no change to loaded/sent chunks). This is
// pure policy with no server caller yet, default-off (= stock
// Leaf / configured simulation-distance, always restored when
// disabled). A future caller would sample MSPT p95 once per
// second, count consecutive over/under samples, apply the
// returned value via the per-world simulation-distance API,
// and reset its counters on every change. No gain is claimed:
// thresholds come from the audit's MSPT p95 <= 45 ms gate and
// must be A/B'd on the Honor 8X before any default changes.
package org.dreeam.leaf.chunk;

/** Decide the next simulation distance. Never throws. */
public final class SimulationDistanceGovernor {
    public static final String KEY =
        "performance.chunk.simulation-governor";
    public static final boolean DEFAULT_ENABLED = false;

    /** Step down only above this MSPT p95 (audit gate: 45 ms). */
    public static final double STEP_DOWN_MSPT = 45.0;
    /** Step back up only below this: hysteresis, no flapping. */
    public static final double STEP_UP_MSPT = 35.0;
    /** Consecutive 1 s over-threshold samples before stepping down. */
    public static final int MIN_OVER_SAMPLES = 3;
    /** Restore is deliberately slower than shedding load. */
    public static final int MIN_UNDER_SAMPLES = 10;
    /** Minimum ticks between changes (1200 = 60 s at 20 TPS). */
    public static final int COOLDOWN_TICKS = 1200;

    private SimulationDistanceGovernor() {}

    /**
     * Next simulation distance, at most one step from current.
     * Disabled always returns the configured value (clamped to
     * view), so turning the governor off restores stock exactly.
     * Invalid MSPT (NaN, infinite, <= 0), too few consecutive
     * samples, or an unexpired cooldown all mean "no change"
     * (current, clamped into [3, configured]). The result never
     * exceeds the configured distance or the view distance and
     * never drops below the documented minimum of 3, so the
     * governor can only shed tick load the user already opted
     * into shedding, never raise it past their setting.
     */
    public static int decide(boolean enabled, int currentSimulation,
                             int configuredSimulation, int viewDistance,
                             double msptP95, int consecutiveOverSamples,
                             int consecutiveUnderSamples,
                             int ticksSinceLastChange) {
        int ceiling = ViewDistancePolicy.clampSimulation(
            configuredSimulation, viewDistance);
        if (!enabled) return ceiling;
        int current = Math.max(ViewDistancePolicy.MIN,
                               Math.min(ceiling, currentSimulation));
        if (!(msptP95 > 0.0) || Double.isInfinite(msptP95))
            return current;
        if (ticksSinceLastChange < COOLDOWN_TICKS) return current;
        if (msptP95 > STEP_DOWN_MSPT
                && consecutiveOverSamples >= MIN_OVER_SAMPLES
                && current > ViewDistancePolicy.MIN) {
            return current - 1;
        }
        if (msptP95 < STEP_UP_MSPT
                && consecutiveUnderSamples >= MIN_UNDER_SAMPLES
                && current < ceiling) {
            return current + 1;
        }
        return current;
    }

    /** Ticking chunks per player saved by lowering from -> to. */
    public static int tickingChunksSaved(int from, int to) {
        return ViewDistancePolicy.chunksForRadius(from)
            - ViewDistancePolicy.chunksForRadius(to);
    }
}
