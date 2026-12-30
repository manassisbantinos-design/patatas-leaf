package org.dreeam.leaf.ferrite;

import java.util.ArrayList;
import java.util.List;

public final class FastMapHooksTest {
    static final class FakeState {
        final int[] coords;
        FastMap<FakeState> map;
        int index = -1;
        FakeState(int... coords) { this.coords = coords; }
        FakeState with(int property, int value) {
            return map.neighbour(index, property, value);
        }
    }

    public static void main(String[] args) {
        // 3 properties: sizes 2 x 3 x 4 = 24 states, shuffled order
        int[] sizes = {2, 3, 4};
        List<FakeState> states = new ArrayList<>();
        for (int c = 3; c >= 0; c--)
            for (int b = 2; b >= 0; b--)
                for (int a = 1; a >= 0; a--)
                    states.add(new FakeState(a, b, c));
        FastMapHooks.initialize(states, sizes,
            (s, p) -> s.coords[p],
            (s, map, index) -> { s.map = map; s.index = index; });
        for (FakeState s : states) {
            if (s.map.get(s.index) != s) throw new AssertionError("index");
            for (int p = 0; p < sizes.length; p++) {
                for (int v = 0; v < sizes[p]; v++) {
                    FakeState n = s.with(p, v);
                    if (n.coords[p] != v) throw new AssertionError("neighbour coord");
                    for (int q = 0; q < sizes.length; q++) {
                        if (q != p && n.coords[q] != s.coords[q])
                            throw new AssertionError("neighbour side-effect");
                    }
                    if (n.with(p, s.coords[p]) != s)
                        throw new AssertionError("round-trip");
                }
            }
        }
        // singleton: 0 properties
        FakeState single = new FakeState();
        FastMapHooks.initialize(List.of(single), new int[0],
            (s, p) -> { throw new AssertionError("no properties"); },
            (s, map, index) -> { s.map = map; s.index = index; });
        if (single.index != 0 || single.map.get(0) != single)
            throw new AssertionError("singleton");
        // duplicate coords must fail loud
        try {
            FastMapHooks.initialize(
                List.of(new FakeState(0), new FakeState(0)), new int[]{2},
                (s, p) -> s.coords[p], (s, m, i) -> {});
            throw new AssertionError("duplicate not rejected");
        } catch (IllegalStateException expected) {
            // ok
        }
        // single property (createSinglePropertyStates path)
        List<FakeState> singleProp = new ArrayList<>();
        for (int v = 0; v < 4; v++) singleProp.add(new FakeState(v));
        FastMapHooks.initialize(singleProp, new int[]{4},
            (s, p) -> s.coords[p],
            (s, map, index) -> { s.map = map; s.index = index; });
        for (FakeState s : singleProp) {
            if (s.with(0, s.coords[0]) != s)
                throw new AssertionError("same-value identity");
            if (s.with(0, (s.coords[0] + 1) % 4).coords[0]
                    != (s.coords[0] + 1) % 4)
                throw new AssertionError("single-prop neighbour");
        }
        // missing state: count mismatch must fail before any wiring
        FakeState unwired = new FakeState(0);
        try {
            FastMapHooks.initialize(List.of(unwired), new int[]{2},
                (s, p) -> s.coords[p],
                (s, map, index) -> { s.map = map; s.index = index; });
            throw new AssertionError("missing not rejected");
        } catch (IllegalArgumentException expected) {
            if (unwired.map != null) throw new AssertionError("wired on failure");
        }
        // out-of-range valueIndex (wrong getInternalIndex mapping)
        try {
            FastMapHooks.initialize(
                List.of(new FakeState(0), new FakeState(2)), new int[]{2},
                (s, p) -> s.coords[p], (s, m, i) -> {});
            throw new AssertionError("out-of-range not rejected");
        } catch (IndexOutOfBoundsException expected) {
            // ok
        }
        // construction gate: sysprop on, config off -> enabled; both off -> off
        FerriteConfig.resetForTests();
        System.clearProperty("patatas.ferrite-fastmap");
        if (FastMapHooks.constructionEnabled())
            throw new AssertionError("gate should default off");
        System.setProperty("patatas.ferrite-fastmap", "true");
        try {
            if (!FastMapHooks.constructionEnabled())
                throw new AssertionError("sysprop gate");
        } finally {
            System.clearProperty("patatas.ferrite-fastmap");
        }
        // sysprop uses the same tokens as the config parser: a start
        // script forwarding yes/on/1 must not silently stay vanilla
        // (Boolean.getBoolean would), and an explicit false is a
        // hard rollback override over an already-set config flag.
        try {
            FerriteConfig.resetForTests();
            for (String token : new String[] {"yes", "on", "1", " TRUE "}) {
                System.setProperty("patatas.ferrite-fastmap", token);
                if (!FastMapHooks.constructionEnabled())
                    throw new AssertionError("sysprop token: " + token);
            }
            System.setProperty("patatas.ferrite-fastmap", "ture");
            if (FastMapHooks.constructionEnabled())
                throw new AssertionError("sysprop typo must fall back off");
            FerriteConfig.setFastMapEnabled(true);
            System.clearProperty("patatas.ferrite-fastmap");
            if (!FastMapHooks.constructionEnabled())
                throw new AssertionError("absent sysprop -> config flag");
            for (String token : new String[] {"false", "off", "0"}) {
                System.setProperty("patatas.ferrite-fastmap", token);
                if (FastMapHooks.constructionEnabled())
                    throw new AssertionError("explicit sysprop override: " + token);
            }
        } finally {
            System.clearProperty("patatas.ferrite-fastmap");
            FerriteConfig.resetForTests();
        }
        // engagement signal: flag off = no count/no log even though
        // initialize() itself still wires; flag on = count per block,
        // log exactly once across repeated wirings.
        List<String> engagementLines = new ArrayList<>();
        FastMapHooks.resetEngagementForTests();
        FastMapHooks.setEngagementLogForTests(engagementLines::add);
        try {
            FerriteConfig.resetForTests();
            System.clearProperty("patatas.ferrite-fastmap");
            List<FakeState> offStates = List.of(new FakeState(0), new FakeState(1));
            FastMapHooks.initialize(offStates, new int[]{2},
                (s, p) -> s.coords[p],
                (s, map, index) -> { s.map = map; s.index = index; });
            if (FastMapHooks.engagementCount() != 0
                    || FastMapHooks.engagementLogged()
                    || !engagementLines.isEmpty())
                throw new AssertionError("engagement signal while flag off");
            System.setProperty("patatas.ferrite-fastmap", "true");
            for (int block = 0; block < 3; block++) {
                List<FakeState> onStates =
                    List.of(new FakeState(0), new FakeState(1));
                FastMapHooks.initialize(onStates, new int[]{2},
                    (s, p) -> s.coords[p],
                    (s, map, index) -> { s.map = map; s.index = index; });
            }
            if (FastMapHooks.engagementCount() != 3)
                throw new AssertionError("engagement count != wired blocks");
            if (!FastMapHooks.engagementLogged() || engagementLines.size() != 1)
                throw new AssertionError("engagement log not exactly once");
            if (!engagementLines.get(0).contains("Ferrite FastMap engaged"))
                throw new AssertionError("engagement log line shape");
        } finally {
            System.clearProperty("patatas.ferrite-fastmap");
            FastMapHooks.resetEngagementForTests();
        }
        // config/construction mismatch: config loads after registry
        // bootstrap, so the flag alone neither engages nor rolls
        // back; both disagreements must warn, agreement stays silent.
        FastMapHooks.resetEngagementForTests();
        if (FastMapHooks.configMismatchWarning(false) != null)
            throw new AssertionError("off + none engaged must be silent");
        String notEngaged = FastMapHooks.configMismatchWarning(true);
        if (notEngaged == null
                || !notEngaged.contains("-Dpatatas.ferrite-fastmap=true")
                || !notEngaged.contains("vanilla neighbours stay"))
            throw new AssertionError("config on, none engaged must warn");
        try {
            System.setProperty("patatas.ferrite-fastmap", "true");
            FastMapHooks.initialize(
                List.of(new FakeState(0), new FakeState(1)), new int[]{2},
                (s, p) -> s.coords[p],
                (s, map, index) -> { s.map = map; s.index = index; });
        } finally {
            System.clearProperty("patatas.ferrite-fastmap");
        }
        if (FastMapHooks.configMismatchWarning(true) != null)
            throw new AssertionError("on + engaged must be silent");
        String notRolledBack = FastMapHooks.configMismatchWarning(false);
        if (notRolledBack == null
                || !notRolledBack.contains("does not roll it back")
                || !notRolledBack.contains("1 block/fluid"))
            throw new AssertionError("config off, engaged must warn");
        FastMapHooks.resetEngagementForTests();
        System.out.println("FastMapHooksTest OK");
    }
}
