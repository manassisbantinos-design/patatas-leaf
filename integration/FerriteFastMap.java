package org.dreeam.leaf.config.modules.opt;

import org.dreeam.leaf.config.ConfigModules;
import org.dreeam.leaf.config.EnumConfigCategory;
import org.dreeam.leaf.ferrite.FerriteConfig;

// Patatas Leaf: FerriteCore FastMap (MIT idea) config module.
// Auto-discovered by LeafConfig package scan (org.dreeam.leaf.config.modules).
// Default off = vanilla neighbour-Table path (A/B + rollback).
// NOTE: flag + FastMap sources compile into paperclip; the NMS
// StateHolder hook (patches/0001) is the next step, not yet applied.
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
                state. Saves idle RAM. Default off until A/B benchmarked.""",
            """
                FerriteCore FastMap 方块状态邻居表 (Patatas Leaf).
                默认关闭，基准测试通过后再开启.""");
        enabled = config.getBoolean(getBasePath() + ".enabled", enabled);
        FerriteConfig.setFastMapEnabled(enabled);
    }
}
