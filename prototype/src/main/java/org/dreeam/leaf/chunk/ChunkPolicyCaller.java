// Patatas Leaf prototype — stateful caller seam for the chunk
// policies. The policies themselves are pure/stateless: somebody
// must own the governor's consecutive over/under counters, the
// ticks-since-last-change cooldown, and the thermal shed level,
// feed them fresh samples, and combine governor + thermal into
// one simulation distance. That glue is exactly where a wiring
// patch would go wrong (counters never reset = instant re-step,
// thermal level lost = flap), so it lives here, tested, instead
// of being reinvented at each engine anchor.
//
// Still NO engine anchor: nothing in the jar calls this yet.
// A future anchor must supply, from verified sites only:
//   - active flags from ChunkPolicies.*Active() (master AND
//     per-policy, both default off = stock Leaf),
//   - MSPT p95 sampled about once per second,
//   - battery temperature in tenths of a degree C (Android
//     BatteryManager via the app; a missing sensor must pass an
//     out-of-window sentinel, which holds the thermal level),
//   - the actually-applied simulation distance, and apply the
//     returned value via the per-world simulation-distance API.
// Until that anchor lands and passes Honor 8X A/B, every flag
// stays a no-op and no gain is claimed.
//
// Fail-closed contract:
//   - both policies inactive -> configured distance (clamped to
//     view) verbatim and all state reset, so toggling off
//     restores stock exactly and re-enabling starts clean;
//   - invalid MSPT (NaN/infinite/<=0) resets the counters and
//     cannot move the governor; the thermal cap may still shed;
//   - invalid battery temperature holds the thermal level
//     (ThermalShedPolicy), never sheds or unsheds by itself;
//   - result is always within [3, configured clamped to view]:
//     shedding only, never above the user's setting.
// Sample period is caller-supplied ticks (20 = 1 s at 20 TPS);
// it only advances the cooldown, clamped so a bogus huge value
// cannot overflow it. Methods are synchronized: cheap at 1 Hz,
// safe if a temperature sample arrives off the tick thread.
package org.dreeam.leaf.chunk;

/** Owns chunk-policy state between samples. Never throws. */
public final class ChunkPolicyCaller {
    private int thermalLevel = 0;
    private int consecutiveOver = 0;
    private int consecutiveUnder = 0;
    // No change yet at startup: first genuine overload may act
    // after MIN_OVER_SAMPLES instead of waiting out a cooldown
    // for a change that never happened.
    private int ticksSinceLastChange =
        SimulationDistanceGovernor.COOLDOWN_TICKS;

    /** Drop all state (config reload / world unload). */
    public synchronized void reset() {
        thermalLevel = 0;
        consecutiveOver = 0;
        consecutiveUnder = 0;
        ticksSinceLastChange =
            SimulationDistanceGovernor.COOLDOWN_TICKS;
    }

    public synchronized int thermalLevel() { return thermalLevel; }
    public synchronized int consecutiveOver() {
        return consecutiveOver;
    }
    public synchronized int consecutiveUnder() {
        return consecutiveUnder;
    }
    public synchronized int ticksSinceLastChange() {
        return ticksSinceLastChange;
    }

    /**
     * One periodic sample -> simulation distance to apply.
     * currentSimulation must be the value actually in effect;
     * apply the return value before the next sample. Counters
     * and cooldown reset on every applied change (governor- or
     * thermal-driven), so the two policies cannot immediately
     * counter-step each other. A user lowering the configured
     * distance applies at once: the ceiling always wins.
     */
    public synchronized int onSample(boolean governorActive,
                                     boolean thermalActive,
                                     int currentSimulation,
                                     int configuredSimulation,
                                     int viewDistance,
                                     double msptP95,
                                     int batteryTempTenths,
                                     int sampleTicks) {
        int ceiling = ViewDistancePolicy.clampSimulation(
            configuredSimulation, viewDistance);
        if (!governorActive && !thermalActive) {
            reset();
            return ceiling;
        }
        int current = Math.max(ViewDistancePolicy.MIN,
            Math.min(ceiling, currentSimulation));
        int advance = Math.max(0, Math.min(
            SimulationDistanceGovernor.COOLDOWN_TICKS, sampleTicks));
        ticksSinceLastChange = Math.min(
            SimulationDistanceGovernor.COOLDOWN_TICKS,
            ticksSinceLastChange + advance);

        if (governorActive) {
            if (!(msptP95 > 0.0) || Double.isInfinite(msptP95)) {
                consecutiveOver = 0;
                consecutiveUnder = 0;
            } else if (msptP95
                    > SimulationDistanceGovernor.STEP_DOWN_MSPT) {
                consecutiveOver++;
                consecutiveUnder = 0;
            } else if (msptP95
                    < SimulationDistanceGovernor.STEP_UP_MSPT) {
                consecutiveUnder++;
                consecutiveOver = 0;
            } else {
                // Hysteresis band: neither shed nor restore
                // evidence accumulates across it.
                consecutiveOver = 0;
                consecutiveUnder = 0;
            }
        } else {
            consecutiveOver = 0;
            consecutiveUnder = 0;
        }

        thermalLevel = thermalActive
            ? ThermalShedPolicy.decide(true, thermalLevel,
                                       batteryTempTenths)
            : 0;
        int governor = SimulationDistanceGovernor.decide(
            governorActive, current, configuredSimulation,
            viewDistance, msptP95, consecutiveOver,
            consecutiveUnder, ticksSinceLastChange);
        int thermalCap = ThermalShedPolicy.maxSimulation(
            thermalLevel, configuredSimulation, viewDistance);
        int result = Math.max(ViewDistancePolicy.MIN,
            Math.min(ceiling, Math.min(governor, thermalCap)));
        // Restore is stepwise in the active path: thermal-only
        // cooling (governor off returns the ceiling) must not
        // jump e.g. 3 -> 7 in one sample when a shed band lifts.
        // Shedding down stays immediate; both-off stock restore
        // above is exempt (toggling off = stock at once).
        if (result > current) result = current + 1;
        if (result != current) {
            consecutiveOver = 0;
            consecutiveUnder = 0;
            ticksSinceLastChange = 0;
        }
        return result;
    }

    /**
     * Chunk-send budget for one player this tick. Thin
     * delegation so the engine anchor has one entry point;
     * inactive = stock cap verbatim (<= 0 = unlimited).
     */
    public static int chunkSendAllowed(boolean active,
                                       int configuredCap,
                                       int pendingChunks,
                                       double msptP95) {
        return ChunkSendThrottle.allowedThisTick(
            active, configuredCap, pendingChunks, msptP95);
    }

    /**
     * Whether this dirty chunk autosaves at currentTick.
     * Inactive = stock burst at the interval boundary.
     */
    public static boolean autosaveDue(boolean active,
                                      long chunkKey,
                                      long currentTick,
                                      int intervalTicks) {
        return AutosaveStaggerPolicy.isDue(
            active, chunkKey, currentTick, intervalTicks);
    }
}
