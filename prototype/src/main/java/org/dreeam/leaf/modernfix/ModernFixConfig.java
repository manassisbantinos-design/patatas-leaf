// Patatas Leaf prototype — ModernFix (LGPL-3.0-only upstream) server
// subset only. Done hook wired in CI
// (scripts/apply-modernfix-nms.py, no-op when off); policy logic
// here stays unit-tested, benchmark-gated. Headline ModernFix wins are client
// models + Forge mod loading — neither exists on Leaf, so only
// registry/datapack laziness, reload-cache sizing and memory-trim
// thresholds are ported here. Default off = stock Leaf behaviour.
// If A/B shows <5% boot/RAM, drop per BOOST-ROADMAP.md.
package org.dreeam.leaf.modernfix;

/** Startup/reload policy for small ARM phones (4 GB, ~1 GB free). */
public final class ModernFixConfig {
    public static final String KEY = "performance.modernfix";
    public static final boolean DEFAULT_ENABLED = false;
    /** Trim caches when free heap drops below this fraction. */
    public static final double TRIM_FREE_FRACTION = 0.15;
    /** Reload cache cap as fraction of max heap. */
    public static final double RELOAD_CACHE_FRACTION = 0.05;

    private static volatile boolean enabled = DEFAULT_ENABLED;
    private ModernFixConfig() {}

    public static boolean enabled() { return enabled; }
    public static void setEnabled(boolean v) {
        enabled = v;
        System.out.println("[PatatasLeaf] ModernFix subset " + (v ? "on" : "off")
            + " (" + KEY + "=" + v + ")");
    }
    public static void resetForTests() { enabled = DEFAULT_ENABLED; }

    /**
     * Defer a non-critical startup task (e.g. datapack index warm-up)
     * until after Done? Only when on, task is deferrable, and heap is
     * tight enough that parallel startup work risks GC thrash.
     */
    public static boolean deferStartupTask(boolean on, boolean deferrable,
                                           long maxHeapMb) {
        return on && deferrable && maxHeapMb <= 1024;
    }

    /** Trim reload/registry caches now? On + free heap below floor. */
    public static boolean shouldTrim(boolean on, long freeHeapMb, long maxHeapMb) {
        if (!on || maxHeapMb <= 0) return false;
        return (double) freeHeapMb / maxHeapMb < TRIM_FREE_FRACTION;
    }

    /** Reload-cache cap in MB, clamped [8, 128]. */
    public static long reloadCacheCapMb(long maxHeapMb) {
        long cap = Math.round(maxHeapMb * RELOAD_CACHE_FRACTION);
        return Math.max(8, Math.min(128, cap));
    }
}
