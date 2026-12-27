package com.example.villagelens;

import org.bukkit.entity.Villager;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class VillageTracker {
    private final Map<UUID, Collection<Villager>> trackedVillages = new HashMap<>();

    public Collection<Villager> get(UUID playerId) {
        return trackedVillages.get(playerId);
    }

    public void track(UUID playerId, Collection<Villager> village) {
        trackedVillages.put(playerId, village);
    }

    public void remove(UUID playerId) {
        trackedVillages.remove(playerId);
    }

    public void clear() {
        trackedVillages.clear();
    }
}
