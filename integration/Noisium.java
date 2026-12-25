package org.dreeam.leaf.config.modules.opt;
import org.dreeam.leaf.config.ConfigModules;
import org.dreeam.leaf.config.EnumConfigCategory;
// Patatas Leaf: Noisium worldgen config (default off, seed-parity gated).
// NOT wired into worldgen yet.
public class Noisium extends ConfigModules {
    public String getBasePath() { return EnumConfigCategory.PERF.getBaseKeyName() + ".noisium"; }
    public static boolean enabled = false;
    @Override public void onLoaded() {
        enabled = config.getBoolean(getBasePath() + ".enabled", enabled);
    }
}
