package me.staffcore.staffCore;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class StaffCoreTP implements CommandExecutor {

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
                sender.sendMessage(StaffCoreMessage.of("Only players can use this command."));
            return true;
        }

        if (args.length != 1) {
            sender.sendMessage(StaffCoreMessage.of("Correct usage: /" + label + " <player>"));
            return true;
        }

        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            sender.sendMessage(StaffCoreMessage.of("Unable to find " + StaffCoreMessage.player(args[0])));
            return true;
        }

        if (command.getName().equalsIgnoreCase("tp")) {
            player.teleport(target.getLocation());
            player.sendMessage(StaffCoreMessage.of("Teleported to " + StaffCoreMessage.player(target.getName())));
            return true;
        }

        target.teleport(player.getLocation());
        player.sendMessage(StaffCoreMessage.of("Teleported " + StaffCoreMessage.player(target.getName()) + " to you."));
        target.sendMessage(StaffCoreMessage.of("You were teleported to " + StaffCoreMessage.player(player.getName())));
        return true;
    }
}



