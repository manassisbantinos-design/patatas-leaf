package org.dreeam.leaf.config.modules.opt;
import org.dreeam.leaf.config.ConfigModules;
import org.dreeam.leaf.config.EnumConfigCategory;
// Patatas Leaf: ScalableLux parallel lighting config (default off).
// NOT wired into light engine yet; audit in SCALABLELUX-NOISIUM-THREADTWEAK.md.
public class ScalableLux extends ConfigModules {
    public String getBasePath() { return EnumConfigCategory.PERF.getBaseKeyName() + ".scalable-lux"; }
    public static boolean enabled = false;
    @Override public void onLoaded() {
        enabled = config.getBoolean(getBasePath() + ".enabled", enabled);
    }
}
