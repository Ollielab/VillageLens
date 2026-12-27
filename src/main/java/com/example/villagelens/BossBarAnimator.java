package com.example.villagelens;

import org.bukkit.boss.BossBar;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class BossBarAnimator {
    private final JavaPlugin plugin;
    private final Map<UUID, BukkitRunnable> animations = new HashMap<>();

    public BossBarAnimator(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void animateProgress(UUID playerId, BossBar bossBar, double targetProgress, int ticks) {
        cancel(playerId);

        BukkitRunnable animation = new BukkitRunnable() {
            private int elapsedTicks;

            @Override
            public void run() {
                elapsedTicks++;
                bossBar.setProgress(targetProgress * Math.min(1.0, elapsedTicks / (double) ticks));
                if (elapsedTicks >= ticks) {
                    animations.remove(playerId);
                    cancel();
                }
            }
        };
        animations.put(playerId, animation);
        animation.runTaskTimer(plugin, 1L, 1L);
    }

    public void fadeOut(UUID playerId, BossBar bossBar, Runnable onComplete) {
        cancel(playerId);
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
                if (elapsedTicks >= 23) {
                    animations.remove(playerId);
                    onComplete.run();
                    cancel();
                }
            }
        };
        animations.put(playerId, animation);
        animation.runTaskTimer(plugin, 1L, 1L);
    }

    public BukkitRunnable replace(UUID playerId) {
        return cancel(playerId);
    }

    public BukkitRunnable cancel(UUID playerId) {
        BukkitRunnable animation = animations.remove(playerId);
        if (animation != null) {
            animation.cancel();
        }
        return animation;
    }

    public void cancelAll() {
        for (BukkitRunnable animation : animations.values()) {
            animation.cancel();
        }
        animations.clear();
    }
}
