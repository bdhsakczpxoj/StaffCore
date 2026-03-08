package me.staffcore.staffCore;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;

public class StaffCoreFreeze implements CommandExecutor, Listener {
    private final Set<UUID> frozenPlayers = new HashSet<>();

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length != 1) {
            sender.sendMessage(StaffCoreMessage.of("Correct usage: /" + label + " <player>"));
            return true;
        }

        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            sender.sendMessage(StaffCoreMessage.of("Unable to find " + StaffCoreMessage.player(args[0])));
            return true;
        }
        if (target.isOp()) {
            sender.sendMessage(StaffCoreMessage.of("You cannot freeze an operator."));
            return true;
        }

        if (command.getName().equalsIgnoreCase("freeze")) {
            boolean frozen = freezePlayer(target);
            if (frozen) {
                sender.sendMessage(StaffCoreMessage.of("Frozen player: " + StaffCoreMessage.player(target.getName())));
            } else {
                sender.sendMessage(StaffCoreMessage.of("Player " + StaffCoreMessage.player(target.getName()) + " is already frozen."));
            }
            return true;
        }

        boolean unfrozen = unfreezePlayer(target);
        if (unfrozen) {
            sender.sendMessage(StaffCoreMessage.of("Unfrozen player: " + StaffCoreMessage.player(target.getName())));
        } else {
            sender.sendMessage(StaffCoreMessage.of("Player " + StaffCoreMessage.player(target.getName()) + " is not frozen."));
        }
        return true;
    }

    @EventHandler
    public void onPlayerMove(PlayerMoveEvent event) {
        if (!frozenPlayers.contains(event.getPlayer().getUniqueId())) {
            return;
        }

        if (event.getFrom().getBlockX() == event.getTo().getBlockX()
                && event.getFrom().getBlockY() == event.getTo().getBlockY()
                && event.getFrom().getBlockZ() == event.getTo().getBlockZ()) {
            return;
        }

        event.setTo(event.getFrom());
    }

    public boolean isFrozen(Player player) {
        return frozenPlayers.contains(player.getUniqueId());
    }

    public boolean freezePlayer(Player target) {
        boolean added = frozenPlayers.add(target.getUniqueId());
        if (added) {
            target.sendMessage(StaffCoreMessage.of("You have been frozen."));
        }
        return added;
    }

    public boolean unfreezePlayer(Player target) {
        boolean removed = frozenPlayers.remove(target.getUniqueId());
        if (removed) {
            target.sendMessage(StaffCoreMessage.of("You have been unfrozen."));
        }
        return removed;
    }

    public boolean toggleFreeze(Player target) {
        if (isFrozen(target)) {
            unfreezePlayer(target);
            return false;
        }
        freezePlayer(target);
        return true;
    }
}



