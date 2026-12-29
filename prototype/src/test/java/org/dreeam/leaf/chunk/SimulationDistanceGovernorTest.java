package org.dreeam.leaf.chunk;
public final class SimulationDistanceGovernorTest {
    public static void main(String[] a) {
        if (SimulationDistanceGovernor.DEFAULT_ENABLED)
            throw new AssertionError("default on");
        int cd = SimulationDistanceGovernor.COOLDOWN_TICKS;
        // Disabled = stock: configured value, even mid-shed.
        eq(4, d(false, 3, 4, 6, 60.0, 99, 0, cd));
        eq(6, d(false, 3, 10, 6, 60.0, 99, 0, cd)); // sim <= view
        // Sustained overload: one step down only (4 -> 3, not 2).
        eq(3, d(true, 4, 4, 6, 60.0, 3, 0, cd));
        eq(3, d(true, 3, 4, 6, 60.0, 99, 0, cd)); // floor is 3
        // Not sustained / at threshold / cooldown: no change.
        eq(4, d(true, 4, 4, 6, 60.0, 2, 0, cd));
        eq(4, d(true, 4, 4, 6, 45.0, 99, 0, cd));
        eq(4, d(true, 4, 4, 6, 60.0, 99, 0, cd - 1));
        eq(4, d(true, 4, 4, 6, 60.0, 99, 0, -1));
        // Hysteresis band 35..45: neither direction fires.
        eq(3, d(true, 3, 4, 6, 40.0, 0, 99, cd));
        // Recovery is slower: needs 10 under-samples, one step,
        // never above the configured ceiling.
        eq(4, d(true, 3, 4, 6, 20.0, 0, 10, cd));
        eq(3, d(true, 3, 4, 6, 20.0, 0, 9, cd));
        eq(4, d(true, 4, 4, 6, 20.0, 0, 99, cd));
        eq(3, d(true, 3, 4, 6, 35.0, 0, 99, cd)); // at threshold
        // Invalid MSPT fails closed (no change, still clamped).
        eq(4, d(true, 4, 4, 6, Double.NaN, 99, 99, cd));
        eq(4, d(true, 4, 4, 6, Double.POSITIVE_INFINITY, 99, 99, cd));
        eq(4, d(true, 4, 4, 6, 0.0, 99, 99, cd));
        eq(4, d(true, 4, 4, 6, -5.0, 99, 99, cd));
        // Out-of-range current is clamped into [3, configured].
        eq(4, d(true, 99, 4, 6, 40.0, 0, 0, cd));
        eq(3, d(true, 1, 4, 6, 40.0, 0, 0, cd));
        // Exact ticking-chunk saving from the audit table.
        eq(32, SimulationDistanceGovernor.tickingChunksSaved(4, 3));
        eq(0, SimulationDistanceGovernor.tickingChunksSaved(4, 4));
        System.out.println("SimulationDistanceGovernorTest OK");
    }
    static int d(boolean e, int cur, int cfg, int view, double mspt,
                 int over, int under, int since) {
        return SimulationDistanceGovernor.decide(
            e, cur, cfg, view, mspt, over, under, since);
    }
    static void eq(int e, int g) {
        if (e != g) throw new AssertionError(e + " != " + g);
    }
}
