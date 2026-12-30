package org.dreeam.leaf.config.modules.opt;

import org.dreeam.leaf.config.ConfigCategory;
import org.dreeam.leaf.config.ConfigModule;
import org.dreeam.leaf.config.annotations.ConfigClassInfo;
import org.dreeam.leaf.config.annotations.ConfigInfo;

// Patatas Leaf: ModernFix subset config (new config API, Leaf 26.2+:
// ConfigModule + @ConfigClassInfo/@ConfigInfo; integration/ keeps
// the old ConfigModules API for 26.1.2 and older). Default off =
// stock Leaf. PARTIALLY wired: only Done hook runs; enabled currently effectively no-op.
@ConfigClassInfo(category = ConfigCategory.PERF, name = "modernfix", comments = {
    """ModernFix server subset (Patatas Leaf). PARTIALLY WIRED: only the Done hook runs; no deferrable-task, reload-cache or trim-hook call sites yet, so enabled=true is currently effectively a no-op. Default off until those land and A/B is benchmarked."""
})
public class ModernFixSubset implements ConfigModule {

    @ConfigInfo(name = "enabled")
    public static boolean enabled = false;


    @Override
    public void onLoaded() {
        org.dreeam.leaf.modernfix.ModernFixConfig.setEnabled(enabled);
    }
}
