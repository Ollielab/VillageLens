package com.example.villagelens;

import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class VillageBossBarManager {

    private final JavaPlugin plugin;
    private final Map<UUID, BossBar> bossBars = new HashMap<>();
    private final Map<UUID, String> titles = new HashMap<>();
    private final Set<UUID> fadingPlayers = new HashSet<>();
    private final BossBarAnimator animator;

    public VillageBossBarManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.animator = new BossBarAnimator(plugin);
    }

    public void show(Player player, VillageStats stats) {
        BossBar bossBar = bossBars.computeIfAbsent(player.getUniqueId(),
            id -> plugin.getServer().createBossBar("", BarColor.WHITE, BarStyle.SEGMENTED_12));
        UUID playerId = player.getUniqueId();
        fadingPlayers.remove(playerId);
        animator.cancel(playerId);
        boolean entering = !bossBar.getPlayers().contains(player);
        double targetProgress = stats.validBeds() == 0
                ? 0.0
                : Math.min(1.0, stats.totalVillagers() / (double) stats.validBeds());
        SettlementLevel level = SettlementLevel.forPopulation(stats.totalVillagers());
        bossBar.setColor(level.barColor);
        String title = ChatColor.WHITE.toString() + stats.distanceFromPlayer() + "m"
                + " | " + level.textColor + level.name
                + ChatColor.WHITE + " | Pop: " + stats.totalVillagers() + "/" + stats.validBeds()
                + " | Jobs: " + stats.employed()
                + " | Golems: " + stats.ironGolems();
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

        animator.fadeOut(playerId, bossBar, () -> remove(player));
    }

    public void remove(Player player) {
        UUID playerId = player.getUniqueId();
        BossBar bossBar = bossBars.remove(playerId);
        titles.remove(playerId);
        fadingPlayers.remove(playerId);
        animator.cancel(playerId);
        if (bossBar != null) {
            bossBar.removeAll();
        }
    }

    public void removeAll() {
        for (BossBar bossBar : bossBars.values()) {
            bossBar.removeAll();
        }
        animator.cancelAll();
        bossBars.clear();
        titles.clear();
        fadingPlayers.clear();
    }

    private void animateProgress(UUID playerId, BossBar bossBar, double targetProgress) {
        animator.animateProgress(playerId, bossBar, targetProgress, 20);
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
