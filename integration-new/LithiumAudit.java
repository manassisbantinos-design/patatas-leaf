package org.dreeam.leaf.config.modules.opt;

import org.dreeam.leaf.config.ConfigCategory;
import org.dreeam.leaf.config.ConfigModule;
import org.dreeam.leaf.config.annotations.ConfigClassInfo;
import org.dreeam.leaf.config.annotations.ConfigInfo;

// Patatas Leaf: Lithium audit config (new config API, Leaf 26.2+:
// ConfigModule + @ConfigClassInfo/@ConfigInfo; integration/ keeps
// the old ConfigModules API for 26.1.2 and older). Default off =
// stock Leaf. Leaf already ships Lithium-derived patches; audit surface only, enabled is a no-op (warn logged).
@ConfigClassInfo(category = ConfigCategory.PERF, name = "lithium-audit", comments = {
    """Lithium audit (Patatas Leaf): Leaf already ships Lithium-derived patches, this is NOT a re-port. NOT WIRED YET: enabled=true currently does nothing (audit surface only)."""
})
public class LithiumAudit implements ConfigModule {

    @ConfigInfo(name = "enabled")
    public static boolean enabled = false;


    @Override
    public void onLoaded() {
        if (enabled) {
            org.slf4j.LoggerFactory.getLogger("PatatasLeaf").warn(
                "performance.lithium-audit.enabled=true but Lithium here is audit-only (Leaf already ships Lithium-derived patches, no tick wiring yet); ignoring, stock behaviour stays active.");
        }
    }
}
