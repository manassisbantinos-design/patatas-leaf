// Patatas Leaf prototype — C2ME (LGPL-3.0) chunk-threading config
// surface, NOT wired into Leaf/Moonrise chunk engine.
// Audit: C2ME-MOONRISE-AUDIT.md. Moonrise already async; delta =
// per-chunk parallel worldgen stages. Default off, triple-gated.
package org.dreeam.leaf.c2me;

public final class C2meConfig {
    public static final String KEY = "performance.c2me";
    public static final boolean DEFAULT_ENABLED = false;
    private static volatile boolean benchmarkProven = false;
    private static volatile boolean seedParityVerified = false;
    private static volatile boolean corruptionSoakPassed = false;
    private C2meConfig() {}

    public static void setBenchmarkProven(boolean v) { benchmarkProven = v; }
    public static void setSeedParityVerified(boolean v) { seedParityVerified = v; }
    public static void setCorruptionSoakPassed(boolean v) { corruptionSoakPassed = v; }

    /** Effective = configured AND all three gates proven. */
    public static boolean effectiveEnabled(boolean configured) {
        return configured && benchmarkProven && seedParityVerified
                && corruptionSoakPassed;
    }

    /** Gen workers: cores-2 (main tick + Moonrise IO keep cores), clamp [1,cores]. */
    public static int genWorkers(int cores, int configured) {
        if (cores < 1) throw new IllegalArgumentException("cores<1");
        if (configured > 0) return Math.min(configured, cores);
        return Math.max(1, cores - 2);
    }

    /** Stage toggles; lighting stage also needs ScalableLux gate. */
    public enum Stage { WORLDGEN, IO, LIGHTING }
    public static boolean stageEnabled(Stage s, boolean configured,
                                       boolean scalableLuxEffective) {
        if (!effectiveEnabled(configured)) return false;
        return s != Stage.LIGHTING || scalableLuxEffective;
    }
}
