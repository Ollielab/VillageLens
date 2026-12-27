package com.example.villagelens;

import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.ArrayList;
import java.util.List;

public class VillagerLensPlugin extends JavaPlugin implements Listener {

    private static final long UPDATE_INTERVAL_TICKS = 40L;
    private static final long DISTANCE_CHECK_INTERVAL_TICKS = 10L;
    private static final double BOSS_BAR_DISTANCE = 64.0;

    private BukkitTask updateTask;
    private final Set<UUID> disabledPlayers = new HashSet<>();
    private final VillageAnalyzer analyzer = new VillageAnalyzer();
    private final Map<UUID, Location> lastAnalyzedLocations = new HashMap<>();
    private final Map<UUID, Collection<Villager>> trackedVillages = new HashMap<>();
    private VillageBossBarManager bossBarManager;

    @Override
    public void onEnable() {
        bossBarManager = new VillageBossBarManager(this);
        for (String playerId : getConfig().getStringList("disabled-players")) {
            try {
                disabledPlayers.add(UUID.fromString(playerId));
            } catch (IllegalArgumentException exception) {
                getLogger().warning("Ignoring invalid player UUID in disabled-players: " + playerId);
            }
        }
        getServer().getPluginManager().registerEvents(this, this);

        PluginCommand villageLensCommand = getCommand("villagelens");
        if (villageLensCommand != null) {
            villageLensCommand.setExecutor(this);
            villageLensCommand.setTabCompleter(this);
        }

        updateTask = getServer().getScheduler().runTaskTimer(this, () -> {
            for (Player player : getServer().getOnlinePlayers()) {
                updateBossBar(player);
            }
        }, 20L, UPDATE_INTERVAL_TICKS);

        getServer().getScheduler().runTaskTimer(this, () -> {
            for (Player player : getServer().getOnlinePlayers()) {
                if (bossBarManager.hasBossBar(player)) {
                    Collection<Villager> village = analyzer.findVillageVillagers(player.getLocation());
                    if (village.isEmpty()
                            || !analyzer.isNearVillage(player.getLocation(), village, BOSS_BAR_DISTANCE)) {
                        fadeOutBossBar(player);
                    }
                }
            }
        }, 20L, DISTANCE_CHECK_INTERVAL_TICKS);

        getLogger().info("VillageLens enabled!");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> suggestions = new ArrayList<>();
            suggestions.add("enable");
            suggestions.add("disable");

            String input = args[0].toLowerCase();
            suggestions.removeIf(suggestion -> !suggestion.toLowerCase().startsWith(input));
            return suggestions;
        }
        return List.of();
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        getServer().getScheduler().runTaskLater(this, () -> {
            if (player.isOnline()) {
                updateBossBar(player);
            }
        }, 1L);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        lastAnalyzedLocations.remove(playerId);
        trackedVillages.remove(playerId);
        bossBarManager.remove(event.getPlayer());
    }

    @Override
    public void onDisable() {
        if (updateTask != null) {
            updateTask.cancel();
            updateTask = null;
        }

        bossBarManager.removeAll();
        lastAnalyzedLocations.clear();
        trackedVillages.clear();

        saveDisabledPlayers();
    }

    private void saveDisabledPlayers() {
        List<String> playerIds = new ArrayList<>();
        for (UUID playerId : disabledPlayers) {
            playerIds.add(playerId.toString());
        }
        getConfig().set("disabled-players", playerIds);
        saveConfig();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(ChatColor.RED + "This command can only be run by a player.");
            return true;
        }

        UUID playerId = player.getUniqueId();
        if (args.length > 0) {
            if (args[0].equalsIgnoreCase("enable")) {
                disabledPlayers.remove(playerId);
                saveDisabledPlayers();
                player.sendMessage(ChatColor.GREEN + "VillageLens has been enabled for you.");
                updateBossBar(player);
                return true;
            }

            if (args[0].equalsIgnoreCase("disable")) {
                disabledPlayers.add(playerId);
                removeBossBar(player);
                saveDisabledPlayers();
                player.sendMessage(ChatColor.YELLOW + "VillageLens has been disabled for you.");
                return true;
            }

            player.sendMessage(ChatColor.RED + "Usage: /villagelens [enable|disable]");
            return true;
        }

        if (disabledPlayers.contains(playerId)) {
            player.sendMessage(ChatColor.RED + "VillageLens is disabled. Use /villagelens enable to enable it.");
            return true;
        }

        if (analyzer.isRaidActive(player.getLocation())) {
            removeBossBar(player);
            player.sendMessage(ChatColor.YELLOW + "VillageLens is hidden during an active raid.");
            return true;
        }

        Collection<Villager> village = analyzer.findVillageVillagers(player.getLocation());
        if (village.isEmpty()) {
            removeBossBar(player);
            player.sendMessage(ChatColor.YELLOW + "You must be near a village to view VillageLens.");
            return true;
        }

        VillageStats stats = analyzer.countVillage(village);

        if (stats.totalVillagers() == 0 && stats.poiCount() == 0) {
            removeBossBar(player);
            player.sendMessage(ChatColor.YELLOW + "No village POIs or villagers found.");
            return true;
        }

        bossBarManager.show(player, stats);

        return true;
    }

    public VillageStats countVillageVillagers(Location center, double radius) {
        return analyzer.countVillageVillagers(center, radius);
    }






    private void updateBossBar(Player player) {
        Location location = player.getLocation();

        if (disabledPlayers.contains(player.getUniqueId()) || analyzer.isRaidActive(location)) {
            removeBossBar(player);
            return;
        }

        UUID playerId = player.getUniqueId();
        Collection<Villager> village = analyzer.findVillageVillagers(location);
        if (village.isEmpty()) {
            Collection<Villager> tracked = trackedVillages.get(playerId);
            if (tracked != null && analyzer.isNearVillage(location, tracked, BOSS_BAR_DISTANCE)) {
                village = tracked;
            } else {
                trackedVillages.remove(playerId);
                fadeOutBossBar(player);
                return;
            }
        } else if (!analyzer.isNearVillage(location, village, BOSS_BAR_DISTANCE)) {
            trackedVillages.remove(playerId);
            fadeOutBossBar(player);
            return;
        } else {
            trackedVillages.put(playerId, village);
        }

        VillageStats stats = analyzer.countVillage(village);
        if (stats.totalVillagers() == 0 && stats.poiCount() == 0) {
            fadeOutBossBar(player);
            return;
        }

        bossBarManager.show(player, stats);
    }


    private void removeBossBar(Player player) {
        bossBarManager.remove(player);
        lastAnalyzedLocations.remove(player.getUniqueId());
        trackedVillages.remove(player.getUniqueId());
    }

    private void fadeOutBossBar(Player player) {
        bossBarManager.fadeOut(player);
        lastAnalyzedLocations.remove(player.getUniqueId());
    }

}