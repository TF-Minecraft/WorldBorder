package net.tfminecraft.worldborder.border;

import org.bukkit.entity.Player;
import net.tfminecraft.vehicleframework.VehicleFramework;
import net.tfminecraft.worldborder.cache.Cache;

/** Loaded only on servers running VehicleFramework, once per mount near the border. */
final class VehicleInset {
    private VehicleInset() {}

    static int resolve(Player player, int fallback) {
        var vehicle = VehicleFramework.getVehicleManager().getByPassenger(player);
        return vehicle == null ? fallback : forId(vehicle.getId());
    }

    static int forId(String id) {
        return switch (id) {
            case "scout", "windrider", "biplane", "bomber", "monoplane",
                    "gyrobomber", "cloudskimmer", "behemoth" -> Cache.airInset;
            default -> Cache.vehicleInset;
        };
    }
}
