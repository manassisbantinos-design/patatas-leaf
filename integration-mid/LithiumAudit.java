package org.dreeam.leaf.config.modules.opt;

import org.dreeam.leaf.config.ConfigCategory;
import org.dreeam.leaf.config.ConfigModule;

// Patatas Leaf: Lithium audit config (mid config API, Leaf 26.2:
// abstract ConfigModule + basePath() + globalConfig.getBoolean/getInt;
// integration-new/ is 26.3 annotations, integration/ old ConfigModules <=26.1.2). Default off =
// stock Leaf. Leaf already ships Lithium-derived patches; audit surface only, enabled is a no-op (warn logged).
public class LithiumAudit extends ConfigModule {

    public String basePath() {
        return ConfigCategory.PERF.basePath() + ".lithium-audit";
    }

    public static boolean enabled = false;


    @Override
    public void onLoaded() {
        enabled = globalConfig.getBoolean(basePath() + ".enabled", enabled,
            "Lithium audit (Patatas Leaf): Leaf already ships Lithium-derived patches, this is NOT a re-port. NOT WIRED YET: enabled=true currently does nothing (audit surface only).");
        if (enabled) {
            org.slf4j.LoggerFactory.getLogger("PatatasLeaf").warn(
                "performance.lithium-audit.enabled=true but Lithium here is audit-only (Leaf already ships Lithium-derived patches, no tick wiring yet); ignoring, stock behaviour stays active.");
        }
    }
}
