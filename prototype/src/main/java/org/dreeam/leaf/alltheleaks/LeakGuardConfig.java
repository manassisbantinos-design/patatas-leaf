// Patatas Leaf prototype — AllTheLeaks (MIT upstream) vanilla-common
// subset only. Mod/Forge-specific fixes are n/a on Leaf (no Forge
// mods). Portable ideas: bounded caches, clear on world unload/stop,
// soak leak-slope detection. Pure policy, unit-tested, default off =
// stock Leaf. Not wired into Leaf caches yet; 24h soak gates wiring.
package org.dreeam.leaf.alltheleaks;

public final class LeakGuardConfig {
    public static final String KEY = "performance.alltheleaks";
    public static final boolean DEFAULT_ENABLED = false;
    /** Cache cap as fraction of max heap (entries approx via MB). */
    public static final double CACHE_FRACTION = 0.03;
    /** Growth above this MB/hour after warm-up = leak suspect. */
    public static final double LEAK_MB_PER_HOUR = 5.0;

    private static volatile boolean enabled = DEFAULT_ENABLED;
    private LeakGuardConfig() {}
    public static boolean enabled() { return enabled; }
    public static void setEnabled(boolean v) {
        enabled = v;
        System.out.println("[PatatasLeaf] AllTheLeaks guard " + (v ? "on" : "off")
            + " (" + KEY + "=" + v + ")");
    }
    public static void resetForTests() { enabled = DEFAULT_ENABLED; }

    /** Bounded cache cap MB, clamped [4, 64]. */
    public static long cacheCapMb(long maxHeapMb) {
        long cap = Math.round(maxHeapMb * CACHE_FRACTION);
        return Math.max(4, Math.min(64, cap));
    }
    /** Clear world-keyed caches on unload/stop only when on. */
    public static boolean clearOnUnload(boolean on, boolean worldUnloading) {
        return on && worldUnloading;
    }
    /**
     * Soak leak check: heap used grew from startMb to nowMb over
     * hours (after warm-up). True = suspect leak, investigate.
     */
    public static boolean leakSuspect(long startMb, long nowMb, double hours) {
        if (hours < 1.0) return false; // too short, GC noise
        return (nowMb - startMb) / hours > LEAK_MB_PER_HOUR;
    }
}
