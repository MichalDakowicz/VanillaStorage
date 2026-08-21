package vstorage.wireless;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import vstorage.wireless.WirelessTier.Emitters;
import vstorage.wireless.WirelessTier.Switches;

/**
 * The §4.11 tier ladder, without a world.
 *
 * <p>Everything here is a rule a player would state in one sentence and a rule that is easy to get subtly wrong
 * in code — an anchor that works on its own, a config switch that disables the tier below it instead of above,
 * a Resonator that stops working because the network also has an uplink. Each of those is a bug you would only
 * find by carrying an item into another dimension, which is exactly the kind of thing that belongs in a test
 * that runs in a millisecond.
 */
class WirelessTierTest {
    private static final Switches ALL = Switches.ALL;

    private static Emitters emitters(boolean resonator, boolean inRange, boolean uplink, boolean anchor) {
        return new Emitters(resonator, inRange, uplink, anchor);
    }

    // ------------------------------------------------------------ what a network grants

    @Test
    @DisplayName("No emitters is no tier, however permissive the config")
    void nothingGrantsNothing() {
        assertEquals(WirelessTier.NONE, WirelessTier.granted(Emitters.NONE, ALL));
        assertFalse(WirelessTier.granted(Emitters.NONE, ALL).connects());
    }

    @Test
    @DisplayName("A Resonator grants local range")
    void resonatorGrantsLocal() {
        assertEquals(WirelessTier.LOCAL, WirelessTier.granted(emitters(true, false, false, false), ALL));
    }

    @Test
    @DisplayName("An active uplink grants the dimension")
    void uplinkGrantsDimension() {
        assertEquals(WirelessTier.DIMENSION, WirelessTier.granted(emitters(false, false, true, false), ALL));
    }

    @Test
    @DisplayName("An uplink whose beacon is down grants nothing by itself")
    void obstructedUplinkGrantsNothing() {
        assertEquals(WirelessTier.NONE, WirelessTier.granted(emitters(false, false, false, true), ALL));
        assertEquals(WirelessTier.LOCAL, WirelessTier.granted(emitters(true, true, false, true), ALL));
    }

    @Test
    @DisplayName("An Echo Anchor alone is not wireless: it needs the uplink under it")
    void anchorAloneGrantsNothing() {
        assertEquals(WirelessTier.NONE, WirelessTier.granted(emitters(false, false, false, true), ALL));
        assertEquals(
                WirelessTier.CROSS_DIMENSION, WirelessTier.granted(emitters(false, false, true, true), ALL));
    }

    // ------------------------------------------------------------------ the switches

    @Test
    @DisplayName("Turning off local leaves the tiers above it working")
    void localOffKeepsUplink() {
        Switches noLocal = new Switches(false, true, true);
        assertEquals(WirelessTier.NONE, WirelessTier.granted(emitters(true, true, false, false), noLocal));
        assertEquals(WirelessTier.DIMENSION, WirelessTier.granted(emitters(true, true, true, false), noLocal));
    }

    @Test
    @DisplayName("Turning off unlimited takes cross-dimension with it, and leaves Resonators alone")
    void unlimitedOffTakesCrossWithIt() {
        Switches noUnlimited = new Switches(true, false, true);
        assertEquals(
                WirelessTier.NONE, WirelessTier.granted(emitters(false, false, true, true), noUnlimited));
        assertEquals(WirelessTier.LOCAL, WirelessTier.granted(emitters(true, true, true, true), noUnlimited));
    }

    @Test
    @DisplayName("Turning off cross-dimension leaves an uplink at whole-dimension range")
    void crossOffLeavesDimension() {
        Switches noCross = new Switches(true, true, false);
        assertEquals(WirelessTier.DIMENSION, WirelessTier.granted(emitters(false, false, true, true), noCross));
    }

    // --------------------------------------------------------------- what actually reaches

    @Test
    @DisplayName("A Resonator you are stood too far from grants the tier but does not reach")
    void outOfRangeResonator() {
        Emitters tooFar = emitters(true, false, false, false);
        assertEquals(WirelessTier.LOCAL, WirelessTier.granted(tooFar, ALL));
        assertEquals(WirelessTier.NONE, WirelessTier.reaching(true, tooFar, ALL));
    }

    @Test
    @DisplayName("Whole-dimension range reaches anywhere in its own dimension and nowhere else")
    void dimensionStopsAtTheBorder() {
        Emitters uplink = emitters(false, false, true, false);
        assertEquals(WirelessTier.DIMENSION, WirelessTier.reaching(true, uplink, ALL));
        assertEquals(WirelessTier.NONE, WirelessTier.reaching(false, uplink, ALL));
    }

    @Test
    @DisplayName("Cross-dimension reaches from anywhere at all")
    void crossReachesEverywhere() {
        Emitters both = emitters(false, false, true, true);
        assertEquals(WirelessTier.CROSS_DIMENSION, WirelessTier.reaching(false, both, ALL));
        assertTrue(WirelessTier.reaching(false, both, ALL).crossesDimensions());
    }

    @Test
    @DisplayName("Local range is contained in whole-dimension range, so a Resonator adds nothing to an uplink")
    void localIsContainedInDimension() {
        // The first draft of reaching() asked each rung in turn, on the theory that a Resonator beside the
        // player might reach where the network's uplink did not. It cannot: every emitter on a network is in
        // the network's own dimension, so a player in the Nether is not stood beside a Resonator of an
        // Overworld network. Asserted rather than argued, because the branch it justified was unreachable.
        Emitters both = emitters(true, true, true, false);
        assertEquals(WirelessTier.DIMENSION, WirelessTier.granted(both, ALL));
        assertEquals(WirelessTier.DIMENSION, WirelessTier.reaching(true, both, ALL));
        assertEquals(WirelessTier.NONE, WirelessTier.reaching(false, both, ALL));
    }

    // ------------------------------------------------------------------- the distance rule

    @Test
    @DisplayName("A radius is a sphere, so a Resonator two floors down counts")
    void radiusIsASphere() {
        int radius = 32;
        assertTrue(WirelessTier.LOCAL.reaches(true, 30.0 * 30.0, radius));
        assertTrue(WirelessTier.LOCAL.reaches(true, (double) radius * radius, radius), "the edge is inclusive");
        assertFalse(WirelessTier.LOCAL.reaches(true, 33.0 * 33.0, radius));
        assertFalse(WirelessTier.LOCAL.reaches(false, 1.0, radius), "local never crosses a dimension");
    }

    @Test
    @DisplayName("The tier ladder orders by cost, so best() picks the stronger of two")
    void bestPicksTheStronger() {
        assertEquals(WirelessTier.DIMENSION, WirelessTier.LOCAL.best(WirelessTier.DIMENSION));
        assertEquals(WirelessTier.DIMENSION, WirelessTier.DIMENSION.best(WirelessTier.LOCAL));
        assertEquals(WirelessTier.CROSS_DIMENSION, WirelessTier.NONE.best(WirelessTier.CROSS_DIMENSION));
    }

    @Test
    @DisplayName("Serialized names round-trip, because they end up in a config and in a translation key")
    void namesRoundTrip() {
        for (WirelessTier tier : WirelessTier.values()) {
            assertEquals(tier, WirelessTier.byName(tier.getSerializedName()));
        }
        assertEquals(WirelessTier.NONE, WirelessTier.byName("nonsense"));
    }
}
