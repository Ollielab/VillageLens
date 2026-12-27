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
import java.util.Map;
import java.util.UUID;

public class VillageBossBarManager {

    private final JavaPlugin plugin;
    private final VillageLensConfig config;
    private final Map<UUID, PlayerState> players = new HashMap<>();

    private record PlayerState(
            BossBar bossBar,
            String title,
            int detailPage,
            long detailPageEnd,
            boolean fading,
            BukkitRunnable animation
    ) {
        PlayerState withAnimation(BukkitRunnable animation) {
            return new PlayerState(bossBar, title, detailPage, detailPageEnd, fading, animation);
        }

        PlayerState withTitle(String title) {
            return new PlayerState(bossBar, title, detailPage, detailPageEnd, fading, animation);
        }

        PlayerState withDetail(int detailPage, long detailPageEnd) {
            return new PlayerState(bossBar, title, detailPage, detailPageEnd, fading, animation);
        }

        PlayerState withFading(boolean fading) {
            return new PlayerState(bossBar, title, detailPage, detailPageEnd, fading, animation);
        }
    }

    public VillageBossBarManager(JavaPlugin plugin, VillageLensConfig config) {
        this.plugin = plugin;
        this.config = config;
    }

    public void show(Player player, VillageStats stats) {
        UUID playerId = player.getUniqueId();
        PlayerState state = players.computeIfAbsent(playerId,
            id -> new PlayerState(
                    plugin.getServer().createBossBar("", BarColor.WHITE, BarStyle.SEGMENTED_12),
                    null, 0, 0L, false, null));
        state = state.withFading(false);
        state = cancelAnimation(playerId, state);
        BossBar bossBar = state.bossBar();
        boolean entering = !bossBar.getPlayers().contains(player);
        double targetProgress = stats.validBeds() == 0
                ? 0.0
                : Math.min(1.0, stats.totalVillagers() / (double) stats.validBeds());
        SettlementLevel level = SettlementLevel.forPopulation(stats.totalVillagers());
        bossBar.setColor(level.barColor);
        long rotationMillis = config.bossBarDetailRotationSeconds() * 1000L;
        String detail = nextDetail(playerId, stats, rotationMillis);
        state = players.getOrDefault(playerId, state);
        String title = ChatColor.WHITE.toString() + level.textColor + level.name
                + ChatColor.WHITE + " | Pop: " + stats.totalVillagers() + "/" + stats.validBeds()
                + " | " + detail;
        if (!title.equals(state.title())) {
            state = state.withTitle(title);
            bossBar.setTitle(title);
        }

        players.put(playerId, state);
        if (entering) {
            bossBar.setProgress(0.0);
            bossBar.addPlayer(player);
            playVillageEnterNoise(player);
            animateProgress(playerId, bossBar, targetProgress);
        } else {
            bossBar.setProgress(targetProgress);
        }
    }

    public void fadeOut(Player player) {
        UUID playerId = player.getUniqueId();
        PlayerState state = players.get(playerId);
        if (state == null || !state.bossBar().getPlayers().contains(player)) {
            remove(player);
            return;
        }
        if (state.fading()) {
            return;
        }

        state = state.withFading(true);
        players.put(playerId, state);
        fadeOutAnimation(playerId, state.bossBar(), () -> remove(player));
    }

    public void remove(Player player) {
        UUID playerId = player.getUniqueId();
        PlayerState state = players.remove(playerId);
        if (state != null) {
            cancelAnimation(playerId, state);
            state.bossBar().removeAll();
        }
    }

    public void removeAll() {
        for (Map.Entry<UUID, PlayerState> entry : players.entrySet()) {
            cancelAnimation(entry.getKey(), entry.getValue());
            entry.getValue().bossBar().removeAll();
        }
        players.clear();
    }

    private String nextDetail(UUID playerId, VillageStats stats, long rotationMillis) {
        long now = System.currentTimeMillis();
        PlayerState state = players.get(playerId);
        long pageEnd = state == null ? 0L : state.detailPageEnd();
        int detailPage = state == null ? 0 : state.detailPage();

        if (pageEnd == 0L) {
            detailPage = 0;
            if (state != null) {
                state = state.withDetail(detailPage, now + rotationMillis);
                players.put(playerId, state);
            }
        } else if (now >= pageEnd) {
            detailPage = (detailPage + 1) % 3;
            if (state != null) {
                state = state.withDetail(detailPage, now + rotationMillis);
                players.put(playerId, state);
            }
        }

        return switch (detailPage) {
            case 0 -> "Growth: " + growthLabel(stats.growthState());
            case 1 -> "Jobs: " + stats.employed();
            default -> "Golems: " + stats.ironGolems();
        };
    }

    private String growthLabel(VillageStats.GrowthState state) {
        return switch (state) {
            case GROWING -> "Growing";
            case BREEDING -> "Breeding";
            case NEEDING_FOOD -> "Needing Food";
            case AT_CAPACITY -> "Capacity";
        };
    }

    private void animateProgress(UUID playerId, BossBar bossBar, double targetProgress) {
        PlayerState state = cancelAnimation(playerId, players.get(playerId));

        BukkitRunnable animation = new BukkitRunnable() {
            private int elapsedTicks;

            @Override
            public void run() {
                elapsedTicks++;
                bossBar.setProgress(targetProgress * Math.min(1.0, elapsedTicks / 20.0));
                if (elapsedTicks >= 20) {
                    PlayerState current = players.get(playerId);
                    if (current != null) {
                        players.put(playerId, current.withAnimation(null));
                    }
                    cancel();
                }
            }
        };
        players.put(playerId, state.withAnimation(animation));
        animation.runTaskTimer(plugin, 1L, 1L);
    }

    private void fadeOutAnimation(UUID playerId, BossBar bossBar, Runnable onComplete) {
        PlayerState state = cancelAnimation(playerId, players.get(playerId));
        double startingProgress = bossBar.getProgress();
        if (startingProgress <= 0.0) {
            onComplete.run();
            return;
        }

        BukkitRunnable animation = new BukkitRunnable() {
            private int elapsedTicks;

            @Override
            public void run() {
                elapsedTicks++;
                bossBar.setProgress(startingProgress
                        * (1.0 - Math.min(1.0, elapsedTicks / 20.0)));
                if (elapsedTicks >= 20) {
                    onComplete.run();
                    cancel();
                }
            }
        };
        players.put(playerId, state.withAnimation(animation));
        animation.runTaskTimer(plugin, 1L, 1L);
    }

    private PlayerState cancelAnimation(UUID playerId, PlayerState state) {
        if (state == null) {
            return null;
        }
        if (state.animation() != null) {
            state.animation().cancel();
        }
        state = state.withAnimation(null);
        players.put(playerId, state);
        return state;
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
