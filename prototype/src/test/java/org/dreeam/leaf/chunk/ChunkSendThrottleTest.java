package org.dreeam.leaf.chunk;
public final class ChunkSendThrottleTest {
    public static void main(String[] a) {
        if (ChunkSendThrottle.DEFAULT_ENABLED)
            throw new AssertionError("default on");
        // Disabled = stock exactly: unlimited or verbatim cap.
        eq(169, d(false, 0, 169, 60.0));
        eq(169, d(false, -1, 169, 60.0));
        eq(4, d(false, 4, 169, 60.0));
        eq(99, d(false, 99, 169, 60.0)); // even above MAX_CAP
        eq(3, d(false, 4, 3, 60.0));     // never above pending
        eq(0, d(false, 4, 0, 60.0));
        eq(0, d(true, 4, -5, 60.0));
        // Enabled tiers at cap 8: full / half / quarter.
        eq(8, d(true, 8, 169, 20.0));
        eq(8, d(true, 8, 169, 35.0));    // at threshold: full
        eq(4, d(true, 8, 169, 40.0));
        eq(4, d(true, 8, 169, 45.0));    // at threshold: half
        eq(2, d(true, 8, 169, 60.0));
        // Ceil scaling + floor: cap 5 -> 3 -> 2; cap 1 stays 1.
        eq(3, d(true, 5, 169, 40.0));
        eq(2, d(true, 5, 169, 60.0));
        eq(1, d(true, 1, 169, 60.0));
        eq(1, d(true, 2, 169, 60.0));
        // Enabled + unlimited configured uses DEFAULT_CAP,
        // enabled + huge configured clamps to MAX_CAP.
        eq(ChunkSendThrottle.DEFAULT_CAP, d(true, 0, 169, 20.0));
        eq(1, d(true, 0, 169, 60.0));
        eq(ChunkSendThrottle.MAX_CAP, d(true, 99, 169, 20.0));
        // Invalid MSPT fails open to full clamped cap.
        eq(8, d(true, 8, 169, Double.NaN));
        eq(8, d(true, 8, 169, Double.POSITIVE_INFINITY));
        eq(8, d(true, 8, 169, 0.0));
        eq(8, d(true, 8, 169, -5.0));
        // Drain planning (view 6 join = 169 chunks).
        eq(43, ChunkSendThrottle.ticksToDrain(169, 4));
        eq(169, ChunkSendThrottle.ticksToDrain(169, 1));
        eq(1, ChunkSendThrottle.ticksToDrain(3, 4));
        eq(0, ChunkSendThrottle.ticksToDrain(0, 4));
        eq(-1, ChunkSendThrottle.ticksToDrain(169, 0));
        System.out.println("ChunkSendThrottleTest OK");
    }
    static int d(boolean e, int cap, int pending, double mspt) {
        return ChunkSendThrottle.allowedThisTick(
            e, cap, pending, mspt);
    }
    static void eq(int e, int g) {
        if (e != g) throw new AssertionError(e + " != " + g);
    }
}
