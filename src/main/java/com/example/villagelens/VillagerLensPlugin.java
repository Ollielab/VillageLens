package com.example.villagelens;

import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BellRingEvent;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class VillagerLensPlugin extends JavaPlugin implements Listener {

    private static final long PLAYER_JOIN_UPDATE_DELAY_TICKS = 40L;
    private static final String STATS_PERMISSION = "villagelens.stats";

    private BukkitTask updateTask;
    private final VillageAnalyzer analyzer = new VillageAnalyzer();
    private final Map<UUID, Collection<Villager>> trackedVillages = new HashMap<>();
    private VillageLensConfig config;
    private VillageBossBarManager bossBarManager;
    private VillageBorderManager borderManager;

    @Override
    public void onEnable() {
        config = new VillageLensConfig(this);
        config.load();
        bossBarManager = new VillageBossBarManager(this, config);
        borderManager = new VillageBorderManager(this, config);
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
        borderManager.cancel(player.getUniqueId());
        trackedVillages.remove(player.getUniqueId());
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

        if (!player.hasPermission(STATS_PERMISSION)
                || config.isDisabled(player.getUniqueId())) {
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
        borderManager.show(player, border.center(), border.radius());
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        analyzer.invalidateBedCache(event.getBlock().getLocation());
    }

    @EventHandler
    public void onBlockPlace(BlockPlaceEvent event) {
        analyzer.invalidateBedCache(event.getBlock().getLocation());
    }

    @EventHandler
    public void onBedBlockBurn(BlockBurnEvent event) {
        analyzer.invalidateBedCache(event.getBlock().getLocation());
    }

    @EventHandler
    public void onBlockPistonExtend(BlockPistonExtendEvent event) {
        invalidateBedCache(event.getBlocks());
    }

    @EventHandler
    public void onBlockPistonRetract(BlockPistonRetractEvent event) {
        invalidateBedCache(event.getBlocks());
    }

    @EventHandler
    public void onBlockExplode(BlockExplodeEvent event) {
        invalidateBedCache(event.blockList());
    }

    @EventHandler
    public void onEntityExplode(EntityExplodeEvent event) {
        invalidateBedCache(event.blockList());
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        analyzer.invalidateBedCache(event.getWorld(),
                event.getChunk().getX(), event.getChunk().getZ());
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        borderManager.cancel(playerId);
        trackedVillages.remove(playerId);
        bossBarManager.remove(event.getPlayer());
    }

    @Override
    public void onDisable() {
        if (updateTask != null) {
            updateTask.cancel();
            updateTask = null;
        }

        borderManager.clear();

        bossBarManager.removeAll();
        trackedVillages.clear();
    }


    private void refreshAllPlayers() {
        for (Player player : getServer().getOnlinePlayers()) {
            updateBossBar(player);
        }
    }

    private void updateBossBar(Player player) {
        Location location = player.getLocation();

        if (!player.hasPermission(STATS_PERMISSION)
                || config.isDisabled(player.getUniqueId())) {
            borderManager.cancel(player.getUniqueId());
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
            village = trackedVillages.get(playerId);
        }

        if (village == null || village.isEmpty()) {
            trackedVillages.remove(playerId);
            fadeOutBossBar(player);
            return;
        }

        VillageAnalyzer.VillageBorder border = analyzer.calculateVillageBorder(
                village, location, config.villageBorderMaxRadius());
        if (border == null || border.center().getWorld() == null
                || location.getWorld() == null
                || !border.center().getWorld().equals(location.getWorld())) {
            trackedVillages.remove(playerId);
            fadeOutBossBar(player);
            return;
        }

        double dx = border.center().getX() - location.getX();
        double dz = border.center().getZ() - location.getZ();
        if (dx * dx + dz * dz > border.radius() * border.radius()) {
            trackedVillages.remove(playerId);
            fadeOutBossBar(player);
            return;
        }

        trackedVillages.put(playerId, village);

        if (isDeepUndergroundWithoutUndergroundVillage(location, village)) {
            trackedVillages.remove(playerId);
            fadeOutBossBar(player);
            return;
        }

        VillageStats stats = analyzer.countVillage(village,
                border.center(), border.radius());
        if (stats.totalVillagers() == 0) {
            fadeOutBossBar(player);
            return;
        }

        bossBarManager.show(player, stats);
    }

    private boolean isDeepUndergroundWithoutUndergroundVillage(
            Location playerLocation, Collection<Villager> village) {
        World world = playerLocation.getWorld();
        if (world == null || world.getEnvironment() != World.Environment.NORMAL) {
            return false;
        }

        int undergroundDepth = config.bossBarUndergroundDepthBlocks();
        int playerSurfaceY = world.getHighestBlockYAt(playerLocation.getBlockX(),
                playerLocation.getBlockZ(), HeightMap.MOTION_BLOCKING_NO_LEAVES);
        if (playerSurfaceY - playerLocation.getY() < undergroundDepth) {
            return false;
        }

        for (Villager villager : village) {
            Location villagerLocation = villager.getLocation();
            if (!world.equals(villagerLocation.getWorld())
                    || Math.abs(villagerLocation.getY() - playerLocation.getY()) > undergroundDepth) {
                continue;
            }

            int villageSurfaceY = world.getHighestBlockYAt(villagerLocation.getBlockX(),
                    villagerLocation.getBlockZ(), HeightMap.MOTION_BLOCKING_NO_LEAVES);
            if (villageSurfaceY - villagerLocation.getY() >= undergroundDepth) {
                return false;
            }
        }

        return true;
    }


    private void removeBossBar(Player player) {
        bossBarManager.remove(player);
        trackedVillages.remove(player.getUniqueId());
    }

    private void fadeOutBossBar(Player player) {
        bossBarManager.fadeOut(player);
    }

    private void invalidateBedCache(Collection<Block> blocks) {
        for (Block block : blocks) {
            analyzer.invalidateBedCache(block.getLocation());
        }
    }

}