package com.example.villagelens;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class VillageBorderManager {
    private final JavaPlugin plugin;
    private final VillageLensConfig config;
    private final Map<UUID, BukkitRunnable> tasks = new HashMap<>();

    public VillageBorderManager(JavaPlugin plugin, VillageLensConfig config) {
        this.plugin = plugin;
        this.config = config;
    }

    public void show(Player player, Location center, double radius) {
        UUID playerId = player.getUniqueId();
        cancel(playerId);

        World world = center.getWorld();
        if (world == null) {
            return;
        }

        final int durationTicks = config.villageBorderDurationSeconds() * 20;
        final double airHeight = config.villageBorderAirHeight();
        Particle.DustOptions gold = new Particle.DustOptions(
                org.bukkit.Color.fromRGB(255, 180, 45), 1.8F);

        BukkitRunnable borderTask = new BukkitRunnable() {
            private int elapsedTicks;

            @Override
            public void run() {
                if (!player.isOnline()
                        || player.getWorld() != world
                        || config.isDisabled(playerId)) {
                    cancel();
                    tasks.remove(playerId, this);
                    return;
                }

                elapsedTicks += 5;
                if (elapsedTicks >= durationTicks) {
                    cancel();
                    tasks.remove(playerId, this);
                    return;
                }

                int points = Math.max(48, (int) Math.ceil(2.0 * Math.PI * radius / 1.25));
                for (int index = 0; index < points; index++) {
                    double angle = 2.0 * Math.PI * index / points;
                    double x = center.getX() + radius * Math.cos(angle);
                    double z = center.getZ() + radius * Math.sin(angle);
                    int groundY = world.getHighestBlockYAt(
                            (int) Math.floor(x), (int) Math.floor(z));

                    player.spawnParticle(Particle.REDSTONE,
                            new Location(world, x, groundY + 1.15, z),
                            3, 0.10, 0.10, 0.10, 0.0, gold);
                    player.spawnParticle(Particle.END_ROD,
                            new Location(world, x, groundY + airHeight, z),
                            2, 0.05, 0.05, 0.05, 0.0);
                }
            }
        };
        tasks.put(playerId, borderTask);
        borderTask.runTaskTimer(plugin, 0L, 5L);
    }

    public void cancel(UUID playerId) {
        BukkitRunnable borderTask = tasks.remove(playerId);
        if (borderTask != null) {
            borderTask.cancel();
        }
    }

    public void clear() {
        for (BukkitRunnable borderTask : tasks.values()) {
            borderTask.cancel();
        }
        tasks.clear();
    }
}
