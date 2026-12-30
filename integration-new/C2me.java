package org.dreeam.leaf.config.modules.opt;

import org.dreeam.leaf.config.ConfigCategory;
import org.dreeam.leaf.config.ConfigModule;
import org.dreeam.leaf.config.annotations.ConfigClassInfo;
import org.dreeam.leaf.config.annotations.ConfigInfo;

// Patatas Leaf: C2ME chunk-threading config (new config API, Leaf 26.2+:
// ConfigModule + @ConfigClassInfo/@ConfigInfo; integration/ keeps
// the old ConfigModules API for 26.1.2 and older). Default off =
// stock Leaf. NOT WIRED into Moonrise chunk engine; enabled is a no-op (warn logged).
@ConfigClassInfo(category = ConfigCategory.PERF, name = "c2me", comments = {
    """C2ME chunk threading delta (Patatas Leaf). NOT WIRED YET: default off, and enabled=true currently does nothing (stock Moonrise chunk system). Do not enable expecting a gain until delta wiring + audit gates land."""
})
public class C2me implements ConfigModule {

    @ConfigInfo(name = "enabled")
    public static boolean enabled = false;


    @Override
    public void onLoaded() {
        if (enabled) {
            org.slf4j.LoggerFactory.getLogger("PatatasLeaf").warn(
                "performance.c2me.enabled=true but C2ME is not wired into the Moonrise chunk engine yet; ignoring, stock chunk system stays active.");
        }
    }
}
