package net.tfminecraft.worldborder.border;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Set;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.tfminecraft.tlibs.feedback.*;
import net.tfminecraft.worldborder.WorldBorder;
import net.tfminecraft.worldborder.cache.Cache;
import org.junit.jupiter.api.Test;

class JourneyTest {
    private final Region r = new Region("map", 0, 100, 0, 100);
    private final Journey trip = new Journey(r);

    @Test
    void damageHasIndependentCadenceAndGraceCannotBeRenewedByDippingInside() {
        for (int tick = 0; tick <= 420; tick += 5) {
            double factor = tick < 100 || tick % 20 != 0 ? 0
                    : tick < 200 ? .25 : tick < 300 ? .5 : tick < 400 ? 1 : 2;
            assertEquals(Cache.damage * factor, trip.damage(tick, 10));
        }
        assertTrue(trip.inside(425));
        assertEquals(2 * Cache.damage, trip.damage(440, 10));
        trip.inside(445);
        assertEquals(0, trip.damage(645, 10));
        assertEquals(5, trip.secondsLeft(645));
    }

    @Test
    void protectionRequiresActualProgressAndEndsAfterTenSeconds() {
        for (int tick = 0; tick < 300; tick += 5) {
            assertEquals(0, trip.damage(tick, 100 - tick / 20.0));
        }
        assertEquals("returning", trip.status(295));
        assertEquals(Cache.damage, trip.damage(300, 85));
        assertEquals("hurt", trip.status(300));
    }

    @Test
    void noProtectionForStaleSampleAfterMissingACheck() {
        for (int tick = 0; tick <= 100; tick += 5) trip.damage(tick, 45);
        trip.damage(115, 40);
        assertEquals(Cache.damage / 4, trip.damage(125, 40));
    }

    @Test
    void noProtectionForEarlierProgressIfStopped() {
        for (int tick = 0; tick < 100; tick += 5) trip.damage(tick, tick < 60 ? 45 : 20);
        assertEquals(Cache.damage / 4, trip.damage(100, 20));
    }

    @Test
    void warningsNeedApproachDistanceAndCooldown() {
        trip.previous = 35;
        assertTrue(trip.approach(0, 32, 32));
        assertFalse(trip.approach(1200, 30, 32));
        assertFalse(trip.approach(1205, 48, 32));
        assertTrue(trip.approach(1210, 29, 32));
        trip.approach(1215, 50, 32);
        assertFalse(trip.approach(1220, 29, 32));
        assertFalse(trip.approach(2500, 35, 40));
    }

    @Test
    void vehicleTypesAndDirections() {
        assertEquals(128, VehicleInset.forId("scout"));
        assertEquals(128, VehicleInset.forId("windrider"));
        assertEquals(128, VehicleInset.forId("bomber"));
        assertEquals(64, VehicleInset.forId("karve"));
        assertEquals("1 block east, 3 blocks north", Journey.route(r, -.1, 102.2));
        assertEquals("2 blocks south", Journey.route(r, 55, -2));
        assertEquals("26 blocks west", Journey.route(r, 126, 50));
    }

    @Test
    void bundledFeedbackUsesChatAndSilentActionBars() {
        var messages = PluginMessages.bundled(WorldBorder.class);
        assertEquals(Set.of(Channel.CHAT), messages.get("approach", MessageType.WARNING).channels());
        for (String key : Set.of("near", "grace", "hurt", "returning", "safe")) {
            var message = messages.get(key, MessageType.INFO, Arg.text("route", "26 blocks west"),
                    Arg.text("seconds", 4), Arg.text("distance", "26 blocks"));
            assertEquals(Set.of(Channel.ACTION_BAR), message.channels(), key);
            String plain = PlainTextComponentSerializer.plainText().serialize(message.component());
            assertFalse(plain.contains("<") || plain.contains("{"), plain);
            if (key.equals("grace")) assertEquals("Turn back! | Safety lies 26 blocks west | 4s remaining", plain);
        }
    }
}
