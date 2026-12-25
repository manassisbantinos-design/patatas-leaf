package org.dreeam.leaf.ferrite;

import java.util.Collection;
import java.util.Objects;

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
        FastMap.Builder<S> builder = FastMap.builder(sizes);
        int[] indices = new int[states.size()];
        int i = 0;
        for (S state : states) {
            int[] coords = new int[sizes.length];
            for (int p = 0; p < sizes.length; p++) {
                coords[p] = valueIndex.valueIndex(state, p);
            }
            indices[i++] = FastMap.indexOf(coords, sizes);
            builder.put(coords, state);
        }
        FastMap<S> map = builder.build();
        map.validateComplete();
        i = 0;
        for (S state : states) {
            setter.setFastMap(state, map, indices[i++]);
        }
        return map;
    }

    /**
     * Early-boot gate. StateDefinitions are built during registry
     * bootstrap, before Leaf config modules load, so the config flag
     * alone cannot decide neighbour-table vs FastMap construction.
     * Gate construction on a system property (set by PatatasMC app /
     * start script from the same config value); FerriteConfig flag
     * remains the runtime/logged state. Default off = vanilla.
     */
    public static boolean constructionEnabled() {
        return Boolean.getBoolean("patatas.ferrite-fastmap")
            || FerriteConfig.fastMapEnabled();
    }
}
