package org.dreeam.leaf.ferrite;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * NMS glue for the StateHolder FastMap hook, kept NMS-free so it is
 * unit-testable without generated Minecraft sources.
 *
 * <p>The paperweight patch (patches/0001) calls
 * {@link #initialize(Collection, int[], ValueIndex, Setter)} from
 * StateDefinition.createMultiPropertyStates / createSinglePropertyStates
 * instead of vanilla neighbour-table population, and
 * {@code FastMap.neighbour(index, propertyIndex, valueIndex)} from
 * StateHolder.setValueInternal. Property order must be the
 * StateHolder.propertyKeys order everywhere; valueIndex must be
 * Property.getInternalIndex(value) (0..possibleValues-1), which the
 * builder completeness check validates at boot: a wrong order/index
 * mapping fails loud instead of returning wrong neighbours in game.
 */
public final class FastMapHooks {
    // Engagement proof for A/B: boot-only (initialize), never on the
    // neighbour-lookup hot path. Flag off = one gate check, no count,
    // no log. Flag on = counter per wired block/fluid + exactly one
    // log line, on the first FastMap-backed wiring.
    private static final AtomicInteger ENGAGED_BLOCKS = new AtomicInteger();
    private static final AtomicBoolean ENGAGEMENT_LOGGED = new AtomicBoolean();
    private static volatile Consumer<String> engagementLog = System.out::println;

    private FastMapHooks() {}

    /** valueIndex of state's current value for property p. */
    @FunctionalInterface
    public interface ValueIndex<S> {
        int valueIndex(S state, int property);
    }

    /** Store shared map + own index on the state (StateHolder fields). */
    @FunctionalInterface
    public interface Setter<S> {
        void setFastMap(S state, FastMap<S> map, int index);
    }

    /**
     * Build one FastMap for all states of a block/fluid and wire each
     * state to it. Singleton (0 properties, 1 state) works: sizes=[]
     * gives a 1-slot map. Throws on duplicate/missing slots.
     */
    public static <S> FastMap<S> initialize(
            Collection<S> states, int[] sizes,
            ValueIndex<S> valueIndex, Setter<S> setter) {
        Objects.requireNonNull(states, "states");
        Objects.requireNonNull(sizes, "sizes");
        Objects.requireNonNull(valueIndex, "valueIndex");
        Objects.requireNonNull(setter, "setter");
        if (states.isEmpty()) {
            throw new IllegalArgumentException("no states");
        }
        // Fail before wiring anything if the count cannot fill the map:
        // neighbour tables are already skipped at this point, so a
        // half-wired block would crash on first with() in game.
        int expected = FastMap.totalStates(sizes);
        if (states.size() != expected) {
            throw new IllegalArgumentException(
                "states " + states.size() + " != product(sizes) " + expected);
        }
        // Snapshot: callers pass live views (Map.values(), ImmutableList).
        List<S> snapshot = new ArrayList<>(states);
        FastMap.Builder<S> builder = FastMap.builder(sizes);
        int[] indices = new int[snapshot.size()];
        for (int i = 0; i < snapshot.size(); i++) {
            S state = Objects.requireNonNull(snapshot.get(i), "state " + i);
            int[] coords = new int[sizes.length];
            for (int p = 0; p < sizes.length; p++) {
                coords[p] = valueIndex.valueIndex(state, p);
            }
            // indexOf range-checks every coord: a wrong
            // getInternalIndex mapping fails loud here, at boot.
            indices[i] = FastMap.indexOf(coords, sizes);
            builder.put(coords, state);
        }
        // Builder completeness + duplicate rejection already prove
        // neighbour correctness given correct coords; validateComplete()
        // is O(states*sum(sizes)) and stays a dev/test check, not boot.
        FastMap<S> map = builder.build();
        map.validateNoHoles();
        // Setter must be plain field writes (patatasFastMap/patatasIndex)
        // that cannot throw: there is no generic rollback once wiring
        // starts, and vanilla neighbours were skipped.
        for (int i = 0; i < snapshot.size(); i++) {
            setter.setFastMap(snapshot.get(i), map, indices[i]);
        }
        noteEngagement(snapshot.size());
        return map;
    }

    /**
     * Record one successful FastMap wiring. No-op (returns false)
     * when the construction gate is off, so a flag-off boot emits no
     * signal at all; when on, increments {@link #engagementCount()}
     * and logs exactly once (first wiring), returning true only for
     * that first call. A/B proof: grep the boot log for "engaged".
     */
    static boolean noteEngagement(int states) {
        if (!constructionEnabled()) {
            return false;
        }
        ENGAGED_BLOCKS.incrementAndGet();
        if (!ENGAGEMENT_LOGGED.compareAndSet(false, true)) {
            return false;
        }
        engagementLog.accept("[PatatasLeaf] Ferrite FastMap engaged: "
            + "first FastMap-backed state holder wired (states=" + states
            + ", construction gate on)");
        return true;
    }

    /** Blocks/fluids wired to a FastMap this boot (0 = never engaged). */
    public static int engagementCount() {
        return ENGAGED_BLOCKS.get();
    }

    /** True once the one-time engagement log line has been emitted. */
    public static boolean engagementLogged() {
        return ENGAGEMENT_LOGGED.get();
    }

    /**
     * Warning when the Leaf config flag and the construction that
     * already happened disagree, else null. StateDefinitions build
     * during registry bootstrap, before config modules load, so the
     * config value alone decides nothing: config=true without
     * {@code -Dpatatas.ferrite-fastmap=true} at JVM start leaves
     * vanilla neighbours active while the boot log says "on", and
     * config=false does not roll back a FastMap already wired by
     * that property while the log says "off". The integration
     * module logs this on load; engagementCount is the ground
     * truth (constructionEnabled() after config load would just
     * echo the config flag back when the property is absent).
     */
    public static String configMismatchWarning(boolean configEnabled) {
        int engaged = engagementCount();
        if (configEnabled && engaged == 0) {
            return "performance.ferrite-fastmap.enabled=true but no "
                + "FastMap was constructed (state definitions build "
                + "before config load); vanilla neighbours stay "
                + "active. Restart with "
                + "-Dpatatas.ferrite-fastmap=true to engage it.";
        }
        if (!configEnabled && engaged > 0) {
            return "performance.ferrite-fastmap.enabled=false but "
                + "FastMap is already wired for " + engaged
                + " block/fluid state definitions (via "
                + "-Dpatatas.ferrite-fastmap); config=false does "
                + "not roll it back. Remove the JVM property and "
                + "restart for vanilla neighbours.";
        }
        return null;
    }

    /** Test/dev only: clear counter + once-flag, restore stdout sink. */
    static void resetEngagementForTests() {
        ENGAGED_BLOCKS.set(0);
        ENGAGEMENT_LOGGED.set(false);
        engagementLog = System.out::println;
    }

    /** Test/dev only: capture the engagement line instead of stdout. */
    static void setEngagementLogForTests(Consumer<String> sink) {
        engagementLog = Objects.requireNonNull(sink, "sink");
    }

    /**
     * Early-boot gate. StateDefinitions are built during registry
     * bootstrap, before Leaf config modules load, so the config flag
     * alone cannot decide neighbour-table vs FastMap construction.
     * Gate construction on a system property (set by PatatasMC app /
     * start script from the same config value); FerriteConfig flag
     * remains the runtime/logged state. Default off = vanilla.
     *
     * <p>The property is parsed with the same tokens as the config
     * value ({@link FerriteConfig#parseOrDefault}): Boolean.getBoolean
     * only accepts "true", so a start script forwarding a config
     * value of yes/on/1 would silently construct vanilla neighbours
     * while the config log said on, invalidating the A/B. A present
     * property decides alone, so an explicit
     * {@code -Dpatatas.ferrite-fastmap=false} is a hard rollback
     * override even if the config flag was already set; an absent or
     * unparseable property falls back to the config flag (default
     * off, the safe direction).
     */
    public static boolean constructionEnabled() {
        String property = System.getProperty("patatas.ferrite-fastmap");
        if (property == null) {
            return FerriteConfig.fastMapEnabled();
        }
        return FerriteConfig.parseOrDefault(
            property, FerriteConfig.fastMapEnabled());
    }
}
