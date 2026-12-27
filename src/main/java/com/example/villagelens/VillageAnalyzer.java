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

    private static final long RAID_CACHE_TTL_MILLIS = 1000L;
    private static final long VILLAGE_STATS_CACHE_TTL_MILLIS = 1000L;

    private final Map<String, Set<String>> chunkBedIndex = new HashMap<>();
    private final Map<String, RaidCacheEntry> raidCache = new HashMap<>();
    private final Map<String, VillageStatsCacheEntry> villageStatsCache = new HashMap<>();

    private record RaidCacheEntry(long expiresAtMillis, List<Location> raidLocations) {}
    private record VillageStatsCacheEntry(long expiresAtMillis, VillageStats stats) {}

    public record VillageBorder(Location center, double radius) {}

    private static final double BED_SEARCH_FALLBACK_DISTANCE = 48.0;
    static final double VILLAGE_LINK_DISTANCE = 128.0;
    public static final double MIN_DYNAMIC_RADIUS = 12.0;
    private static final double RAID_DISTANCE = 64.0;
    private static final double IRON_GOLEM_SEARCH_DISTANCE = 64.0;
    static final double MAX_DYNAMIC_RADIUS = 128.0;

    public VillageStats countVillage(Collection<Villager> village, Location playerLocation) {
        if (village == null || village.isEmpty()) {
            return new VillageStats(0, 0, 0, 0, 0, 0, 0, 0);
        }

        if (playerLocation != null && playerLocation.getWorld() != null) {
            VillageStats cached = getCachedVillageStats(village);
            if (cached != null) {
                Location villageCenter = new Location(playerLocation.getWorld(),
                        cached.centerX(), 0.0, cached.centerZ());
                int distance = calculateHorizontalDistance(villageCenter, playerLocation);
                return new VillageStats(cached.totalVillagers(), cached.employed(),
                        cached.validBeds(), cached.poiCount(), cached.ironGolems(),
                        cached.centerX(), cached.centerZ(), distance);
            }
        }
        int employed = 0;
        Set<String> poiLocations = new HashSet<>();
        Set<String> bedLocations = new HashSet<>();

        for (Villager villager : village) {
            Location home = villager.getMemory(MemoryKey.HOME);
            if (isValidBedLocation(home, villager.getWorld())) {
                String bedLocation = getBedKey(home);
                poiLocations.add(locationKey(home));
                bedLocations.add(bedLocation);
            }

            addPoiLocation(poiLocations, villager.getMemory(MemoryKey.JOB_SITE), villager.getLocation(), Double.MAX_VALUE);
            addPoiLocation(poiLocations, villager.getMemory(MemoryKey.MEETING_POINT), villager.getLocation(), Double.MAX_VALUE);

            Location jobSite = villager.getMemory(MemoryKey.JOB_SITE);
            boolean hasProfession = villager.getProfession() != Villager.Profession.NONE
                    && villager.getProfession() != Villager.Profession.NITWIT;
            boolean hasJobMemory = jobSite != null
                    && jobSite.getWorld() != null
                    && jobSite.getWorld().equals(villager.getWorld());
            if (hasProfession || hasJobMemory) {
                employed++;
            }
        }

        Location villageCenter = calculateVillageCenter(village, playerLocation);
        if (villageCenter != null) {
            double villageRadius = Math.max(BED_SEARCH_FALLBACK_DISTANCE,
                    calculateVillageRadius(villageCenter, village));
            scanCachedPhysicalBeds(villageCenter, villageRadius, bedLocations);
        }

        int ironGolems = countIronGolems(village);
        int distance = playerLocation != null && villageCenter != null
                ? calculateHorizontalDistance(villageCenter, playerLocation)
                : 0;
        VillageStats result = new VillageStats(village.size(), employed, bedLocations.size(), poiLocations.size(), ironGolems,
                villageCenter != null ? villageCenter.getBlockX() : 0,
                villageCenter != null ? villageCenter.getBlockZ() : 0,
                distance);
        cacheVillageStats(village, result);
        return result;
    }

    public VillageBorder calculateVillageBorder(Collection<Villager> village, Location reference, double maximumRadius) {
        Location center = calculateVillageCenter(village, reference);
        if (center == null) {
            return null;
        }
        double radius = Math.max(MIN_DYNAMIC_RADIUS,
                calculateVillageRadius(center, village, maximumRadius));
        return new VillageBorder(center, radius);
    }

    public double calculateVillageRadius(Location center, Collection<Villager> village) {
        return calculateVillageRadius(center, village, MAX_DYNAMIC_RADIUS);
    }

    public double calculateVillageRadius(Location center, Collection<Villager> village, double maximumRadius) {
        double radiusSquared = 0.0;
        for (Villager villager : village) {
            radiusSquared = Math.max(radiusSquared, villager.getLocation().distanceSquared(center));
            radiusSquared = getMaxPoiDistanceSquared(villager.getMemory(MemoryKey.HOME), center, radiusSquared);
            radiusSquared = getMaxPoiDistanceSquared(villager.getMemory(MemoryKey.JOB_SITE), center, radiusSquared);
            radiusSquared = getMaxPoiDistanceSquared(villager.getMemory(MemoryKey.MEETING_POINT), center, radiusSquared);
        }
        return Math.min(Math.max(MIN_DYNAMIC_RADIUS, maximumRadius), Math.sqrt(radiusSquared));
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

        World world = location.getWorld();
        long now = System.currentTimeMillis();
        RaidCacheEntry entry = raidCache.get(world.getName());
        List<Location> raidLocations;
        if (entry != null && entry.expiresAtMillis() > now) {
            raidLocations = entry.raidLocations();
        } else {
            raidLocations = new ArrayList<>();
            for (Raid raid : world.getRaids()) {
                if (raid.getStatus() == Raid.RaidStatus.ONGOING) {
                    raidLocations.add(raid.getLocation().clone());
                }
            }
            raidCache.put(world.getName(),
                    new RaidCacheEntry(now + RAID_CACHE_TTL_MILLIS, List.copyOf(raidLocations)));
        }

        double raidDistanceSquared = RAID_DISTANCE * RAID_DISTANCE;
        for (Location raidLocation : raidLocations) {
            if (raidLocation.getWorld() != null
                    && raidLocation.getWorld().equals(world)
                    && raidLocation.distanceSquared(location) <= raidDistanceSquared) {
                return true;
            }
        }
        return false;
    }

    public Location calculateVillageCenter(Collection<Villager> village, Location reference) {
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

    private int countIronGolems(Collection<Villager> village) {
        if (village.isEmpty()) {
            return 0;
        }

        Set<UUID> golemIds = new HashSet<>();
        for (Villager villager : village) {
            Collection<Entity> nearby = villager.getWorld().getNearbyEntities(
                    villager.getLocation(), IRON_GOLEM_SEARCH_DISTANCE, IRON_GOLEM_SEARCH_DISTANCE,
                    IRON_GOLEM_SEARCH_DISTANCE,
                    entity -> entity instanceof IronGolem
            );
            for (Entity entity : nearby) {
                golemIds.add(entity.getUniqueId());
            }
        }
        return golemIds.size();
    }

    private String getBedKey(Location location) {
        Bed bed = (Bed) location.getBlock().getBlockData();

        int otherX = location.getBlockX();
        int otherZ = location.getBlockZ();
        if (bed.getPart() == Bed.Part.HEAD) {
            switch (bed.getFacing()) {
                case SOUTH -> otherZ--;
                case NORTH -> otherZ++;
                case EAST -> otherX--;
                case WEST -> otherX++;
                default -> {}
            }
        } else {
            switch (bed.getFacing()) {
                case SOUTH -> otherZ++;
                case NORTH -> otherZ--;
                case EAST -> otherX++;
                case WEST -> otherX--;
                default -> {}
            }
        }

        int minX = Math.min(location.getBlockX(), otherX);
        int maxX = Math.max(location.getBlockX(), otherX);
        int minZ = Math.min(location.getBlockZ(), otherZ);
        int maxZ = Math.max(location.getBlockZ(), otherZ);
        return location.getWorld().getName() + ":BED:" + minX + ":" + location.getBlockY()
                + ":" + minZ + ":" + maxX + ":" + maxZ;
    }

    public void invalidateBedCache() {
        chunkBedIndex.clear();
        villageStatsCache.clear();
    }

    private void scanCachedPhysicalBeds(Location center, double radius, Set<String> bedLocations) {
        if (center == null || center.getWorld() == null) {
            return;
        }

        World world = center.getWorld();
        int blockRadius = (int) Math.ceil(radius);
        int minChunkX = (center.getBlockX() - blockRadius) >> 4;
        int maxChunkX = (center.getBlockX() + blockRadius) >> 4;
        int minChunkZ = (center.getBlockZ() - blockRadius) >> 4;
        int maxChunkZ = (center.getBlockZ() + blockRadius) >> 4;

        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                String chunkKey = world.getName() + ":" + chunkX + ":" + chunkZ;
                Set<String> indexedBeds = chunkBedIndex.get(chunkKey);
                if (indexedBeds == null) {
                    indexedBeds = scanChunkForBeds(world, chunkX, chunkZ);
                    chunkBedIndex.put(chunkKey, indexedBeds);
                }

                for (String bedKey : indexedBeds) {
                    String[] parts = bedKey.split(":");
                    if (parts.length < 7) {
                        continue;
                    }
                    try {
                        int minBedX = Integer.parseInt(parts[2]);
                        int minBedZ = Integer.parseInt(parts[4]);
                        int maxBedX = Integer.parseInt(parts[5]);
                        int maxBedZ = Integer.parseInt(parts[6]);
                        int bedX = (minBedX + maxBedX) / 2;
                        int bedZ = (minBedZ + maxBedZ) / 2;
                        int dx = bedX - center.getBlockX();
                        int dz = bedZ - center.getBlockZ();
                        if (dx * dx + dz * dz <= radius * radius) {
                            bedLocations.add(bedKey);
                        }
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        }
    }

    private Set<String> scanChunkForBeds(World world, int chunkX, int chunkZ) {
        Set<String> beds = new HashSet<>();
        if (!world.isChunkLoaded(chunkX, chunkZ)) {
            return beds;
        }

        int startX = chunkX << 4;
        int startZ = chunkZ << 4;
        for (int x = startX; x < startX + 16; x++) {
            for (int z = startZ; z < startZ + 16; z++) {
                for (int y = world.getMinHeight(); y < world.getMaxHeight(); y++) {
                    Block block = world.getBlockAt(x, y, z);
                    if (block.getBlockData() instanceof Bed) {
                        beds.add(getBedKey(block.getLocation()));
                    }
                }
            }
        }
        return Set.copyOf(beds);
    }

    private boolean isValidBedLocation(Location location, org.bukkit.World world) {
        if (location == null || location.getWorld() == null || world == null
                || !location.getWorld().equals(world)) {
            return false;
        }

        String typeName = location.getBlock().getType().name();
        return typeName.endsWith("_BED") || typeName.equals("BED");
    }

    private String villageStatsKey(Collection<Villager> village) {
        if (village == null) {
            return "[]";
        }

        List<String> signatures = new ArrayList<>();
        for (Villager villager : village) {
            if (villager != null) {
                signatures.add(villager.getUniqueId() + "|"
                        + villager.getProfession().name() + "|"
                        + locationKey(villager.getMemory(MemoryKey.HOME)) + "|"
                        + locationKey(villager.getMemory(MemoryKey.JOB_SITE)) + "|"
                        + locationKey(villager.getMemory(MemoryKey.MEETING_POINT)));
            }
        }
        signatures.sort((first, second) -> {
            if (first == null) {
                return second == null ? 0 : -1;
            }
            if (second == null) {
                return 1;
            }
            return first.compareTo(second);
        });
        return signatures.toString();
    }

    private String locationKey(Location location) {
        if (location == null || location.getWorld() == null) {
            return "-";
        }
        return location.getWorld().getName() + ":"
                + location.getBlockX() + ":"
                + location.getBlockY() + ":"
                + location.getBlockZ();
    }

    private VillageStats getCachedVillageStats(Collection<Villager> village) {
        VillageStatsCacheEntry entry = villageStatsCache.get(villageStatsKey(village));
        if (entry != null && entry.expiresAtMillis() > System.currentTimeMillis()) {
            return entry.stats();
        }
        villageStatsCache.remove(villageStatsKey(village));
        return null;
    }

    private void cacheVillageStats(Collection<Villager> village, VillageStats stats) {
        villageStatsCache.put(villageStatsKey(village),
                new VillageStatsCacheEntry(System.currentTimeMillis() + VILLAGE_STATS_CACHE_TTL_MILLIS, stats));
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
            poiLocations.add(locationKey(poi));
        }
    }
}
