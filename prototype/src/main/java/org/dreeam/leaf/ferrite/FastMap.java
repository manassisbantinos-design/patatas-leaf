// Patatas Leaf prototype — NOT compiled in this VM (no JDK), not shipped.
// Idea MIT-attributed to FerriteCore (summary.md point 2): one flat
// array per block, multi-dimensional index by property-value indices,
// instead of a neighbour Table per state. See ../../FASTMAP-PATCH-DESIGN.md
package org.dreeam.leaf.ferrite;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * Flat multi-dimensional map from property-value coordinates to states.
 * Coordinate p has {@code sizes[p]} possible values (0..sizes[p]-1).
 * Index is mixed-radix: index = sum(coord[p] * strides[p]),
 * strides[0]=1, strides[p]=sizes[0]*...*sizes[p-1].
 * Neighbour lookup (change one property) is pure index arithmetic:
 * O(1), no per-state neighbour table. Memory O(states).
 *
 * <p>Instances are immutable after construction (input arrays are
 * defensively copied). Build via {@link #of(Object[], int[])} when the
 * caller already has states in index order, or via {@link Builder}
 * when states arrive in arbitrary order (the StateDefinition case):
 * the builder rejects duplicate slots and incomplete maps, which
 * catches property-order / value-index mapping bugs at boot instead
 * of silently returning wrong neighbours in game.
 */
public final class FastMap<S> {
    /** JVM array-length limit headroom; also guards absurd allocations. */
    public static final int MAX_STATES = Integer.MAX_VALUE - 8;

    // Memory-estimate assumptions (64-bit JVM, compressed oops).
    // Estimates only — measure with BENCHMARK.md, do not quote as fact.
    private static final long OBJECT_HEADER_BYTES = 16;
    private static final long ARRAY_HEADER_BYTES = 16;
    private static final long REF_BYTES = 4;
    private static final long INT_BYTES = 4;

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
     * The array is copied; later caller mutation does not affect the map.
     * Holes (nulls) are allowed here for A/B/dev use but fail
     * {@link #validateNoHoles()} / {@link #validateComplete()}.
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
        return new FastMap<>(statesByIndex.clone(), sizes.clone(), strides);
    }

    public static <S> Builder<S> builder(int[] sizes) {
        return new Builder<>(sizes);
    }

    /** Accumulates states in any order; {@link #build()} requires completeness. */
    public static final class Builder<S> {
        private final int[] sizes;
        private final int[] strides;
        private final S[] states;
        private final boolean[] filled;
        private int filledCount;

        @SuppressWarnings("unchecked")
        private Builder(int[] sizes) {
            Objects.requireNonNull(sizes, "sizes");
            this.sizes = sizes.clone();
            this.strides = stridesFor(this.sizes);
            int total = totalStates(this.sizes);
            this.states = (S[]) new Object[total];
            this.filled = new boolean[total];
        }

        public Builder<S> put(int index, S state) {
            Objects.requireNonNull(state, "state");
            if (index < 0 || index >= states.length) {
                throw new IndexOutOfBoundsException(
                    "index " + index + " states " + states.length);
            }
            if (filled[index]) {
                throw new IllegalStateException(
                    "duplicate state for index " + index
                        + " coords " + Arrays.toString(coordsOf(index, sizes, strides)));
            }
            filled[index] = true;
            states[index] = state;
            filledCount++;
            return this;
        }

        public Builder<S> put(int[] coords, S state) {
            return put(indexOf(coords, sizes), state);
        }

        public int size() { return states.length; }
        public int filledCount() { return filledCount; }
        public int missingCount() { return states.length - filledCount; }
        public boolean isComplete() { return filledCount == states.length; }

        /** First unfilled index, or -1 when complete. For boot diagnostics. */
        public int firstMissingIndex() {
            for (int i = 0; i < filled.length; i++) {
                if (!filled[i]) return i;
            }
            return -1;
        }

        public FastMap<S> build() {
            if (!isComplete()) {
                int missing = firstMissingIndex();
                throw new IllegalStateException(
                    "incomplete FastMap: " + missingCount() + "/" + states.length
                        + " states missing, first at index " + missing
                        + " coords " + Arrays.toString(coordsOf(missing, sizes, strides))
                        + " sizes " + Arrays.toString(sizes));
            }
            // Clone every array: a retained builder reference must not
            // be able to mutate the built map (shared across chunk
            // threads for reads; Builder itself is NOT thread-safe
            // and is boot/single-thread only).
            return new FastMap<>(states.clone(), sizes.clone(), strides.clone());
        }
    }

    // ---- index math (static, mirror-tested in scripts/mirror_test.py) ----

    public static int[] stridesFor(int[] sizes) {
        Objects.requireNonNull(sizes, "sizes");
        int[] strides = new int[sizes.length];
        int stride = 1;
        for (int p = 0; p < sizes.length; p++) {
            if (sizes[p] <= 0) {
                throw new IllegalArgumentException("size<=0 at property " + p);
            }
            strides[p] = stride;
            // Overflow here means product(sizes) > int range: fail loud
            // (ArithmeticException) instead of wrapping to a small map.
            stride = Math.multiplyExact(stride, sizes[p]);
        }
        return strides;
    }

    public static int totalStates(int[] sizes) {
        Objects.requireNonNull(sizes, "sizes");
        int total = 1;
        for (int size : sizes) {
            if (size <= 0) throw new IllegalArgumentException("size<=0");
            total = Math.multiplyExact(total, size);
        }
        if (total > MAX_STATES) {
            throw new IllegalArgumentException(
                "total states " + total + " > MAX_STATES " + MAX_STATES);
        }
        return total;
    }

    public static int indexOf(int[] coords, int[] sizes) {
        Objects.requireNonNull(coords, "coords");
        Objects.requireNonNull(sizes, "sizes");
        if (coords.length != sizes.length) {
            throw new IllegalArgumentException(
                "coords length " + coords.length + " != sizes length " + sizes.length);
        }
        int[] strides = stridesFor(sizes);
        int index = 0;
        for (int p = 0; p < coords.length; p++) {
            checkCoord(p, coords[p], sizes[p]);
            index += coords[p] * strides[p];
        }
        return index;
    }

    public static int[] coordsOf(int index, int[] sizes) {
        Objects.requireNonNull(sizes, "sizes");
        return coordsOf(index, sizes, stridesFor(sizes));
    }

    private static int[] coordsOf(int index, int[] sizes, int[] strides) {
        int total = totalStates(sizes);
        if (index < 0 || index >= total) {
            throw new IndexOutOfBoundsException("index " + index + " states " + total);
        }
        int[] coords = new int[sizes.length];
        for (int p = 0; p < sizes.length; p++) {
            coords[p] = (index / strides[p]) % sizes[p];
        }
        return coords;
    }

    // ---- property / value index helpers (StateDefinition glue) ----

    /** sizes[p] = number of possible values of property p, in definition order. */
    public static int[] sizesOf(List<? extends Collection<?>> possibleValuesPerProperty) {
        Objects.requireNonNull(possibleValuesPerProperty, "possibleValuesPerProperty");
        int[] sizes = new int[possibleValuesPerProperty.size()];
        for (int p = 0; p < sizes.length; p++) {
            Collection<?> values = Objects.requireNonNull(
                possibleValuesPerProperty.get(p), "possible values of property " + p);
            if (values.isEmpty()) {
                throw new IllegalArgumentException("property " + p + " has no values");
            }
            sizes[p] = values.size();
        }
        return sizes;
    }

    /** Index of {@code value} in a property's possible-values list. */
    public static <V> int valueIndex(List<V> possibleValues, V value) {
        Objects.requireNonNull(possibleValues, "possibleValues");
        int index = possibleValues.indexOf(value);
        if (index < 0) {
            throw new IllegalArgumentException(
                "value " + value + " not in possible values " + possibleValues);
        }
        return index;
    }

    /**
     * Coordinates of a state given, per property (definition order), the
     * possible-values list and the state's current value. This is the
     * exact mapping the StateDefinition patch must get right; keeping it
     * here makes it unit-testable without NMS classes.
     */
    public static int[] coordsForValues(
            List<? extends List<?>> possibleValuesPerProperty, List<?> values) {
        Objects.requireNonNull(possibleValuesPerProperty, "possibleValuesPerProperty");
        Objects.requireNonNull(values, "values");
        if (possibleValuesPerProperty.size() != values.size()) {
            throw new IllegalArgumentException(
                "properties " + possibleValuesPerProperty.size()
                    + " != values " + values.size());
        }
        int[] coords = new int[values.size()];
        for (int p = 0; p < coords.length; p++) {
            @SuppressWarnings("unchecked")
            List<Object> possible = (List<Object>) possibleValuesPerProperty.get(p);
            coords[p] = valueIndex(possible, values.get(p));
        }
        return coords;
    }

    // ---- instance accessors ----

    public int size() { return states.length; }
    public int properties() { return sizes.length; }
    public int[] sizes() { return sizes.clone(); }
    public int[] strides() { return strides.clone(); }

    public int sizeOf(int property) {
        checkProperty(property);
        return sizes[property];
    }

    public int strideOf(int property) {
        checkProperty(property);
        return strides[property];
    }

    public S get(int index) {
        checkIndex(index);
        return states[index];
    }

    public S get(int[] coords) {
        return states[indexOf(coords)];
    }

    public int indexOf(int[] coords) {
        Objects.requireNonNull(coords, "coords");
        if (coords.length != sizes.length) {
            throw new IllegalArgumentException(
                "coords length " + coords.length + " != properties " + sizes.length);
        }
        int index = 0;
        for (int p = 0; p < coords.length; p++) {
            checkCoord(p, coords[p], sizes[p]);
            index += coords[p] * strides[p];
        }
        return index;
    }

    public int[] coordsOf(int index) {
        checkIndex(index);
        int[] coords = new int[sizes.length];
        for (int p = 0; p < sizes.length; p++) {
            coords[p] = (index / strides[p]) % sizes[p];
        }
        return coords;
    }

    public int coord(int index, int property) {
        checkIndex(index);
        checkProperty(property);
        return (index / strides[property]) % sizes[property];
    }

    /** Index of the neighbour state with property=valueIndex, others unchanged. */
    public int neighbourIndex(int index, int property, int valueIndex) {
        checkIndex(index);
        checkProperty(property);
        checkCoord(property, valueIndex, sizes[property]);
        int current = (index / strides[property]) % sizes[property];
        return index + (valueIndex - current) * strides[property];
    }

    public S neighbour(int index, int property, int valueIndex) {
        return states[neighbourIndex(index, property, valueIndex)];
    }

    // ---- validation ----

    /** Cheap boot check: no holes. O(states). */
    public void validateNoHoles() {
        for (int i = 0; i < states.length; i++) {
            if (states[i] == null) {
                throw new IllegalStateException(
                    "hole at index " + i + " coords " + Arrays.toString(coordsOf(i)));
            }
        }
    }

    /**
     * Dev/boot validation: no holes, every neighbour round-trips, and
     * coordsOf/indexOf are exact inverses. O(states * sum(sizes)) —
     * gate behind a dev flag for large blocks, do not run per tick.
     */
    public void validateComplete() {
        validateNoHoles();
        for (int i = 0; i < states.length; i++) {
            if (indexOf(coordsOf(i)) != i) {
                throw new IllegalStateException("coords round-trip failed at index " + i);
            }
            for (int p = 0; p < sizes.length; p++) {
                int original = coord(i, p);
                for (int v = 0; v < sizes[p]; v++) {
                    int n = neighbourIndex(i, p, v);
                    if (neighbourIndex(n, p, original) != i) {
                        throw new IllegalStateException(
                            "round-trip failed index=" + i + " property=" + p + " value=" + v);
                    }
                    if (coord(n, p) != v) {
                        throw new IllegalStateException(
                            "neighbour coord mismatch index=" + i + " property=" + p
                                + " value=" + v);
                    }
                }
            }
        }
    }

    // ---- memory estimate (order-of-magnitude, not a measurement) ----

    /**
     * Estimated retained bytes of this map (excluding the state objects
     * themselves, which exist either way): object + states ref array +
     * sizes/strides int arrays, compressed oops, 8-byte alignment.
     */
    public long estimatedBytes() {
        return estimatedBytesFor(sizes);
    }

    public static long estimatedBytesFor(int[] sizes) {
        long states = totalStates(sizes);
        long bytes = align8(OBJECT_HEADER_BYTES + 3 * REF_BYTES)
            + align8(ARRAY_HEADER_BYTES + REF_BYTES * states)
            + 2 * align8(ARRAY_HEADER_BYTES + INT_BYTES * (long) sizes.length);
        return bytes;
    }

    /**
     * Rough estimate of the vanilla per-state neighbour
     * {@code Table<Property, Comparable, S>} retained bytes for the same
     * block: per state, one table object plus one entry per
     * (property, value) pair. Entry cost (map node + refs) is guessed
     * at 40 bytes; real Guava HashBasedTable layout differs. Use only
     * to sanity-check direction/magnitude before A/B measurement.
     */
    public static long vanillaNeighbourTableBytesEstimate(int[] sizes) {
        long states = totalStates(sizes);
        long entriesPerState = 0;
        for (int size : sizes) entriesPerState += size;
        long perState = align8(OBJECT_HEADER_BYTES + 4 * REF_BYTES)
            + entriesPerState * 40L;
        return Math.multiplyExact(states, perState);
    }

    /** Estimated saving vs vanilla neighbour tables; may be negative for tiny blocks. */
    public long estimatedSavedBytes() {
        return vanillaNeighbourTableBytesEstimate(sizes) - estimatedBytes();
    }

    private static long align8(long bytes) {
        return (bytes + 7) & ~7L;
    }

    // ---- checks ----

    private void checkIndex(int index) {
        if (index < 0 || index >= states.length) {
            throw new IndexOutOfBoundsException(
                "index " + index + " states " + states.length);
        }
    }

    private void checkProperty(int property) {
        if (property < 0 || property >= sizes.length) {
            throw new IndexOutOfBoundsException(
                "property " + property + " properties " + sizes.length);
        }
    }

    private static void checkCoord(int property, int value, int size) {
        if (value < 0 || value >= size) {
            throw new IndexOutOfBoundsException(
                "property " + property + " value " + value + " size " + size);
        }
    }

    @Override public String toString() {
        return "FastMap[sizes=" + Arrays.toString(sizes)
            + ", states=" + states.length
            + ", estimatedBytes=" + estimatedBytes() + "]";
    }
}
