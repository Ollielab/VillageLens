package com.example.villagelens;

import org.bukkit.Location;

final class LocationUtils {
    private LocationUtils() {}

    static boolean sameWorld(Location location, org.bukkit.World world) {
        return location != null
                && location.getWorld() != null
                && world != null
                && location.getWorld().equals(world);
    }

    static boolean sameWorld(Location first, Location second) {
        return first != null
                && second != null
                && first.getWorld() != null
                && first.getWorld().equals(second.getWorld());
    }

    static boolean withinDistance(Location first, Location second, double distance) {
        if (!sameWorld(first, second)) {
            return false;
        }

        double distanceSquared = distance * distance;
        return first.distanceSquared(second) <= distanceSquared;
    }

    static double furthestDistanceSquared(Location center, Location... locations) {
        double furthest = 0.0;
        for (Location location : locations) {
            if (sameWorld(location, center)) {
                furthest = Math.max(furthest, location.distanceSquared(center));
            }
        }
        return furthest;
    }
}
