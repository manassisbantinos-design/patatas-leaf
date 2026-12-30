package org.dreeam.leaf.config.modules.opt;

import org.dreeam.leaf.config.ConfigCategory;
import org.dreeam.leaf.config.ConfigModule;
import org.dreeam.leaf.config.annotations.ConfigClassInfo;
import org.dreeam.leaf.config.annotations.ConfigInfo;

// Patatas Leaf: Noisium worldgen config (new config API, Leaf 26.2+:
// ConfigModule + @ConfigClassInfo/@ConfigInfo; integration/ keeps
// the old ConfigModules API for 26.1.2 and older). Default off =
// stock Leaf. NOT WIRED into worldgen; enabled is a no-op (warn logged), seed-parity gated.
@ConfigClassInfo(category = ConfigCategory.PERF, name = "noisium", comments = {
    """Noisium worldgen noise (Patatas Leaf). NOT WIRED YET: default off, and enabled=true currently does nothing (stock worldgen). Do not enable expecting a gain until worldgen wiring + seed-parity proof land."""
})
public class Noisium implements ConfigModule {

    @ConfigInfo(name = "enabled")
    public static boolean enabled = false;


    @Override
    public void onLoaded() {
        if (enabled) {
            org.slf4j.LoggerFactory.getLogger("PatatasLeaf").warn(
                "performance.noisium.enabled=true but Noisium is not wired into worldgen yet; ignoring, stock worldgen stays active.");
        }
    }
}
