// Patatas Leaf prototype config flag — not compiled/shipped yet.
// Integration: Leaf config `performance.ferrite-fastmap` (default false).
// When false, vanilla neighbour-Table path is used unchanged (A/B +
// rollback). When true, StateHolder.with(...) resolves neighbours via
// FastMap index arithmetic. Log once at boot.
package org.dreeam.leaf.ferrite;

public final class FerriteConfig {
    public static final String KEY = "performance.ferrite-fastmap";

    private static volatile boolean fastMapEnabled = false;

    private FerriteConfig() {}

    public static boolean fastMapEnabled() {
        return fastMapEnabled;
    }

    /** Called by Leaf config loader patch; also logs the boot line. */
    public static void setFastMapEnabled(boolean enabled) {
        fastMapEnabled = enabled;
        System.out.println("[PatatasLeaf] Ferrite FastMap " + (enabled ? "on" : "off")
            + " (" + KEY + "=" + enabled + ")");
    }
}
