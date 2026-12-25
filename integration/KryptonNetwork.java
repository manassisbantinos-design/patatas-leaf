package org.dreeam.leaf.config.modules.opt;

import org.dreeam.leaf.config.ConfigModules;
import org.dreeam.leaf.config.EnumConfigCategory;
import org.dreeam.leaf.krypton.KryptonConfig;

// Patatas Leaf: Krypton (LGPL-3.0-only upstream) network delta config.
// Auto-discovered by LeafConfig package scan. Default off = stock
// Leaf Netty path (A/B + rollback). NOTE: flag + policy sources
// compile into paperclip; Netty handler wiring is the next step,
// not yet applied. Join + Bedrock/Geyser smoke tests gate enable.
public class KryptonNetwork extends ConfigModules {

    public String getBasePath() {
        return EnumConfigCategory.PERF.getBaseKeyName() + ".krypton";
    }

    public static boolean enabled = false;

    @Override
    public void onLoaded() {
        config.addCommentRegionBased(getBasePath(), """
                Krypton network flush consolidation (Patatas Leaf).
                Batches small packets, compresses only when it pays.
                Default off until A/B benchmarked with players.""",
            """
                Krypton 网络刷新合并 (Patatas Leaf)。
                默认关闭，基准测试通过后再开启.""");
        enabled = config.getBoolean(getBasePath() + ".enabled", enabled);
        KryptonConfig.setEnabled(enabled);
    }
}
