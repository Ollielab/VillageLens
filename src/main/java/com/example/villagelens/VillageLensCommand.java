package com.example.villagelens;

import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

public class VillageLensCommand implements TabExecutor {
    private final VillageLensConfig config;
    private final Runnable refresh;

    public VillageLensCommand(VillageLensConfig config, Runnable refresh) {
        this.config = config;
        this.refresh = refresh;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(ChatColor.RED + "This command can only be run by a player.");
            return true;
        }

        if (args.length > 0) {
            if (args[0].equalsIgnoreCase("enable")) {
                config.setDisabled(player.getUniqueId(), false);
                player.sendMessage(ChatColor.GREEN + "VillageLens has been enabled for you.");
                refresh.run();
                return true;
            }

            if (args[0].equalsIgnoreCase("disable")) {
                config.setDisabled(player.getUniqueId(), true);
                player.sendMessage(ChatColor.YELLOW + "VillageLens has been disabled for you.");
                refresh.run();
                return true;
            }

            player.sendMessage(ChatColor.RED + "Usage: /villagelens [enable|disable]");
            return true;
        }

        player.sendMessage(ChatColor.AQUA + "VillageLens" + ChatColor.WHITE
                + " displays nearby village population, beds, and jobs on a boss bar.");
        if (config.isDisabled(player.getUniqueId())) {
            player.sendMessage(ChatColor.RED + "Status: disabled. "
                    + ChatColor.WHITE + "Use " + ChatColor.GREEN
                    + "/villagelens enable" + ChatColor.WHITE + " to turn it on.");
        } else {
            player.sendMessage(ChatColor.GREEN + "Status: enabled. "
                    + ChatColor.WHITE + "Use " + ChatColor.YELLOW
                    + "/villagelens disable" + ChatColor.WHITE + " to turn it off.");
            refresh.run();
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) {
            return List.of();
        }

        List<String> suggestions = new ArrayList<>();
        suggestions.add("enable");
        suggestions.add("disable");
        String input = args[0].toLowerCase();
        suggestions.removeIf(suggestion -> !suggestion.toLowerCase().startsWith(input));
        return suggestions;
    }
}
