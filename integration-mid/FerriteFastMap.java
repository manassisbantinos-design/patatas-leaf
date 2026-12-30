package org.dreeam.leaf.config.modules.opt;

import org.bukkit.configuration.file.YamlConfiguration;
import org.dreeam.leaf.config.ConfigCategory;
import org.dreeam.leaf.config.ConfigModule;
import org.dreeam.leaf.config.annotations.ConfigInfo;

// Patatas Leaf: FerriteCore FastMap config (mid config API, Leaf 26.2:
// ConfigModule + @ConfigInfo(category,name) + onLoaded(YamlConfiguration);
// integration-new/ is 26.3 annotations, integration/ old ConfigModules <=26.1.2). Default off =
// stock Leaf. enabled=true alone engages nothing: state definitions build before config load, JVM must also start with -Dpatatas.ferrite-fastmap=true (restart to change). onLoaded warns on flag/FastMap mismatch.
@ConfigInfo(category = ConfigCategory.OPTIMIZATIONS, name = "ferrite-fastmap")
public class FerriteFastMap extends ConfigModule {

    public static boolean enabled = false;


    @Override
    public void onLoaded(YamlConfiguration config) {
        enabled = getBoolean(config, "enabled", enabled,
            "FerriteCore FastMap blockstate neighbours (Patatas Leaf). One flat array per block instead of a neighbour table per state. Aims to save idle RAM (unproven until A/B). Default off until A/B benchmarked. enabled=true alone does NOT engage it: also needs -Dpatatas.ferrite-fastmap=true and restart.");
        org.dreeam.leaf.ferrite.FerriteConfig.setFastMapEnabled(enabled);
        String mismatch = org.dreeam.leaf.ferrite.FastMapHooks
            .configMismatchWarning(enabled);
        if (mismatch != null) {
            org.slf4j.LoggerFactory.getLogger("PatatasLeaf").warn(mismatch);
        }
    }
}
