package net.tfminecraft.worldborder.border;

import org.bukkit.entity.Player;
import net.tfminecraft.vehicleframework.VehicleFramework;
import net.tfminecraft.worldborder.cache.Cache;

/** Loaded only on servers running VehicleFramework, once per mount near the border. */
record VehicleInset(int blocks, java.util.function.BiPredicate<Player, Boolean> passenger) {

    static VehicleInset resolve(Player player) {
        var vehicle = VehicleFramework.getVehicleManager().getByPassenger(player);
        return vehicle == null ? null : new VehicleInset(forId(vehicle.getId()), vehicle::isPassenger);
    }

    static int forId(String id) {
        return switch (id) {
            case "scout", "windrider", "biplane", "bomber", "monoplane",
                    "gyrobomber", "cloudskimmer", "behemoth" -> Cache.airInset;
            default -> Cache.vehicleInset;
        };
    }
}
