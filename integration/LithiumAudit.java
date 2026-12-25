package org.dreeam.leaf.config.modules.opt;
import org.dreeam.leaf.config.ConfigModules;
import org.dreeam.leaf.config.EnumConfigCategory;
// Patatas Leaf: Lithium audit config (default off).
// Leaf already ships Lithium-derived patches; NOT a re-port.
// See LITHIUM-AUDIT.md. Audit surface only, no tick wiring.
public class LithiumAudit extends ConfigModules {
    public String getBasePath() { return EnumConfigCategory.PERF.getBaseKeyName() + ".lithium-audit"; }
    public static boolean enabled = false;
    @Override public void onLoaded() {
        enabled = config.getBoolean(getBasePath() + ".enabled", enabled);
    }
}
