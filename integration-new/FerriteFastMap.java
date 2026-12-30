package org.dreeam.leaf.config.modules.opt;

import org.dreeam.leaf.config.ConfigCategory;
import org.dreeam.leaf.config.ConfigModule;
import org.dreeam.leaf.config.annotations.ConfigClassInfo;
import org.dreeam.leaf.config.annotations.ConfigInfo;

// Patatas Leaf: FerriteCore FastMap config (new config API, Leaf 26.2+:
// ConfigModule + @ConfigClassInfo/@ConfigInfo; integration/ keeps
// the old ConfigModules API for 26.1.2 and older). Default off =
// stock Leaf. enabled=true alone engages nothing: state definitions build before config load, JVM must also start with -Dpatatas.ferrite-fastmap=true (restart to change). onLoaded warns on flag/FastMap mismatch.
@ConfigClassInfo(category = ConfigCategory.PERF, name = "ferrite-fastmap", comments = {
    """FerriteCore FastMap blockstate neighbours (Patatas Leaf). One flat array per block instead of a neighbour table per state. Aims to save idle RAM (unproven until A/B). Default off until A/B benchmarked. enabled=true alone does NOT engage it: also needs -Dpatatas.ferrite-fastmap=true and restart."""
})
public class FerriteFastMap implements ConfigModule {

    @ConfigInfo(name = "enabled")
    public static boolean enabled = false;


    @Override
    public void onLoaded() {
        org.dreeam.leaf.ferrite.FerriteConfig.setFastMapEnabled(enabled);
        String mismatch = org.dreeam.leaf.ferrite.FastMapHooks
            .configMismatchWarning(enabled);
        if (mismatch != null) {
            org.slf4j.LoggerFactory.getLogger("PatatasLeaf").warn(mismatch);
        }
    }
}
