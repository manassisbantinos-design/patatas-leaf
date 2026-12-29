package org.dreeam.leaf.chunk;
public final class ThermalShedPolicyTest {
    public static void main(String[] a) {
        if (ThermalShedPolicy.DEFAULT_ENABLED)
            throw new AssertionError("default on");
        // Disabled = stock: level 0 at any temperature/level.
        for (int lvl = -1; lvl <= 3; lvl++)
            for (int t = -300; t <= 1100; t += 25)
                eq(0, ThermalShedPolicy.decide(false, lvl, t));
        // Entry thresholds from level 0.
        eq(0, ThermalShedPolicy.decide(true, 0, 419));
        eq(1, ThermalShedPolicy.decide(true, 0, 420));
        eq(1, ThermalShedPolicy.decide(true, 0, 449));
        eq(2, ThermalShedPolicy.decide(true, 0, 450));
        // Hysteresis: level 1 holds down to 40.0, level 2 to 43.0.
        eq(1, ThermalShedPolicy.decide(true, 1, 400));
        eq(0, ThermalShedPolicy.decide(true, 1, 399));
        eq(2, ThermalShedPolicy.decide(true, 2, 430));
        eq(1, ThermalShedPolicy.decide(true, 2, 429));
        eq(1, ThermalShedPolicy.decide(true, 2, 400));
        eq(0, ThermalShedPolicy.decide(true, 2, 399));
        // No flap: sensor wobbling +-0.3 C around 42.0 stays 1.
        int lvl = 0;
        for (int i = 0; i < 100; i++) {
            lvl = ThermalShedPolicy.decide(true, lvl,
                                           i % 2 == 0 ? 423 : 417);
            eq(1, lvl);
        }
        // Bad sensor holds current level, clamped.
        eq(2, ThermalShedPolicy.decide(true, 2, Integer.MIN_VALUE));
        eq(0, ThermalShedPolicy.decide(true, 0, 1001));
        eq(1, ThermalShedPolicy.decide(true, 1, -201));
        eq(2, ThermalShedPolicy.decide(true, 99, 1001));
        eq(0, ThermalShedPolicy.decide(true, -5, -201));
        // Sweep: level in range, non-decreasing in temperature
        // for a fixed current level (valid window only).
        for (int cur = 0; cur <= 2; cur++) {
            int prev = 0;
            for (int t = -200; t <= 1000; t++) {
                int d = ThermalShedPolicy.decide(true, cur, t);
                if (d < 0 || d > ThermalShedPolicy.MAX_LEVEL)
                    throw new AssertionError("range " + d);
                if (d < prev)
                    throw new AssertionError("not monotonic");
                prev = d;
            }
        }
        // Caps: level 0 = configured clamped, 1 sheds a step,
        // 2 sheds to floor; never above configured/view.
        eq(4, ThermalShedPolicy.maxSimulation(0, 4, 6));
        eq(3, ThermalShedPolicy.maxSimulation(1, 4, 6));
        eq(3, ThermalShedPolicy.maxSimulation(2, 4, 6));
        eq(6, ThermalShedPolicy.maxSimulation(0, 10, 6));
        eq(5, ThermalShedPolicy.maxSimulation(1, 10, 6));
        eq(3, ThermalShedPolicy.maxSimulation(2, 10, 6));
        eq(3, ThermalShedPolicy.maxSimulation(1, 3, 6));
        eq(4, ThermalShedPolicy.maxSimulation(-1, 4, 6));
        System.out.println("ThermalShedPolicyTest OK");
    }
    private static void eq(int want, int got) {
        if (want != got)
            throw new AssertionError(want + " != " + got);
    }
}
