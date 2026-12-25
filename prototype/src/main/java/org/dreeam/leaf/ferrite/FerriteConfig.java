// Patatas Leaf prototype config flag — not compiled/shipped yet.
// Integration: Leaf config `performance.ferrite-fastmap` (default false).
// When false, vanilla neighbour-Table path is used unchanged (A/B +
// rollback). When true, StateHolder.with(...) resolves neighbours via
// FastMap index arithmetic. Log once at boot.
package org.dreeam.leaf.ferrite;

import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;

/**
 * Single flag holder + tolerant parsing for the Leaf config value.
 *
 * <p>Parsing policy: {@link #parse(String)} is strict (unknown token =
 * IllegalArgumentException, so a typo is loud in tests), while
 * {@link #parseOrDefault(String, boolean)} is the boot-path variant:
 * null/blank/unknown falls back to the default (off) instead of
 * crashing the server over a config typo. The boot log line always
 * states the effective value, so a silent fallback is still visible.
 */
public final class FerriteConfig {
    public static final String SECTION = "performance";
    public static final String NAME = "ferrite-fastmap";
    public static final String KEY = SECTION + "." + NAME;
    public static final boolean DEFAULT_ENABLED = false;

    private static volatile boolean fastMapEnabled = DEFAULT_ENABLED;

    private FerriteConfig() {}

    public static boolean fastMapEnabled() {
        return fastMapEnabled;
    }

    /** Called by Leaf config loader patch; also logs the boot line. */
    public static void setFastMapEnabled(boolean enabled) {
        fastMapEnabled = enabled;
        System.out.println(bootLogLine(enabled));
    }

    public static String bootLogLine(boolean enabled) {
        return "[PatatasLeaf] Ferrite FastMap " + (enabled ? "on" : "off")
            + " (" + KEY + "=" + enabled + ")";
    }

    /** Test/dev only: restore default without logging. */
    public static void resetForTests() {
        fastMapEnabled = DEFAULT_ENABLED;
    }

    /**
     * Strict parse. Accepts (case-insensitive, surrounding whitespace
     * ignored): true/yes/on/1 and false/no/off/0.
     */
    public static boolean parse(String raw) {
        Objects.requireNonNull(raw, "raw");
        String token = raw.trim().toLowerCase(Locale.ROOT);
        switch (token) {
            case "true":
            case "yes":
            case "on":
            case "1":
                return true;
            case "false":
            case "no":
            case "off":
            case "0":
                return false;
            default:
                throw new IllegalArgumentException(
                    "invalid boolean for " + KEY + ": '" + raw + "'");
        }
    }

    /** Boot-path parse: null/blank/unknown returns {@code fallback}. */
    public static boolean parseOrDefault(String raw, boolean fallback) {
        if (raw == null || raw.trim().isEmpty()) return fallback;
        try {
            return parse(raw);
        } catch (IllegalArgumentException unknown) {
            return fallback;
        }
    }

    /**
     * Apply from a flattened config map (key = {@link #KEY}). Returns
     * true if the key was present. Unknown values fall back to
     * {@link #DEFAULT_ENABLED} via {@link #parseOrDefault}.
     */
    public static boolean applyFromMap(Map<String, String> flattenedConfig) {
        Objects.requireNonNull(flattenedConfig, "flattenedConfig");
        if (!flattenedConfig.containsKey(KEY)) return false;
        setFastMapEnabled(parseOrDefault(flattenedConfig.get(KEY), DEFAULT_ENABLED));
        return true;
    }

    /** Same as {@link #applyFromMap(Map)} for java.util.Properties. */
    public static boolean applyFromProperties(Properties properties) {
        Objects.requireNonNull(properties, "properties");
        if (!properties.containsKey(KEY)) return false;
        setFastMapEnabled(
            parseOrDefault(properties.getProperty(KEY), DEFAULT_ENABLED));
        return true;
    }
}
