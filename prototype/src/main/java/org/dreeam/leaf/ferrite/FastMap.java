// Patatas Leaf prototype — NOT compiled in this VM (no JDK), not shipped.
// Idea MIT-attributed to FerriteCore (summary.md point 2): one flat
// array per block, multi-dimensional index by property-value indices,
// instead of a neighbour Table per state. See ../../FASTMAP-PATCH-DESIGN.md
package org.dreeam.leaf.ferrite;

import java.util.Arrays;
import java.util.Objects;

/**
 * Flat multi-dimensional map from property-value coordinates to states.
 * Coordinate p has {@code sizes[p]} possible values (0..sizes[p]-1).
 * Index is mixed-radix: index = sum(coord[p] * strides[p]),
 * strides[0]=1, strides[p]=sizes[0]*...*sizes[p-1].
 * Neighbour lookup (change one property) is pure index arithmetic:
 * O(1), no per-state neighbour table. Memory O(states).
 */
public final class FastMap<S> {
    private final S[] states;
    private final int[] sizes;
    private final int[] strides;

    private FastMap(S[] states, int[] sizes, int[] strides) {
        this.states = states;
        this.sizes = sizes;
        this.strides = strides;
    }

    /**
     * Build from states already ordered by mixed-radix index.
     * Caller (StateDefinition patch) must place each state at
     * {@link #indexOf(int[], int[])} of its property-value indices,
     * then call {@link #validateComplete()} once at boot in dev builds.
     */
    public static <S> FastMap<S> of(S[] statesByIndex, int[] sizes) {
        Objects.requireNonNull(statesByIndex, "statesByIndex");
        Objects.requireNonNull(sizes, "sizes");
        int[] strides = stridesFor(sizes);
        int expected = totalStates(sizes);
        if (statesByIndex.length != expected) {
            throw new IllegalArgumentException(
                "states length " + statesByIndex.length + " != product(sizes) " + expected);
        }
        return new FastMap<>(statesByIndex, sizes.clone(), strides);
    }

    public static int[] stridesFor(int[] sizes) {
        int[] strides = new int[sizes.length];
        int stride = 1;
        for (int p = 0; p < sizes.length; p++) {
            if (sizes[p] <= 0) throw new IllegalArgumentException("size<=0 at " + p);
            strides[p] = stride;
            stride = Math.multiplyExact(stride, sizes[p]);
        }
        return strides;
    }

    public static int totalStates(int[] sizes) {
        int total = 1;
        for (int size : sizes) {
            if (size <= 0) throw new IllegalArgumentException("size<=0");
            total = Math.multiplyExact(total, size);
        }
        return total;
    }

    public static int indexOf(int[] coords, int[] sizes) {
        int[] strides = stridesFor(sizes);
        if (coords.length != sizes.length) throw new IllegalArgumentException("coords length");
        int index = 0;
        for (int p = 0; p < coords.length; p++) {
            checkCoord(p, coords[p], sizes[p]);
            index += coords[p] * strides[p];
        }
        return index;
    }

    public int size() { return states.length; }
    public int properties() { return sizes.length; }
    public S get(int index) { return states[index]; }

    public int coord(int index, int property) {
        checkProperty(property);
        return (index / strides[property]) % sizes[property];
    }

    /** Index of the neighbour state with property=valueIndex, others unchanged. */
    public int neighbourIndex(int index, int property, int valueIndex) {
        checkProperty(property);
        checkCoord(property, valueIndex, sizes[property]);
        int current = coord(index, property);
        return index + (valueIndex - current) * strides[property];
    }

    public S neighbour(int index, int property, int valueIndex) {
        return states[neighbourIndex(index, property, valueIndex)];
    }

    /** Dev/boot validation: no holes, every neighbour round-trips. */
    public void validateComplete() {
        for (int i = 0; i < states.length; i++) {
            if (states[i] == null) throw new IllegalStateException("hole at index " + i);
            for (int p = 0; p < sizes.length; p++) {
                int original = coord(i, p);
                for (int v = 0; v < sizes[p]; v++) {
                    int n = neighbourIndex(i, p, v);
                    if (neighbourIndex(n, p, original) != i) {
                        throw new IllegalStateException(
                            "round-trip failed index=" + i + " property=" + p + " value=" + v);
                    }
                }
            }
        }
    }

    private void checkProperty(int property) {
        if (property < 0 || property >= sizes.length) {
            throw new IndexOutOfBoundsException("property " + property);
        }
    }

    private static void checkCoord(int property, int value, int size) {
        if (value < 0 || value >= size) {
            throw new IndexOutOfBoundsException(
                "property " + property + " value " + value + " size " + size);
        }
    }

    @Override public String toString() {
        return "FastMap[sizes=" + Arrays.toString(sizes) + ", states=" + states.length + "]";
    }
}
