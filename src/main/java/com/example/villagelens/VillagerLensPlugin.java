package com.example.villagelens;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BellRingEvent;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class VillagerLensPlugin extends JavaPlugin implements Listener {

    private static final long PLAYER_JOIN_UPDATE_DELAY_TICKS = 40L;

    private BukkitTask updateTask;
    private final Map<UUID, BukkitRunnable> villageBorderTasks = new HashMap<>();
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
        cancelVillageBorder(player.getUniqueId());
        tracker.remove(player.getUniqueId());
        bossBarManager.remove(player);

        getServer().getScheduler().runTaskLater(this, () -> {
            if (player.isOnline() && player.getWorld() != event.getFrom()) {
                updateBossBar(player);
            }
        }, 1L);
    }

    @EventHandler
    public void onBellRing(BellRingEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }

        if (config.isDisabled(player.getUniqueId())) {
            return;
        }

        Collection<Villager> village = analyzer.findVillageVillagers(event.getBlock().getLocation());
        if (village.isEmpty()
                || !analyzer.isNearVillage(event.getBlock().getLocation(), village,
                        VillageAnalyzer.VILLAGE_LINK_DISTANCE)) {
            player.sendMessage(org.bukkit.ChatColor.YELLOW + "VillageLens: no nearby village found.");
            return;
        }

        VillageAnalyzer.VillageBorder border = analyzer.calculateVillageBorder(
                village, player.getLocation(), config.villageBorderMaxRadius());
        if (border == null) {
            return;
        }
        border.center().setY(event.getBlock().getY() + 1.0);
        showVillageBorder(player, border.center(), border.radius());
    }

    private void showVillageBorder(Player player, Location center, double radius) {
        UUID playerId = player.getUniqueId();
        cancelVillageBorder(playerId);

        final int borderDurationTicks = config.villageBorderDurationSeconds() * 20;
        final double airHeight = config.villageBorderAirHeight();
        World world = center.getWorld();
        if (world == null) {
            return;
        }

        org.bukkit.Particle.DustOptions gold = new org.bukkit.Particle.DustOptions(
                org.bukkit.Color.fromRGB(255, 180, 45), 1.8F);

        BukkitRunnable borderTask = new BukkitRunnable() {
            private int elapsedTicks;

            @Override
            public void run() {
                if (!player.isOnline() || player.getWorld() != world || config.isDisabled(playerId)) {
                    cancel();
                    villageBorderTasks.remove(playerId, this);
                    return;
                }

                elapsedTicks += 5;
                if (elapsedTicks >= borderDurationTicks) {
                    cancel();
                    villageBorderTasks.remove(playerId, this);
                    return;
                }

                int points = Math.max(48, (int) Math.ceil(2.0 * Math.PI * radius / 1.25));

                for (int index = 0; index < points; index++) {
                    double angle = 2.0 * Math.PI * index / points;
                    double x = center.getX() + radius * Math.cos(angle);
                    double z = center.getZ() + radius * Math.sin(angle);

                    int groundY = world.getHighestBlockYAt((int) Math.floor(x), (int) Math.floor(z));
                    player.spawnParticle(org.bukkit.Particle.REDSTONE,
                            new Location(world, x, groundY + 1.15, z),
                            3, 0.10, 0.10, 0.10, 0.0, gold);
                    player.spawnParticle(org.bukkit.Particle.END_ROD,
                            new Location(world, x, groundY + airHeight, z),
                            2, 0.05, 0.05, 0.05, 0.0);
                }
            }
        };
        villageBorderTasks.put(playerId, borderTask);
        borderTask.runTaskTimer(this, 0L, 5L);
    }

    private void cancelVillageBorder(UUID playerId) {
        BukkitRunnable borderTask = villageBorderTasks.remove(playerId);
        if (borderTask != null) {
            borderTask.cancel();
        }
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
        cancelVillageBorder(playerId);
        tracker.remove(playerId);
        bossBarManager.remove(event.getPlayer());
    }

    @Override
    public void onDisable() {
        if (updateTask != null) {
            updateTask.cancel();
            updateTask = null;
        }

        for (BukkitRunnable borderTask : villageBorderTasks.values()) {
            borderTask.cancel();
        }
        villageBorderTasks.clear();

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
            cancelVillageBorder(player.getUniqueId());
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
            if (tracked != null && isPlayerNearVillageBorder(location, tracked)) {
                village = tracked;
            } else {
                tracker.remove(playerId);
                fadeOutBossBar(player);
                return;
            }
        } else if (!isPlayerNearVillageBorder(location, village)) {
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

    private boolean isPlayerNearVillageBorder(Location playerLocation, Collection<Villager> village) {
        VillageAnalyzer.VillageBorder border = analyzer.calculateVillageBorder(
                village, playerLocation, config.villageBorderMaxRadius());
        if (border == null || border.center().getWorld() == null
                || playerLocation.getWorld() == null
                || !border.center().getWorld().equals(playerLocation.getWorld())) {
            return false;
        }

        double dx = border.center().getX() - playerLocation.getX();
        double dz = border.center().getZ() - playerLocation.getZ();
        return dx * dx + dz * dz <= border.radius() * border.radius();
    }


    private void removeBossBar(Player player) {
        bossBarManager.remove(player);
        tracker.remove(player.getUniqueId());
    }

    private void fadeOutBossBar(Player player) {
        bossBarManager.fadeOut(player);
    }

}