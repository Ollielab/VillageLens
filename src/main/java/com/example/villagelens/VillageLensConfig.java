package com.example.villagelens;

import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public class VillageLensConfig {
    private static final long DEFAULT_UPDATE_INTERVAL_TICKS = 20L;
    private static final long DEFAULT_BOSS_BAR_DETAIL_ROTATION_SECONDS = 5L;
    private static final int DEFAULT_VILLAGE_BORDER_DURATION_SECONDS = 60;
    private static final double DEFAULT_VILLAGE_BORDER_AIR_HEIGHT = 7.0;
    private static final double DEFAULT_VILLAGE_BORDER_MAX_RADIUS = 128.0;
    private static final int DEFAULT_BOSS_BAR_UNDERGROUND_DEPTH_BLOCKS = 32;

    private final JavaPlugin plugin;
    private final Set<UUID> disabledPlayers = new HashSet<>();

    public VillageLensConfig(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void load() {
        plugin.saveDefaultConfig();
        disabledPlayers.clear();
        for (String playerId : plugin.getConfig().getStringList("disabled-players")) {
            try {
                disabledPlayers.add(UUID.fromString(playerId));
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    public boolean isDisabled(UUID playerId) {
        return disabledPlayers.contains(playerId);
    }

    public void setDisabled(UUID playerId, boolean disabled) {
        if (disabled) {
            disabledPlayers.add(playerId);
        } else {
            disabledPlayers.remove(playerId);
        }
        saveDisabledPlayers();
    }

    public long updateIntervalTicks() {
        return Math.max(1L,
                plugin.getConfig().getLong("update-interval-ticks", DEFAULT_UPDATE_INTERVAL_TICKS));
    }

    public long bossBarDetailRotationSeconds() {
        return Math.max(1L,
                plugin.getConfig().getLong("boss-bar-detail-rotation-seconds",
                        DEFAULT_BOSS_BAR_DETAIL_ROTATION_SECONDS));
    }

    public int villageBorderDurationSeconds() {
        int duration = plugin.getConfig().getInt("village-border-duration-seconds",
                DEFAULT_VILLAGE_BORDER_DURATION_SECONDS);
        return Math.max(1, duration);
    }

    public double villageBorderAirHeight() {
        double height = plugin.getConfig().getDouble("village-border-air-height",
                DEFAULT_VILLAGE_BORDER_AIR_HEIGHT);
        return Math.max(1.0, height);
    }

    public double villageBorderMaxRadius() {
        double radius = plugin.getConfig().getDouble("village-border-max-radius",
                DEFAULT_VILLAGE_BORDER_MAX_RADIUS);
        return Math.max(VillageAnalyzer.MIN_DYNAMIC_RADIUS, radius);
    }

    public int bossBarUndergroundDepthBlocks() {
        return Math.max(1, plugin.getConfig().getInt("boss-bar-underground-depth-blocks",
                DEFAULT_BOSS_BAR_UNDERGROUND_DEPTH_BLOCKS));
    }

    private void saveDisabledPlayers() {
        List<String> playerIds = new ArrayList<>();
        for (UUID playerId : disabledPlayers) {
            playerIds.add(playerId.toString());
        }
        plugin.getConfig().set("disabled-players", playerIds);
        plugin.saveConfig();
    }
}
