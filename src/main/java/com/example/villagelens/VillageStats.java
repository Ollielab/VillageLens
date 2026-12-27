package com.example.villagelens;

public record VillageStats(
        int totalVillagers,
        int withHome,
        int employed,
        int validBeds,
        int poiCount,
        int ironGolems,
        int centerX,
        int centerZ,
        int distanceFromPlayer
) {}
