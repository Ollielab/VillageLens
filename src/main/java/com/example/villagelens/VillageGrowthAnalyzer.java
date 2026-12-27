package com.example.villagelens;

import org.bukkit.Material;
import org.bukkit.entity.Villager;
import org.bukkit.inventory.ItemStack;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

public class VillageGrowthAnalyzer {
    private static final long GROWING_DURATION_MILLIS = 5 * 60 * 1000L;

    private final Map<String, PopulationSnapshot> populationSnapshots = new HashMap<>();

    private record PopulationSnapshot(int population, long growingUntilMillis) {}

    public record Analysis(
            int adultVillagers,
            int willingVillagers,
            VillageGrowthState state
    ) {}

    public Analysis analyze(Collection<Villager> villagers, String populationKey, int bedCount) {
        int adultVillagers = 0;
        int willingVillagers = 0;

        for (Villager villager : villagers) {
            int breedingFood = 0;
            if (villager.getInventory() != null) {
                for (ItemStack item : villager.getInventory().getContents()) {
                    if (item != null && isBreedingFood(item.getType())) {
                        breedingFood += item.getAmount();
                    }
                }
            }

            if (villager.isAdult()) {
                adultVillagers++;
                if (breedingFood >= 12) {
                    willingVillagers++;
                }
            }
        }

        long now = System.currentTimeMillis();
        PopulationSnapshot previous = populationSnapshots.get(populationKey);
        PopulationSnapshot updated;

        if (previous != null && villagers.size() > previous.population()) {
            updated = new PopulationSnapshot(villagers.size(), now + GROWING_DURATION_MILLIS);
        } else if (previous != null && now < previous.growingUntilMillis()) {
            updated = new PopulationSnapshot(villagers.size(), previous.growingUntilMillis());
        } else {
            updated = new PopulationSnapshot(villagers.size(), 0L);
        }
        populationSnapshots.put(populationKey, updated);

        VillageGrowthState state;
        if (bedCount <= villagers.size()) {
            state = VillageGrowthState.AT_CAPACITY;
        } else if (updated.growingUntilMillis() > now) {
            state = VillageGrowthState.GROWING;
        } else if (willingVillagers >= 2) {
            state = VillageGrowthState.BREEDING;
        } else {
            state = VillageGrowthState.NEEDING_FOOD;
        }

        return new Analysis(adultVillagers, willingVillagers, state);
    }

    public void clear() {
        populationSnapshots.clear();
    }

    private boolean isBreedingFood(Material material) {
        return material == Material.BREAD
                || material == Material.CARROT
                || material == Material.POTATO
                || material == Material.BEETROOT;
    }
}
