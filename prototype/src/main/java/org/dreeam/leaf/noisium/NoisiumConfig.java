// Patatas Leaf prototype — Noisium (LGPL-3.0) worldgen-noise config
// surface, not wired into worldgen yet. Seed-parity gate: optimised
// noise must produce identical terrain for fixed seeds before enable.
package org.dreeam.leaf.noisium;

public final class NoisiumConfig {
    public static final String KEY = "performance.noisium";
    public static final boolean DEFAULT_ENABLED = false;
    private static volatile boolean parityVerified = false;
    private NoisiumConfig() {}

    public static void setParityVerified(boolean v) { parityVerified = v; }

    /** Effective enable = config on AND seed-parity test passed. */
    public static boolean effectiveEnabled(boolean configured) {
        return configured && parityVerified;
    }
}
