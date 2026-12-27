package com.example.villagelens;

import org.bukkit.Location;
import org.bukkit.Raid;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Bed;
import org.bukkit.entity.Entity;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.Villager;
import org.bukkit.entity.memory.MemoryKey;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class VillageAnalyzer {

    static final double VILLAGE_LINK_DISTANCE = 64.0;
    static final double MAX_DYNAMIC_RADIUS = 64.0;
    static final int BED_SEARCH_DISTANCE = 48;

    public VillageStats countVillageVillagers(Location center, double radius) {
        return countVillageVillagers(center, radius, null);
    }

    public VillageStats countVillageVillagers(Location center, double radius, Collection<Villager> village) {
        if (center.getWorld() == null) {
            return new VillageStats(0, 0, 0, 0, 0, 0, 0, 0, 0);
        }

        Collection<Entity> nearby = center.getWorld().getNearbyEntities(
                center, radius, radius, radius,
                entity -> entity instanceof Villager
        );

        int total = 0;
        int withHome = 0;
        int employed = 0;
        Set<String> poiLocations = new HashSet<>();
        Set<String> bedLocations = new HashSet<>();

        for (Entity entity : nearby) {
            Villager villager = (Villager) entity;
            if (village != null && !village.contains(villager)) {
                continue;
            }
            total++;

            Location home = villager.getMemory(MemoryKey.HOME);
            if (isValidBedLocation(home, center.getWorld())
                    && home.distanceSquared(center) <= radius * radius) {
                withHome++;
                String bedLocation = home.getWorld().getName() + ":" + home.getBlockX()
                        + ":" + home.getBlockY() + ":" + home.getBlockZ();
                poiLocations.add(bedLocation);
                bedLocations.add(bedLocation);
            }

            addPoiLocation(poiLocations, villager.getMemory(MemoryKey.JOB_SITE), center, radius);
            addPoiLocation(poiLocations, villager.getMemory(MemoryKey.MEETING_POINT), center, radius);

            if (villager.getProfession() != Villager.Profession.NONE
                    && villager.getProfession() != Villager.Profession.NITWIT) {
                employed++;
            }

        }

        bedLocations.clear();
        scanPhysicalBeds(center, radius, bedLocations);

        int ironGolems = countIronGolems(center, radius, village);
        Location villageCenter = calculateVillageCenter(village, center);
        int distance = villageCenter != null
                ? calculateHorizontalDistance(villageCenter, center)
                : 0;
        return new VillageStats(total, withHome, employed, bedLocations.size(), poiLocations.size(), ironGolems,
                villageCenter != null ? villageCenter.getBlockX() : center.getBlockX(),
                villageCenter != null ? villageCenter.getBlockZ() : center.getBlockZ(),
                distance);
    }

    public VillageStats countVillage(Collection<Villager> village) {
        return countVillage(village, null);
    }

    public VillageStats countVillage(Collection<Villager> village, Location playerLocation) {
        int withHome = 0;
        int employed = 0;
        Set<String> poiLocations = new HashSet<>();
        Set<String> bedLocations = new HashSet<>();

        for (Villager villager : village) {
            Location home = villager.getMemory(MemoryKey.HOME);
            if (isValidBedLocation(home, villager.getWorld())) {
                withHome++;
                String bedLocation = home.getWorld().getName() + ":" + home.getBlockX()
                        + ":" + home.getBlockY() + ":" + home.getBlockZ();
                poiLocations.add(bedLocation);
                bedLocations.add(bedLocation);
            }

            addPoiLocation(poiLocations, villager.getMemory(MemoryKey.JOB_SITE), villager.getLocation(), Double.MAX_VALUE);
            addPoiLocation(poiLocations, villager.getMemory(MemoryKey.MEETING_POINT), villager.getLocation(), Double.MAX_VALUE);

            if (villager.getProfession() != Villager.Profession.NONE
                    && villager.getProfession() != Villager.Profession.NITWIT) {
                employed++;
            }
        }

        bedLocations.clear();
        for (Villager villager : village) {
            scanPhysicalBeds(villager.getLocation(), BED_SEARCH_DISTANCE, bedLocations);
        }

        int ironGolems = countIronGolems(village);
        Location villageCenter = calculateVillageCenter(village, playerLocation);
        int distance = playerLocation != null && villageCenter != null
                ? calculateHorizontalDistance(villageCenter, playerLocation)
                : 0;
        return new VillageStats(village.size(), withHome, employed, bedLocations.size(), poiLocations.size(), ironGolems,
                villageCenter != null ? villageCenter.getBlockX() : 0,
                villageCenter != null ? villageCenter.getBlockZ() : 0,
                distance);
    }

    public double calculateVillageRadius(Location center, Collection<Villager> village) {
        double radiusSquared = 0.0;
        for (Villager villager : village) {
            radiusSquared = Math.max(radiusSquared, villager.getLocation().distanceSquared(center));
            radiusSquared = getMaxPoiDistanceSquared(villager.getMemory(MemoryKey.HOME), center, radiusSquared);
            radiusSquared = getMaxPoiDistanceSquared(villager.getMemory(MemoryKey.JOB_SITE), center, radiusSquared);
            radiusSquared = getMaxPoiDistanceSquared(villager.getMemory(MemoryKey.MEETING_POINT), center, radiusSquared);
        }
        return Math.min(MAX_DYNAMIC_RADIUS, Math.sqrt(radiusSquared));
    }

    public Collection<Villager> findVillageVillagers(Location location) {
        if (location.getWorld() == null) {
            return List.of();
        }

        double linkDistanceSquared = VILLAGE_LINK_DISTANCE * VILLAGE_LINK_DISTANCE;
        Collection<Entity> nearby = location.getWorld().getNearbyEntities(
                location, VILLAGE_LINK_DISTANCE, VILLAGE_LINK_DISTANCE, VILLAGE_LINK_DISTANCE,
                entity -> entity instanceof Villager
        );

        Villager seed = null;
        double nearestVillagerDistanceSquared = linkDistanceSquared;
        for (Entity entity : nearby) {
            Villager villager = (Villager) entity;
            double distanceSquared = villager.getLocation().distanceSquared(location);
            if (distanceSquared <= nearestVillagerDistanceSquared) {
                nearestVillagerDistanceSquared = distanceSquared;
                seed = villager;
            }
        }

        if (seed == null) {
            return List.of();
        }

        Map<UUID, Villager> village = new HashMap<>();
        List<Villager> frontier = new ArrayList<>();
        frontier.add(seed);
        village.put(seed.getUniqueId(), seed);

        for (int index = 0; index < frontier.size(); index++) {
            Villager currentVillager = frontier.get(index);
            Location currentLocation = currentVillager.getLocation();
            Location currentHome = currentVillager.getMemory(MemoryKey.HOME);
            if (currentHome == null || currentHome.getWorld() == null
                    || !currentHome.getWorld().equals(location.getWorld())) {
                currentHome = currentLocation;
            }

            Collection<Entity> neighbors = location.getWorld().getNearbyEntities(
                    currentLocation, VILLAGE_LINK_DISTANCE, VILLAGE_LINK_DISTANCE, VILLAGE_LINK_DISTANCE,
                    entity -> entity instanceof Villager
            );
            for (Entity entity : neighbors) {
                Villager villager = (Villager) entity;
                UUID villagerId = villager.getUniqueId();
                if (village.containsKey(villagerId)) {
                    continue;
                }

                Location home = villager.getMemory(MemoryKey.HOME);
                boolean hasValidBed = isValidBedLocation(home, location.getWorld());

                if (hasValidBed) {
                    if (home.distanceSquared(currentHome) <= linkDistanceSquared
                            || villager.getLocation().distanceSquared(currentLocation) <= linkDistanceSquared) {
                        village.put(villagerId, villager);
                        frontier.add(villager);
                    }
                } else if (villager.getLocation().distanceSquared(currentLocation) <= linkDistanceSquared) {
                    village.put(villagerId, villager);
                    frontier.add(villager);
                }
            }
        }

        return new ArrayList<>(village.values());
    }

    public boolean isNearVillage(Location location, Collection<Villager> village, double distance) {
        if (location.getWorld() == null) {
            return false;
        }

        double distanceSquared = distance * distance;
        for (Villager villager : village) {
            Location villagerLocation = villager.getLocation();
            if (villagerLocation.getWorld() != null
                    && villagerLocation.getWorld().equals(location.getWorld())
                    && villagerLocation.distanceSquared(location) <= distanceSquared) {
                return true;
            }

            Location home = villager.getMemory(MemoryKey.HOME);
            if (home != null && home.getWorld() != null
                    && home.getWorld().equals(location.getWorld())
                    && home.distanceSquared(location) <= distanceSquared) {
                return true;
            }
        }
        return false;
    }

    public boolean isRaidActive(Location location) {
        if (location.getWorld() == null) {
            return false;
        }

        double raidDistanceSquared = VILLAGE_LINK_DISTANCE * VILLAGE_LINK_DISTANCE;
        for (Raid raid : location.getWorld().getRaids()) {
            if (raid.getStatus() == Raid.RaidStatus.ONGOING
                    && raid.getLocation().distanceSquared(location) <= raidDistanceSquared) {
                return true;
            }
        }
        return false;
    }

    private Location calculateVillageCenter(Collection<Villager> village, Location reference) {
        if (village == null || village.isEmpty()) {
            return null;
        }

        World world = null;
        double x = 0.0;
        double z = 0.0;
        int count = 0;
        for (Villager villager : village) {
            Location location = villager.getLocation();
            if (world == null) {
                world = location.getWorld();
            }
            if (world != null && location.getWorld() != null && world.equals(location.getWorld())) {
                x += location.getX();
                z += location.getZ();
                count++;
            }
        }

        if (world == null || count == 0) {
            return reference;
        }
        return new Location(world, x / count, 0.0, z / count);
    }

    private int calculateHorizontalDistance(Location first, Location second) {
        if (first.getWorld() == null || second.getWorld() == null
                || !first.getWorld().equals(second.getWorld())) {
            return 0;
        }
        double dx = first.getX() - second.getX();
        double dz = first.getZ() - second.getZ();
        return (int) Math.round(Math.sqrt(dx * dx + dz * dz));
    }

    private int countIronGolems(Location center, double radius, Collection<Villager> village) {
        if (center.getWorld() == null) {
            return 0;
        }

        Set<UUID> golemIds = new HashSet<>();
        Collection<Entity> nearby = center.getWorld().getNearbyEntities(
                center, radius, radius, radius,
                entity -> entity instanceof IronGolem
        );

        for (Entity entity : nearby) {
            IronGolem golem = (IronGolem) entity;
            if (village != null) {
                boolean belongsToVillage = false;
                for (Villager villager : village) {
                    if (golem.getLocation().distanceSquared(villager.getLocation())
                            <= VILLAGE_LINK_DISTANCE * VILLAGE_LINK_DISTANCE) {
                        belongsToVillage = true;
                        break;
                    }
                }
                if (!belongsToVillage) {
                    continue;
                }
            }
            golemIds.add(golem.getUniqueId());
        }
        return golemIds.size();
    }

    private int countIronGolems(Collection<Villager> village) {
        if (village.isEmpty()) {
            return 0;
        }

        Set<UUID> golemIds = new HashSet<>();
        for (Villager villager : village) {
            Collection<Entity> nearby = villager.getWorld().getNearbyEntities(
                    villager.getLocation(), VILLAGE_LINK_DISTANCE, VILLAGE_LINK_DISTANCE, VILLAGE_LINK_DISTANCE,
                    entity -> entity instanceof IronGolem
            );
            for (Entity entity : nearby) {
                golemIds.add(entity.getUniqueId());
            }
        }
        return golemIds.size();
    }

    private boolean isValidBedLocation(Location location, org.bukkit.World world) {
        if (location == null || location.getWorld() == null || world == null
                || !location.getWorld().equals(world)) {
            return false;
        }

        String typeName = location.getBlock().getType().name();
        return typeName.endsWith("_BED") || typeName.equals("BED");
    }

    private void scanPhysicalBeds(Location center, double radius, Set<String> bedLocations) {
        if (center.getWorld() == null) {
            return;
        }

        World world = center.getWorld();
        int centerX = center.getBlockX();
        int centerY = center.getBlockY();
        int centerZ = center.getBlockZ();
        int blockRadius = (int) Math.ceil(radius);

        int minY = Math.max(world.getMinHeight(), centerY - blockRadius);
        int maxY = Math.min(world.getMaxHeight() - 1, centerY + blockRadius);
        double radiusSquared = radius * radius;
        for (int x = centerX - blockRadius; x <= centerX + blockRadius; x++) {
            int dx = x - centerX;
            for (int z = centerZ - blockRadius; z <= centerZ + blockRadius; z++) {
                int dz = z - centerZ;
                for (int y = minY; y <= maxY; y++) {
                    int dy = y - centerY;
                    if (dx * dx + dy * dy + dz * dz > radiusSquared) {
                        continue;
                    }

                    Block block = world.getBlockAt(x, y, z);
                    if (!(block.getBlockData() instanceof Bed bed)) {
                        continue;
                    }

                    int otherX = x;
                    int otherZ = z;
                    if (bed.getPart() == Bed.Part.HEAD) {
                        switch (bed.getFacing()) {
                            case SOUTH -> otherZ--;
                            case NORTH -> otherZ++;
                            case EAST -> otherX--;
                            case WEST -> otherX++;
                            default -> {
                            }
                        }
                    } else {
                        switch (bed.getFacing()) {
                            case SOUTH -> otherZ++;
                            case NORTH -> otherZ--;
                            case EAST -> otherX++;
                            case WEST -> otherX--;
                            default -> {
                            }
                        }
                    }

                    int minX = Math.min(x, otherX);
                    int maxX = Math.max(x, otherX);
                    int minZ = Math.min(z, otherZ);
                    int maxZ = Math.max(z, otherZ);
                    bedLocations.add(world.getName() + ":BED:" + minX + ":" + y
                            + ":" + minZ + ":" + maxX + ":" + maxZ);
                }
            }
        }
    }

    private double getMaxPoiDistanceSquared(Location poi, Location center, double currentMax) {
        if (poi != null && poi.getWorld() != null && poi.getWorld().equals(center.getWorld())) {
            return Math.max(currentMax, poi.distanceSquared(center));
        }
        return currentMax;
    }

    private void addPoiLocation(Set<String> poiLocations, Location poi, Location center, double radius) {
        if (poi != null && poi.getWorld() != null
                && poi.getWorld().equals(center.getWorld())
                && poi.distanceSquared(center) <= radius * radius) {
            poiLocations.add(poi.getWorld().getName() + ":" + poi.getBlockX()
                    + ":" + poi.getBlockY() + ":" + poi.getBlockZ());
        }
    }
}
