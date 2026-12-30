package org.dreeam.leaf.config.modules.opt;

import org.dreeam.leaf.config.ConfigCategory;
import org.dreeam.leaf.config.ConfigModule;
import org.dreeam.leaf.config.annotations.ConfigClassInfo;
import org.dreeam.leaf.config.annotations.ConfigInfo;

// Patatas Leaf: ScalableLux lighting config (new config API, Leaf 26.2+:
// ConfigModule + @ConfigClassInfo/@ConfigInfo; integration/ keeps
// the old ConfigModules API for 26.1.2 and older). Default off =
// stock Leaf. NOT WIRED into light engine; enabled is a no-op (warn logged).
@ConfigClassInfo(category = ConfigCategory.PERF, name = "scalable-lux", comments = {
    """ScalableLux parallel lighting (Patatas Leaf). NOT WIRED YET: default off, and enabled=true currently does nothing (stock lighting). Do not enable expecting a gain until light-engine wiring + format-compat proof land."""
})
public class ScalableLux implements ConfigModule {

    @ConfigInfo(name = "enabled")
    public static boolean enabled = false;


    @Override
    public void onLoaded() {
        if (enabled) {
            org.slf4j.LoggerFactory.getLogger("PatatasLeaf").warn(
                "performance.scalable-lux.enabled=true but ScalableLux is not wired into the light engine yet; ignoring, stock lighting stays active.");
        }
    }
}
