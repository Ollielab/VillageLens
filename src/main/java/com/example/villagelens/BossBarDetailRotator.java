package com.example.villagelens;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class BossBarDetailRotator {
    private final Map<UUID, Integer> detailPages = new HashMap<>();
    private final Map<UUID, Long> detailPageEnds = new HashMap<>();

    public String next(UUID playerId, VillageStats stats, long rotationMillis) {
        long now = System.currentTimeMillis();
        long pageEnd = detailPageEnds.getOrDefault(playerId, 0L);
        int detailPage = detailPages.getOrDefault(playerId, 0);

        if (now >= pageEnd) {
            detailPage = (detailPage + 1) % 3;
            detailPages.put(playerId, detailPage);
            detailPageEnds.put(playerId, now + rotationMillis);
        }

        return switch (detailPage) {
            case 0 -> "Growth: " + growthLabel(stats.growthState());
            case 1 -> "Jobs: " + stats.employed();
            default -> "Golems: " + stats.ironGolems();
        };
    }

    public void remove(UUID playerId) {
        detailPages.remove(playerId);
        detailPageEnds.remove(playerId);
    }

    public void clear() {
        detailPages.clear();
        detailPageEnds.clear();
    }

    private String growthLabel(VillageGrowthState state) {
        return switch (state) {
            case GROWING -> "Growing";
            case BREEDING -> "Breeding";
            case NEEDING_FOOD -> "Needing Food";
            case AT_CAPACITY -> "Capacity";
        };
    }
}
