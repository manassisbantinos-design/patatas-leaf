package org.dreeam.leaf.config.modules.opt;

import org.dreeam.leaf.config.ConfigModules;
import org.dreeam.leaf.config.EnumConfigCategory;
import org.dreeam.leaf.ferrite.FastMapHooks;
import org.dreeam.leaf.ferrite.FerriteConfig;
import org.slf4j.LoggerFactory;

// Patatas Leaf: FerriteCore FastMap (MIT idea) config module.
// Auto-discovered by LeafConfig package scan (org.dreeam.leaf.config.modules).
// Default off = vanilla neighbour-Table path (A/B + rollback).
// NOTE: flag + FastMap sources compile into paperclip; the NMS
// StateHolder hook is applied in CI by scripts/apply-ferrite-nms.py
// (first in CI29; CI19 jar had no hook). Proof log when constructed:
// 'Ferrite FastMap engaged'. Default remains OFF until A/B passes.
// Construction happens during registry bootstrap, BEFORE this config
// loads, so enabled=true alone engages nothing: the JVM must also
// start with -Dpatatas.ferrite-fastmap=true (app/start script sets
// it from the same config value). onLoaded warns on any mismatch
// between this flag and the FastMaps actually constructed.
public class FerriteFastMap extends ConfigModules {

    public String getBasePath() {
        return EnumConfigCategory.PERF.getBaseKeyName() + ".ferrite-fastmap";
    }

    public static boolean enabled = false;

    @Override
    public void onLoaded() {
        config.addCommentRegionBased(getBasePath(), """
                FerriteCore FastMap blockstate neighbours (Patatas Leaf).
                One flat array per block instead of a neighbour table per
                state. Aims to save idle RAM (unproven until A/B). Default off until A/B benchmarked.
                enabled=true alone does NOT engage it: state definitions
                build before config load, so the JVM must also start with
                -Dpatatas.ferrite-fastmap=true (and restart to change).""",
            """
                FerriteCore FastMap 方块状态邻居表 (Patatas Leaf)。
                默认关闭，基准测试通过后再开启。
                仅 enabled=true 不会生效:还需 JVM 启动参数
                -Dpatatas.ferrite-fastmap=true 并重启.""");
        enabled = config.getBoolean(getBasePath() + ".enabled", enabled);
        FerriteConfig.setFastMapEnabled(enabled);
        String mismatch = FastMapHooks.configMismatchWarning(enabled);
        if (mismatch != null) {
            LoggerFactory.getLogger("PatatasLeaf").warn(mismatch);
        }
    }
}
