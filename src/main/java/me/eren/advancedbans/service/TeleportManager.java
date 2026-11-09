package me.eren.advancedbans.service;

import org.bukkit.Location;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class TeleportManager {

    private final Map<UUID, Location> lastLocation = new ConcurrentHashMap<>();

    public void remember(UUID staff, Location loc) {
        if (loc != null) {
            lastLocation.put(staff, loc.clone());
        }
    }

    public Optional<Location> previous(UUID staff) {
        Location loc = lastLocation.get(staff);
        return loc == null ? Optional.empty() : Optional.of(loc.clone());
    }

    public void clear() {
        lastLocation.clear();
    }

    public static String describe(Location loc) {
        if (loc == null) {
            return "unknown";
        }
        String world = loc.getWorld() == null ? "world" : loc.getWorld().getName();
        return world + "," + (int) loc.getX() + "," + (int) loc.getY() + "," + (int) loc.getZ();
    }
}
