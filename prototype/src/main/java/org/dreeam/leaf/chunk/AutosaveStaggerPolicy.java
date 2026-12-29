// Patatas Leaf prototype — staggered chunk autosave.
// Stock autosave saves every dirty chunk in one burst at the
// interval boundary; on a phone that serialise/compress/IO spike
// lands in a few ticks. This pure policy instead assigns each
// chunk a deterministic slot inside the interval (splitmix64 of
// the chunk key), so ~1/interval of dirty chunks save per tick.
// Safety bound unchanged: a chunk dirty just after its slot waits
// almost one interval — exactly the stock worst case (dirty just
// after the burst) — so the crash-loss window does not grow, and
// every chunk is still saved once per interval. No MSPT deferral:
// postponing past the slot would break that bound and recreate
// the burst at the deadline. Default-off with no server caller
// (= stock burst); a future caller asks isDue() per dirty chunk
// per tick and saves only due ones, order/data untouched. No
// gain is claimed: needs wiring + A/B on the Honor 8X (MSPT p95
// and worst tick around the autosave boundary, dirty-chunk count
// held equal) before any default changes.
package org.dreeam.leaf.chunk;

/** Which dirty chunks autosave this tick. Never throws. */
public final class AutosaveStaggerPolicy {
    public static final String KEY =
        "performance.chunk.autosave-stagger";
    public static final boolean DEFAULT_ENABLED = false;

    /** Planning default: 6000 ticks = 5 min at 20 TPS. */
    public static final int DEFAULT_INTERVAL_TICKS = 6000;
    /** Below this, staggering is pointless: stock burst. */
    public static final int MIN_INTERVAL_TICKS = 20;

    private AutosaveStaggerPolicy() {}

    /**
     * Deterministic slot in [0, intervalTicks) for a chunk key
     * (caller packs chunk x/z into one long). -1 when autosave
     * is off (interval <= 0). Same key + interval = same slot
     * across restarts, so no chunk is systematically starved.
     */
    public static int slotFor(long chunkKey, int intervalTicks) {
        if (intervalTicks <= 0) return -1;
        long z = chunkKey + 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z = z ^ (z >>> 31);
        return (int) ((z >>> 1) % intervalTicks);
    }

    /**
     * True when this dirty chunk should autosave at currentTick.
     * Interval <= 0 = autosave off, never due (both modes).
     * Disabled, or interval below MIN_INTERVAL_TICKS, is stock
     * exactly: every chunk due only at the interval boundary
     * (phase 0). Enabled: due only at the chunk's own slot, so
     * exactly once per interval per chunk.
     */
    public static boolean isDue(boolean enabled, long chunkKey,
                                long currentTick,
                                int intervalTicks) {
        if (intervalTicks <= 0) return false;
        long phase = Math.floorMod(currentTick, intervalTicks);
        if (!enabled || intervalTicks < MIN_INTERVAL_TICKS) {
            return phase == 0;
        }
        return slotFor(chunkKey, intervalTicks) == phase;
    }

    /**
     * Ticks until this chunk's next autosave slot (0 = due now),
     * for A/B planning. -1 when autosave is off. Always in
     * [0, intervalTicks) otherwise, in both modes: the stagger
     * never waits longer than one interval, same as stock.
     */
    public static int ticksUntilDue(boolean enabled,
                                    long chunkKey,
                                    long currentTick,
                                    int intervalTicks) {
        if (intervalTicks <= 0) return -1;
        long phase = Math.floorMod(currentTick, intervalTicks);
        long target = (!enabled
                || intervalTicks < MIN_INTERVAL_TICKS)
            ? 0 : slotFor(chunkKey, intervalTicks);
        return (int) ((target - phase + intervalTicks)
            % intervalTicks);
    }
}
