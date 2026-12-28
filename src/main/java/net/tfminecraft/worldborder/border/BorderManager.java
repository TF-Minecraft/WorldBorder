package net.tfminecraft.worldborder.border;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

import net.tfminecraft.tlibs.feedback.Arg;
import net.tfminecraft.tlibs.feedback.MessageType;
import net.tfminecraft.tlibs.feedback.PluginMessages;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Minecart;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import net.tfminecraft.worldborder.WorldBorder;
import net.tfminecraft.worldborder.cache.Cache;

public final class BorderManager {

    private final WorldBorder plugin;
    private final Map<UUID, Journey> journeys = new HashMap<>();
    private final Set<UUID> nearby = new HashSet<>();
    private PluginMessages messages;
    private long clock, nextScan;
    private int step;
    private static int cadence(int outer, int near) {
        while (outer % near != 0 || 20 % near != 0) near--;
        return near;
    }
    private boolean vehicles;

    public void loadMessages() {
        messages = PluginMessages.load(plugin);
        vehicles = Bukkit.getPluginManager().isPluginEnabled("VehicleFramework");
    }
    private BukkitTask task;

    public BorderManager(WorldBorder plugin) {
        this(plugin, null, false);
    }

    BorderManager(WorldBorder plugin, PluginMessages messages, boolean vehicles) {
        this.plugin = plugin;
        this.messages = messages;
        this.vehicles = vehicles;
    }

    public void start() {
        if (task != null) task.cancel();
        nearby.clear();
        long interval = Cache.tickIntervalTicks;
        step = cadence(Cache.tickIntervalTicks, Cache.nearInterval);
        nextScan = 0;
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, interval, step);
        plugin.getLogger().info("Border tick started (interval=" + interval + " ticks).");
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        journeys.clear();
        nearby.clear();
    }

    private void tick() {
        clock += step;
        if (clock >= nextScan) {
            nextScan = clock + Cache.tickIntervalTicks;
            nearby.clear();
            for (Player player : Bukkit.getOnlinePlayers()) check(player);
            journeys.values().removeIf(trip -> !trip.outside && clock >= trip.expires);
        } else {
            var it = nearby.iterator();
            while (it.hasNext()) {
                UUID id = it.next();
                Player player = Bukkit.getPlayer(id);
                if (player == null || !player.isOnline() || !checkNear(player)) it.remove();
            }
        }
    }

    private void check(Player player) {
        if (checkNear(player)) nearby.add(player.getUniqueId());
    }

    private boolean checkNear(Player player) {
        UUID id = player.getUniqueId();
        Region r = player.isDead() || !affects(player) ? null : Cache.borderForWorld(player.getWorld().getName());
        if (r == null) {
            journeys.remove(id);
            return false;
        }
        Location loc = player.getLocation();
        double x = loc.getX(), z = loc.getZ();
        double distance = r.distance(x, z);
        Region.Zone zone = r.zoneAt(x, z, Cache.graceInset);
        if (zone == Region.Zone.LETHAL) {
            journeys.remove(id);
            kill(player, r);
            return false;
        }
        if (zone == Region.Zone.BEYOND) {
            journeys.remove(id);
            return false;
        }

        Journey trip = journeys.get(id);
        int radius = Math.max(Cache.airInset, Math.max(Cache.vehicleInset, Cache.graceInset)) + 32;
        if (distance > radius && (trip == null ||
                (!trip.outside && clock >= trip.warnAfter && clock >= trip.resetAt))) return false;
        if (trip == null) {
            trip = new Journey(r);
            journeys.put(id, trip);
        }
        if (trip.region != r) {
            trip.region = r;
            trip.previous = Double.NaN;
        }
        trip.expires = clock + Math.max(200, Cache.tickIntervalTicks + 1);
        if (distance < 0) {
            trip.ride = null;
            double remaining = Math.hypot(x - Math.clamp(x, r.minX, r.maxX), z - Math.clamp(z, r.minZ, r.maxZ));
            double damage = trip.damage(clock, remaining);
            if (damage > 0) {
                player.damage(damage);
                if (player.isDead()) {
                    journeys.remove(id);
                    return false;
                }
            }
            String key = trip.status(clock);
            if (trip.display(key, clock)) {
                send(player, key, MessageType.DANGER,
                        Arg.text("route", Journey.route(r, x, z)), Arg.text("seconds", trip.secondsLeft(clock)),
                        Arg.text("distance", Journey.blocks(remaining)));
            }
        } else {
            boolean crossed = trip.inside(clock);
            if (crossed) send(player, "safe", MessageType.DANGER);
            if (trip.approach(clock, distance, inset(player, trip))) send(player, "approach", MessageType.WARNING);
            if (!crossed && distance <= 24 && distance < trip.previous && trip.display("near", clock))
                send(player, "near", MessageType.INFO);
        }
        trip.previous = distance;
        return true;
    }

    private int inset(Player player, Journey trip) {
        if (vehicles) {
            try {
                // ModelEngine seats have no Bukkit vehicle. Check a known seat directly,
                // and limit fleet scans for players on foot to one per second.
                if (trip.ride != null && trip.ride.passenger().test(player, true)) return trip.ride.blocks();
                if (trip.ride != null || clock >= trip.nextLookup) {
                    trip.nextLookup = clock + 20;
                    trip.ride = VehicleInset.resolve(player);
                    if (trip.ride != null) return trip.ride.blocks();
                }
            } catch (RuntimeException | LinkageError error) {
                vehicles = false;
                plugin.getLogger().log(Level.WARNING, "VehicleFramework lookup failed", error);
            }
        }
        var mount = player.getVehicle();
        return mount instanceof Boat || mount instanceof Minecart ? Cache.vehicleInset : Cache.graceInset;
    }

    private void send(Player player, String key, MessageType type, Arg... args) {
        if (messages == null) return;
        try {
            messages.send(player, key, type, args);
        } catch (RuntimeException error) {
            plugin.getLogger().log(Level.WARNING, "Cannot display border message " + key, error);
        }
    }

    private void kill(Player player, Region region) {
        // Health straight to zero: no damage event, so armour, totems and
        // plugins that cancel damage can't carry anyone across the band.
        player.setHealth(0);
        if (!player.isDead()) {
            // Another plugin cancelled the death; don't let them walk on in the band.
            Location safe = RespawnGuard.safeSpot(player.getWorld(), region);
            if (player.teleport(safe)) {
                plugin.getLogger().info("Moved " + player.getName() + " out of the lethal band to "
                        + RespawnGuard.describe(player.getWorld(), safe) + " after their death was cancelled.");
            } else {
                plugin.getLogger().warning("Could not move " + player.getName()
                        + " out of the lethal band after their death was cancelled.");
            }
        }
    }

    static boolean affects(Player player) {
        GameMode mode = player.getGameMode();
        if (mode != GameMode.SURVIVAL && mode != GameMode.ADVENTURE) {
            return false;
        }
        if (player.hasPermission("worldborder.bypass")) {
            return false;
        }
        return true;
    }
}
