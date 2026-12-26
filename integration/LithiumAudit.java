package org.dreeam.leaf.config.modules.opt;

import org.dreeam.leaf.config.ConfigModules;
import org.dreeam.leaf.config.EnumConfigCategory;
import org.slf4j.LoggerFactory;

// Patatas Leaf: Lithium audit config (default off).
// Leaf already ships Lithium-derived patches; NOT a re-port.
// See LITHIUM-AUDIT.md. Audit surface only, no tick wiring:
// nothing in production consumes `enabled` (only the draft
// patches/0009 tick_scheduler hunk reads it, and even there
// LithiumAuditConfig.portAllowed also needs benchmarkProven +
// parityVerified, whose setters only tests call). Setting
// performance.lithium-audit.enabled=true is currently a NO-OP
// (stock Leaf Lithium-derived patches stay as they are, warn
// logged on load). Wiring still missing: context-regen + apply
// 0009 after the LITHIUM-BENCHMARK-PLAN.md gates pass.
public class LithiumAudit extends ConfigModules {

    public String getBasePath() {
        return EnumConfigCategory.PERF.getBaseKeyName() + ".lithium-audit";
    }

    public static boolean enabled = false;

    @Override
    public void onLoaded() {
        config.addCommentRegionBased(getBasePath(), """
                Lithium audit (Patatas Leaf): Leaf already ships
                Lithium-derived patches, this is NOT a re-port.
                NOT WIRED YET: default off, and enabled=true currently
                does nothing (audit surface only, no tick wiring).
                Do not enable expecting a gain until the tick_scheduler
                candidate (patches/0009) passes its benchmark/parity
                gates and is actually wired.""",
            """
                Lithium 审计 (Patatas Leaf):Leaf 已包含 Lithium 衍生补丁,
                这不是重新移植。尚未接入:默认关闭,enabled=true 目前
                无任何效果(仅审计界面,无 tick 接入)。""");
        enabled = config.getBoolean(getBasePath() + ".enabled", enabled);
        if (enabled) {
            LoggerFactory.getLogger("PatatasLeaf").warn(
                "performance.lithium-audit.enabled=true but Lithium here is audit-only (Leaf already ships Lithium-derived patches, no tick wiring yet); ignoring, stock behaviour stays active.");
        }
    }
}
