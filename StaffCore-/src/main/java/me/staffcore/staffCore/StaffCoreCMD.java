package me.staffcore.staffCore;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;

public class StaffCoreCMD implements CommandExecutor, TabCompleter {

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        int page = 1;
        if (args.length >= 1) {
            try {
                page = Integer.parseInt(args[0]);
            } catch (NumberFormatException ignored) {
                sender.sendMessage(ChatColor.RED + "Usage: /staffcore <1|2>");
                return true;
            }
        }

        if (page < 1 || page > 2) {
            sender.sendMessage(ChatColor.RED + "Usage: /staffcore <1|2>");
            return true;
        }

        sender.sendMessage(ChatColor.DARK_BLUE + "===== " + ChatColor.AQUA + "StaffCore " + ChatColor.DARK_BLUE + "=====");

        if (page == 1) {
            sender.sendMessage(ChatColor.DARK_AQUA + "/punish " + ChatColor.RED + "<player> " + ChatColor.GRAY + "- Opens punish GUI");
            sender.sendMessage(ChatColor.DARK_AQUA + "/warn " + ChatColor.RED + "<player> <reason> " + ChatColor.GRAY + "- Warns a player");
            sender.sendMessage(ChatColor.DARK_AQUA + "/warn-list " + ChatColor.GRAY + "- Shows all warns");
            sender.sendMessage(ChatColor.DARK_AQUA + "/warn-check " + ChatColor.RED + "<player> " + ChatColor.GRAY + "- Shows player's warn");
            sender.sendMessage(ChatColor.DARK_AQUA + "/unwarn " + ChatColor.RED + "<player> " + ChatColor.GRAY + "- Removes active warn");
            sender.sendMessage(ChatColor.DARK_AQUA + "/unmute " + ChatColor.RED + "<player> " + ChatColor.GRAY + "- Removes mute from a player");
            sender.sendMessage(ChatColor.DARK_AQUA + "/unban " + ChatColor.RED + "<player> " + ChatColor.GRAY + "- Removes ban from a player");
            sender.sendMessage(ChatColor.DARK_AQUA + "/unban-ip " + ChatColor.RED + "<player | ip> " + ChatColor.GRAY + "- Removes IP ban");
            sender.sendMessage(ChatColor.DARK_AQUA + "/freeze " + ChatColor.RED + "<player> " + ChatColor.GRAY + "- Freezes a player");
            sender.sendMessage(ChatColor.DARK_AQUA + "/unfreeze " + ChatColor.RED + "<player> " + ChatColor.GRAY + "- Unfreezes a player");
            sender.sendMessage(ChatColor.DARK_BLUE + "===== " + ChatColor.AQUA + "1 of 2 " + ChatColor.DARK_BLUE + "=====");
            return true;
        }

        sender.sendMessage(ChatColor.DARK_AQUA + "/invlock " + ChatColor.RED + "<player> " + ChatColor.GRAY + "- Locks or unlocks inventory");
        sender.sendMessage(ChatColor.DARK_AQUA + "/invsee " + ChatColor.RED + "<player> " + ChatColor.GRAY + "- Opens player's inventory");
        sender.sendMessage(ChatColor.DARK_AQUA + "/endersee " + ChatColor.RED + "<player> " + ChatColor.GRAY + "- Opens player's Ender Chest");
        sender.sendMessage(ChatColor.DARK_AQUA + "/tp " + ChatColor.RED + "<player> " + ChatColor.GRAY + "- Teleports you to a player");
        sender.sendMessage(ChatColor.DARK_AQUA + "/tphere " + ChatColor.RED + "<player> " + ChatColor.GRAY + "- Teleports a player to you");
        sender.sendMessage(ChatColor.DARK_AQUA + "/staffmode " + ChatColor.GRAY + "- Toggles staff mode");
        sender.sendMessage(ChatColor.DARK_AQUA + "/vanish " + ChatColor.GRAY + "- Toggles vanish");
        sender.sendMessage(ChatColor.DARK_BLUE + "===== " + ChatColor.AQUA + "2 of 2 " + ChatColor.DARK_BLUE + "=====");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) {
            return Collections.emptyList();
        }

        List<String> pages = new ArrayList<>();
        if ("1".startsWith(args[0])) {
            pages.add("1");
        }
        if ("2".startsWith(args[0])) {
            pages.add("2");
        }
        return pages;
    }
}
