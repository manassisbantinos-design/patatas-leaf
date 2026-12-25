package org.dreeam.leaf.alltheleaks;
public final class AllTheLeaksTest {
    public static void main(String[] a) {
        eq(21, LeakGuardConfig.cacheCapMb(700));
        eq(4, LeakGuardConfig.cacheCapMb(64));
        eq(64, LeakGuardConfig.cacheCapMb(8192));
        if (!LeakGuardConfig.clearOnUnload(true, true)) throw new AssertionError("clear on");
        if (LeakGuardConfig.clearOnUnload(false, true)) throw new AssertionError("off no clear");
        if (LeakGuardConfig.clearOnUnload(true, false)) throw new AssertionError("no unload no clear");
        if (!LeakGuardConfig.leakSuspect(335, 500, 24)) throw new AssertionError("leak 6.9MB/h");
        if (LeakGuardConfig.leakSuspect(335, 360, 24)) throw new AssertionError("stable ~1MB/h");
        if (LeakGuardConfig.leakSuspect(335, 900, 0.5)) throw new AssertionError("too short");
        System.out.println("AllTheLeaksTest OK");
    }
    static void eq(long e, long g) { if (e != g) throw new AssertionError(e + " != " + g); }
}
