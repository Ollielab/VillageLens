package com.example.villagelens;

public record VillageStats(
        int totalVillagers,
        int employed,
        int validBeds,
        int ironGolems,
        GrowthState growthState
) {
    public enum GrowthState {
        GROWING,
        BREEDING,
        NEEDING_FOOD,
        AT_CAPACITY
    }
}
