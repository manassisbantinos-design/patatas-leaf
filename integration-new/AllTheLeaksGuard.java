package org.dreeam.leaf.config.modules.opt;

import org.dreeam.leaf.config.ConfigCategory;
import org.dreeam.leaf.config.ConfigModule;
import org.dreeam.leaf.config.annotations.ConfigClassInfo;
import org.dreeam.leaf.config.annotations.ConfigInfo;

// Patatas Leaf: AllTheLeaks guard config (new config API, Leaf 26.2+:
// ConfigModule + @ConfigClassInfo/@ConfigInfo; integration/ keeps
// the old ConfigModules API for 26.1.2 and older). Default off =
// stock Leaf. PARTIALLY wired: enabled only caps NodeEvaluatorCache return pool; clear-on-unload/soak not wired.
@ConfigClassInfo(category = ConfigCategory.PERF, name = "alltheleaks", comments = {
    """AllTheLeaks guard (Patatas Leaf). Default off. enabled=true currently only caps the NodeEvaluator return pool; clear-on-unload and soak leak detection are not wired yet. Benchmark/soak before enabling."""
})
public class AllTheLeaksGuard implements ConfigModule {

    @ConfigInfo(name = "enabled")
    public static boolean enabled = false;


    @Override
    public void onLoaded() {
        org.dreeam.leaf.alltheleaks.LeakGuardConfig.setEnabled(enabled);
    }
}
