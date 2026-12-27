package com.example.villagelens;

import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public class VillageLensConfig {
    private static final long DEFAULT_UPDATE_INTERVAL_TICKS = 20L;
    private static final double DEFAULT_BOSS_BAR_DISTANCE = 64.0;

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
            } catch (IllegalArgumentException exception) {
                plugin.getLogger().warning("Ignoring invalid player UUID in disabled-players: " + playerId);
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
        return plugin.getConfig().getLong("update-interval-ticks", DEFAULT_UPDATE_INTERVAL_TICKS);
    }

    public double bossBarDistance() {
        return plugin.getConfig().getDouble("boss-bar-distance", DEFAULT_BOSS_BAR_DISTANCE);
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
