// Patatas Leaf prototype — ScalableLux (LGPL-3.0) parallel-lighting
// config surface, NOT wired into Leaf's light engine yet.
// Audit (2026-12-25): Paper/Leaf lighting is Starlight-derived
// (Spottedleaf, via Moonrise lineage); ScalableLux = Starlight +
// parallel light updates. Only delta worth porting = parallel
// light-update scheduling. Light-data format must stay vanilla/
// Starlight-compatible or worlds corrupt on rollback.
package org.dreeam.leaf.scalablelux;

public final class ScalableLuxConfig {
    public static final String KEY = "performance.scalable-lux";
    public static final boolean DEFAULT_ENABLED = false;
    private static volatile boolean formatCompatVerified = false;
    private ScalableLuxConfig() {}

    public static void setFormatCompatVerified(boolean v) { formatCompatVerified = v; }

    /** Run nibble-format self-test; verified only on pass. */
    public static boolean verifyFormat() {
        formatCompatVerified = LightFormatGate.verify();
        return formatCompatVerified;
    }

    /** Effective enable = config on AND light-format compat proven. */
    public static boolean effectiveEnabled(boolean configured) {
        return configured && formatCompatVerified;
    }

    /** Parallel light workers: cores-2 (main tick + chunk IO keep cores), clamp [1, cores]. */
    public static int lightWorkers(int cores, int configured) {
        if (cores < 1) throw new IllegalArgumentException("cores<1");
        if (configured > 0) return Math.min(configured, cores);
        return Math.max(1, cores - 2);
    }
}
