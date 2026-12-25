package org.dreeam.leaf.config.modules.opt;
import org.dreeam.leaf.config.ConfigModules;
import org.dreeam.leaf.config.EnumConfigCategory;
// Patatas Leaf: C2ME chunk-threading config (default off, gated).
// NOT wired into Moonrise chunk engine; audit C2ME-MOONRISE-AUDIT.md.
public class C2me extends ConfigModules {
    public String getBasePath() { return EnumConfigCategory.PERF.getBaseKeyName() + ".c2me"; }
    public static boolean enabled = false;
    @Override public void onLoaded() {
        enabled = config.getBoolean(getBasePath() + ".enabled", enabled);
    }
}
