package com.example.villagelens;

import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class VillageBossBarManager {

    private static final int FADE_TICKS = 20;
    private static final int EMPTY_HOLD_TICKS = 3;

    private final JavaPlugin plugin;
    private final Map<UUID, BossBar> bossBars = new HashMap<>();
    private final Map<UUID, String> titles = new HashMap<>();
    private final Map<UUID, BukkitRunnable> progressAnimations = new HashMap<>();
    private final Set<UUID> fadingPlayers = new HashSet<>();

    public VillageBossBarManager(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void show(Player player, VillageStats stats) {
        BossBar bossBar = bossBars.computeIfAbsent(player.getUniqueId(),
            id -> plugin.getServer().createBossBar("", BarColor.WHITE, BarStyle.SEGMENTED_12));
        UUID playerId = player.getUniqueId();
        fadingPlayers.remove(playerId);
        BukkitRunnable previousAnimation = progressAnimations.remove(playerId);
        if (previousAnimation != null) {
            previousAnimation.cancel();
        }
        boolean entering = !bossBar.getPlayers().contains(player);
        double targetProgress = stats.validBeds() == 0
                ? 0.0
                : Math.min(1.0, stats.totalVillagers() / (double) stats.validBeds());
        SettlementLevel level = SettlementLevel.forPopulation(stats.totalVillagers());
        bossBar.setColor(level.barColor);
        String title = level.textColor + level.name
                + ChatColor.WHITE + " | Pop: " + stats.totalVillagers() + "/" + stats.validBeds()
                + " | Jobs: " + stats.employed();
        if (title.equals(titles.get(playerId))) {
            if (entering) {
                bossBar.addPlayer(player);
                playVillageEnterNoise(player);
                animateProgress(playerId, bossBar, targetProgress);
            } else {
                bossBar.setProgress(targetProgress);
            }
            return;
        }

        titles.put(playerId, title);
        bossBar.setTitle(title);
        if (entering) {
            bossBar.setProgress(0.0);
            bossBar.addPlayer(player);
            playVillageEnterNoise(player);
            animateProgress(playerId, bossBar, targetProgress);
        } else {
            bossBar.setProgress(targetProgress);
        }
    }

    public boolean hasBossBar(Player player) {
        BossBar bossBar = bossBars.get(player.getUniqueId());
        return bossBar != null && bossBar.getPlayers().contains(player);
    }

    public void fadeOut(Player player) {
        UUID playerId = player.getUniqueId();
        BossBar bossBar = bossBars.get(playerId);
        if (bossBar == null || !bossBar.getPlayers().contains(player)) {
            remove(player);
            return;
        }
        if (!fadingPlayers.add(playerId)) {
            return;
        }

        BukkitRunnable previousAnimation = progressAnimations.remove(playerId);
        if (previousAnimation != null) {
            previousAnimation.cancel();
        }

        double startingProgress = bossBar.getProgress();
        if (startingProgress <= 0.0) {
            remove(player);
            return;
        }

        BukkitRunnable animation = new BukkitRunnable() {
            private int elapsedTicks;

            @Override
            public void run() {
                elapsedTicks++;
                bossBar.setProgress(startingProgress
                        * (1.0 - Math.min(1.0, elapsedTicks / (double) FADE_TICKS)));
                if (elapsedTicks >= FADE_TICKS + EMPTY_HOLD_TICKS) {
                    remove(player);
                }
            }
        };
        progressAnimations.put(playerId, animation);
        animation.runTaskTimer(plugin, 1L, 1L);
    }

    public void remove(Player player) {
        UUID playerId = player.getUniqueId();
        BossBar bossBar = bossBars.remove(playerId);
        titles.remove(playerId);
        fadingPlayers.remove(playerId);
        BukkitRunnable animation = progressAnimations.remove(playerId);
        if (animation != null) {
            animation.cancel();
        }
        if (bossBar != null) {
            bossBar.removeAll();
        }
    }

    public void removeAll() {
        for (BossBar bossBar : bossBars.values()) {
            bossBar.removeAll();
        }
        for (BukkitRunnable animation : progressAnimations.values()) {
            animation.cancel();
        }
        bossBars.clear();
        titles.clear();
        progressAnimations.clear();
        fadingPlayers.clear();
    }

    private void animateProgress(UUID playerId, BossBar bossBar, double targetProgress) {
        BukkitRunnable previousAnimation = progressAnimations.remove(playerId);
        if (previousAnimation != null) {
            previousAnimation.cancel();
        }

        BukkitRunnable animation = new BukkitRunnable() {
            private int elapsedTicks;

            @Override
            public void run() {
                elapsedTicks++;
                bossBar.setProgress(targetProgress * Math.min(1.0, elapsedTicks / 20.0));
                if (elapsedTicks >= 20) {
                    progressAnimations.remove(playerId);
                    cancel();
                }
            }
        };
        progressAnimations.put(playerId, animation);
        animation.runTaskTimer(plugin, 1L, 1L);
    }

    private void playVillageEnterNoise(Player player) {
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.7F, 1.25F);
    }

    private enum SettlementLevel {
        OUTPOST("Outpost", 0, BarColor.WHITE, ChatColor.WHITE),
        HAMLET("Hamlet", 5, BarColor.GREEN, ChatColor.GREEN),
        TOWN("Town", 12, BarColor.BLUE, ChatColor.BLUE),
        CITY("City", 25, BarColor.PURPLE, ChatColor.DARK_PURPLE);

        private final String name;
        private final int minimumPopulation;
        private final BarColor barColor;
        private final ChatColor textColor;

        SettlementLevel(String name, int minimumPopulation, BarColor barColor, ChatColor textColor) {
            this.name = name;
            this.minimumPopulation = minimumPopulation;
            this.barColor = barColor;
            this.textColor = textColor;
        }

        private static SettlementLevel forPopulation(int population) {
            SettlementLevel level = OUTPOST;
            for (SettlementLevel candidate : values()) {
                if (population >= candidate.minimumPopulation) {
                    level = candidate;
                }
            }
            return level;
        }
    }

}
