package com.example.villagelens;

import org.bukkit.Location;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.Collection;
import java.util.UUID;

public class VillagerLensPlugin extends JavaPlugin implements Listener {

    private static final long PLAYER_JOIN_UPDATE_DELAY_TICKS = 40L;

    private BukkitTask updateTask;
    private final VillageAnalyzer analyzer = new VillageAnalyzer();
    private final VillageTracker tracker = new VillageTracker();
    private VillageLensConfig config;
    private VillageBossBarManager bossBarManager;

    @Override
    public void onEnable() {
        config = new VillageLensConfig(this);
        config.load();
        bossBarManager = new VillageBossBarManager(this);
        getServer().getPluginManager().registerEvents(this, this);

        PluginCommand villageLensCommand = getCommand("villagelens");
        if (villageLensCommand != null) {
            VillageLensCommand command = new VillageLensCommand(config, this::refreshAllPlayers);
            villageLensCommand.setExecutor(command);
            villageLensCommand.setTabCompleter(command);
        }

        updateTask = getServer().getScheduler().runTaskTimer(this, () -> {
            for (Player player : getServer().getOnlinePlayers()) {
                updateBossBar(player);
            }
        }, 20L, config.updateIntervalTicks());
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        getServer().getScheduler().runTaskLater(this, () -> {
            if (player.isOnline()) {
                updateBossBar(player);
            }
        }, PLAYER_JOIN_UPDATE_DELAY_TICKS);
    }

    @EventHandler
    public void onPlayerChangedWorld(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        tracker.remove(player.getUniqueId());
        bossBarManager.remove(player);

        getServer().getScheduler().runTaskLater(this, () -> {
            if (player.isOnline() && player.getWorld() != event.getFrom()) {
                updateBossBar(player);
            }
        }, 1L);
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        if (event.getBlock().getBlockData() instanceof org.bukkit.block.data.type.Bed) {
            analyzer.invalidateBedCache();
        }
    }

    @EventHandler
    public void onBlockPlace(BlockPlaceEvent event) {
        if (event.getBlock().getBlockData() instanceof org.bukkit.block.data.type.Bed) {
            analyzer.invalidateBedCache();
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        tracker.remove(playerId);
        bossBarManager.remove(event.getPlayer());
    }

    @Override
    public void onDisable() {
        if (updateTask != null) {
            updateTask.cancel();
            updateTask = null;
        }

        bossBarManager.removeAll();
        tracker.clear();
    }


    private void refreshAllPlayers() {
        for (Player player : getServer().getOnlinePlayers()) {
            updateBossBar(player);
        }
    }

    private void updateBossBar(Player player) {
        Location location = player.getLocation();

        if (config.isDisabled(player.getUniqueId())) {
            removeBossBar(player);
            return;
        }
        if (analyzer.isRaidActive(location)) {
            removeBossBar(player);
            return;
        }

        UUID playerId = player.getUniqueId();
        Collection<Villager> village = analyzer.findVillageVillagers(location);
        if (village.isEmpty()) {
            Collection<Villager> tracked = tracker.get(playerId);
            if (tracked != null && analyzer.isNearVillage(location, tracked, config.bossBarDistance())) {
                village = tracked;
            } else {
                tracker.remove(playerId);
                fadeOutBossBar(player);
                return;
            }
        } else if (!analyzer.isNearVillage(location, village, config.bossBarDistance())) {
            tracker.remove(playerId);
            fadeOutBossBar(player);
            return;
        } else {
            tracker.track(playerId, village);
        }

        VillageStats stats = analyzer.countVillage(village, location);
        if (stats.totalVillagers() == 0 && stats.poiCount() == 0) {
            fadeOutBossBar(player);
            return;
        }

        bossBarManager.show(player, stats);
    }


    private void removeBossBar(Player player) {
        bossBarManager.remove(player);
        tracker.remove(player.getUniqueId());
    }

    private void fadeOutBossBar(Player player) {
        bossBarManager.fadeOut(player);
    }

}