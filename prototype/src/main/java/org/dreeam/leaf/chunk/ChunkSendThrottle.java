// Patatas Leaf prototype — MSPT-aware chunk-send throttling.
// Gap not covered by earlier audits: packet coalescing is the
// Krypton flush consolidator, entity tracking is already inside
// Paper/Leaf (BOOST-ROADMAP), and SimulationDistanceGovernor
// sheds ticking chunks — none of them spread the join/teleport
// chunk-send burst (view 6 = 169 chunks per player), whose
// serialise/compress work lands in a few ticks on a phone CPU.
// This is pure policy with no server caller yet, default-off
// (= stock: configured cap verbatim, <= 0 = unlimited). A
// future caller would ask once per tick per player, send at
// most that many queued chunks nearest-first (ordering is the
// caller's queue, untouched here), and leave the rest queued.
// Delay only: no chunk data, order or protocol change, so no
// corruption risk; the floor of 1/tick guarantees a join always
// drains. No gain is claimed: tiers reuse the audit MSPT gates
// (35/45 ms) and must be A/B'd on the Honor 8X (join time vs
// MSPT p95 during join) before any default changes.
package org.dreeam.leaf.chunk;

/** Chunks allowed to send this tick. Never throws. */
public final class ChunkSendThrottle {
    public static final String KEY =
        "performance.chunk.send-throttle";
    public static final boolean DEFAULT_ENABLED = false;

    /** At/below this MSPT p95 the full cap is allowed. */
    public static final double FULL_MSPT = 35.0;
    /** Above this, quarter cap; between, half cap. */
    public static final double QUARTER_MSPT = 45.0;
    /** Cap used when enabled but configured <= 0 (unlimited). */
    public static final int DEFAULT_CAP = 4;
    /** Enabled cap is clamped to this (320 chunks/s/player). */
    public static final int MAX_CAP = 16;
    /** Progress floor: a pending queue always drains. */
    public static final int MIN_CAP = 1;

    private ChunkSendThrottle() {}

    /**
     * Chunks to send this tick for one player: always in
     * [0, pendingChunks]. Disabled restores stock exactly:
     * configured <= 0 means unlimited (all pending), otherwise
     * the configured cap verbatim, even above MAX_CAP. Enabled
     * clamps the cap into [MIN_CAP, MAX_CAP] (DEFAULT_CAP when
     * configured <= 0), then scales by MSPT p95: full at
     * <= 35 ms, half (ceil) to 45 ms, quarter (ceil) above,
     * never below MIN_CAP. Invalid MSPT (NaN, infinite, <= 0)
     * fails open to the full clamped cap: a broken measurement
     * must not stall a join.
     */
    public static int allowedThisTick(boolean enabled,
                                      int configuredCap,
                                      int pendingChunks,
                                      double msptP95) {
        if (pendingChunks <= 0) return 0;
        if (!enabled) {
            return configuredCap <= 0
                ? pendingChunks
                : Math.min(configuredCap, pendingChunks);
        }
        int cap = configuredCap <= 0 ? DEFAULT_CAP
            : Math.min(MAX_CAP, configuredCap);
        int scaled;
        if (!(msptP95 > 0.0) || Double.isInfinite(msptP95)
                || msptP95 <= FULL_MSPT) {
            scaled = cap;
        } else if (msptP95 <= QUARTER_MSPT) {
            scaled = (cap + 1) / 2;
        } else {
            scaled = (cap + 3) / 4;
        }
        return Math.min(pendingChunks,
                        Math.max(MIN_CAP, scaled));
    }

    /**
     * Ticks to drain pending at a constant cap (A/B planning:
     * view 6 join = 169 chunks; cap 4 -> 43 ticks ~2.2 s at
     * 20 TPS, quarter cap 1 -> 169 ticks ~8.5 s worst case).
     * Returns 0 for nothing pending, -1 for cap <= 0 with
     * pending left (never drains).
     */
    public static int ticksToDrain(int pendingChunks, int cap) {
        if (pendingChunks <= 0) return 0;
        if (cap <= 0) return -1;
        return (pendingChunks + cap - 1) / cap;
    }
}
