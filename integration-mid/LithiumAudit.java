package org.dreeam.leaf.config.modules.opt;

import org.bukkit.configuration.file.YamlConfiguration;
import org.dreeam.leaf.config.ConfigCategory;
import org.dreeam.leaf.config.ConfigModule;
import org.dreeam.leaf.config.annotations.ConfigInfo;

// Patatas Leaf: Lithium audit config (mid config API, Leaf 26.2:
// ConfigModule + @ConfigInfo(category,name) + onLoaded(YamlConfiguration);
// integration-new/ is 26.3 annotations, integration/ old ConfigModules <=26.1.2). Default off =
// stock Leaf. Leaf already ships Lithium-derived patches; audit surface only, enabled is a no-op (warn logged).
@ConfigInfo(category = ConfigCategory.OPTIMIZATIONS, name = "lithium-audit")
public class LithiumAudit extends ConfigModule {

    public static boolean enabled = false;


    @Override
    public void onLoaded(YamlConfiguration config) {
        enabled = getBoolean(config, "enabled", enabled,
            "Lithium audit (Patatas Leaf): Leaf already ships Lithium-derived patches, this is NOT a re-port. NOT WIRED YET: enabled=true currently does nothing (audit surface only).");
        if (enabled) {
            org.slf4j.LoggerFactory.getLogger("PatatasLeaf").warn(
                "performance.lithium-audit.enabled=true but Lithium here is audit-only (Leaf already ships Lithium-derived patches, no tick wiring yet); ignoring, stock behaviour stays active.");
        }
    }
}
