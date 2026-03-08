package me.staffcore.staffCore;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public class StaffCoreWarn implements CommandExecutor {
    private static final long WARN_DURATION_MILLIS = TimeUnit.HOURS.toMillis(6);
    private static final String DATA_FILE_NAME = "warn-data.yml";

    private final JavaPlugin plugin;
    private final File dataFile;
    private final Map<UUID, ActiveWarn> activeWarns = new HashMap<>();

    public StaffCoreWarn(JavaPlugin plugin) {
        this.plugin = plugin;
        this.dataFile = new File(plugin.getDataFolder(), DATA_FILE_NAME);
        loadData();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String commandName = command.getName().toLowerCase();
        if ("warn-list".equals(commandName)) {
            return handleWarnList(sender);
        }
        if ("warn-check".equals(commandName)) {
            return handleWarnCheck(sender, label, args);
        }
        if ("unwarn".equals(commandName)) {
            return handleUnwarn(sender, label, args);
        }
        return handleWarn(sender, label, args);
    }

    public void saveData() {
        cleanupExpiredWarns();

        YamlConfiguration cfg = new YamlConfiguration();
        for (Map.Entry<UUID, ActiveWarn> entry : activeWarns.entrySet()) {
            UUID uuid = entry.getKey();
            ActiveWarn warn = entry.getValue();
            String path = "warns." + uuid;
            cfg.set(path + ".name", warn.playerName);
            cfg.set(path + ".reason", warn.reason);
            cfg.set(path + ".staff", warn.staffName);
            cfg.set(path + ".expiresAt", warn.expiresAt);
        }

        try {
            if (!plugin.getDataFolder().exists()) {
                plugin.getDataFolder().mkdirs();
            }
            cfg.save(dataFile);
        } catch (IOException ex) {
            plugin.getLogger().warning("Failed to save warn data: " + ex.getMessage());
        }
    }

    private boolean handleWarn(CommandSender sender, String label, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(scMessage("Correct usage: /" + label + " <player> <reason>"));
            return true;
        }

        OfflinePlayer target = Bukkit.getOfflinePlayer(args[0]);
        if (!target.hasPlayedBefore() && !target.isOnline()) {
            sender.sendMessage(scMessage("Unable to find " + scPlayer(args[0])));
            return true;
        }
        if (target.isOp()) {
            sender.sendMessage(scMessage("You cannot warn an operator."));
            return true;
        }

        UUID targetUuid = target.getUniqueId();
        String targetName = target.getName() != null ? target.getName() : args[0];
        cleanupExpiredWarns();
        ActiveWarn existingWarn = activeWarns.get(targetUuid);
        if (existingWarn != null) {
            long remaining = existingWarn.expiresAt - System.currentTimeMillis();
            sender.sendMessage(scMessage(scPlayer(targetName) + " already has an active warn (" + formatDuration(remaining) + " left)."));
            return true;
        }

        String reason = String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length));
        String staffName = sender.getName();
        long expiresAt = System.currentTimeMillis() + WARN_DURATION_MILLIS;

        activeWarns.put(targetUuid, new ActiveWarn(targetName, reason, staffName, expiresAt));
        saveData();

        if (target.isOnline() && target.getPlayer() != null) {
            target.getPlayer().sendMessage(scMessage("Warning from staff: " + scReason(reason)));
            target.getPlayer().sendMessage(scMessage("This warn expires in 6 hours."));
        }
        sender.sendMessage(scMessage("Warned " + scPlayer(targetName) + " for 6 hours. Reason: " + scReason(reason)));
        Bukkit.broadcastMessage(scMessage(scPlayer(targetName) + " was warned by " + scPlayer(staffName) + " for 6 hours. Reason: " + scReason(reason)));
        return true;
    }

    private boolean handleWarnList(CommandSender sender) {
        cleanupExpiredWarns();
        saveData();
        if (activeWarns.isEmpty()) {
            sender.sendMessage(scMessage("No active warns."));
            return true;
        }

        sender.sendMessage(scMessage("Active warns:"));
        for (ActiveWarn warn : activeWarns.values()) {
            long remaining = warn.expiresAt - System.currentTimeMillis();
            sender.sendMessage(
                    scMessage(
                            "Player: " + scPlayer(warn.playerName)
                                    + " | by: " + warn.staffName
                                    + " | time left: " + formatDuration(remaining)
                                    + " | reason: " + scReason(warn.reason)
                    )
            );
        }
        return true;
    }

    private boolean handleWarnCheck(CommandSender sender, String label, String[] args) {
        if (args.length != 1) {
            sender.sendMessage(scMessage("Correct usage: /" + label + " <player>"));
            return true;
        }

        cleanupExpiredWarns();
        saveData();

        String input = args[0];
        UUID targetUuid = null;
        ActiveWarn warn = null;
        String resolvedName = input;

        Player online = Bukkit.getPlayerExact(input);
        if (online != null) {
            targetUuid = online.getUniqueId();
            resolvedName = online.getName();
            warn = activeWarns.get(targetUuid);
        } else {
            for (Map.Entry<UUID, ActiveWarn> entry : activeWarns.entrySet()) {
                if (entry.getValue().playerName.equalsIgnoreCase(input)) {
                    targetUuid = entry.getKey();
                    warn = entry.getValue();
                    resolvedName = warn.playerName;
                    break;
                }
            }
        }

        if (targetUuid == null || warn == null) {
            sender.sendMessage(scMessage(scPlayer(resolvedName) + " has no active warn."));
            return true;
        }

        long remaining = warn.expiresAt - System.currentTimeMillis();
        sender.sendMessage(scMessage("Warn check:"));
        sender.sendMessage(scMessage("Player: " + scPlayer(warn.playerName)));
        sender.sendMessage(scMessage("By: " + warn.staffName));
        sender.sendMessage(scMessage("Reason: " + scReason(warn.reason)));
        sender.sendMessage(scMessage("Time left: " + formatDuration(remaining)));
        return true;
    }

    private boolean handleUnwarn(CommandSender sender, String label, String[] args) {
        if (args.length != 1) {
            sender.sendMessage(scMessage("Correct usage: /" + label + " <player>"));
            return true;
        }

        cleanupExpiredWarns();
        String input = args[0];
        UUID targetUuid = null;
        String resolvedName = input;

        Player online = Bukkit.getPlayerExact(input);
        if (online != null) {
            targetUuid = online.getUniqueId();
            resolvedName = online.getName();
        } else {
            for (Map.Entry<UUID, ActiveWarn> entry : activeWarns.entrySet()) {
                if (entry.getValue().playerName.equalsIgnoreCase(input)) {
                    targetUuid = entry.getKey();
                    resolvedName = entry.getValue().playerName;
                    break;
                }
            }
        }

        if (targetUuid == null || !activeWarns.containsKey(targetUuid)) {
            sender.sendMessage(scMessage(scPlayer(resolvedName) + " has no active warn."));
            return true;
        }

        activeWarns.remove(targetUuid);
        saveData();

        sender.sendMessage(scMessage("Removed active warn from " + scPlayer(resolvedName)));
        Player targetOnline = Bukkit.getPlayer(targetUuid);
        if (targetOnline != null) {
            targetOnline.sendMessage(scMessage("Your active warn has been removed by staff."));
        }
        return true;
    }

    private void cleanupExpiredWarns() {
        long now = System.currentTimeMillis();
        activeWarns.entrySet().removeIf(entry -> entry.getValue().expiresAt <= now);
    }

    private void loadData() {
        if (!dataFile.exists()) {
            return;
        }

        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(dataFile);
        ConfigurationSection warnsSection = cfg.getConfigurationSection("warns");
        if (warnsSection == null) {
            return;
        }

        long now = System.currentTimeMillis();
        for (String uuidKey : warnsSection.getKeys(false)) {
            UUID uuid;
            try {
                uuid = UUID.fromString(uuidKey);
            } catch (IllegalArgumentException ignored) {
                continue;
            }

            String path = "warns." + uuidKey;
            String name = cfg.getString(path + ".name", "");
            String reason = cfg.getString(path + ".reason", "");
            String staff = cfg.getString(path + ".staff", "Unknown");
            long expiresAt = cfg.getLong(path + ".expiresAt", 0L);
            if (expiresAt <= now) {
                continue;
            }

            activeWarns.put(uuid, new ActiveWarn(name, reason, staff, expiresAt));
        }
    }

    private String formatDuration(long millis) {
        long totalSeconds = Math.max(0L, millis / 1000L);
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        return hours + "h " + minutes + "m";
    }

    private String scMessage(String message) {
        return ChatColor.DARK_GRAY + "[" + ChatColor.AQUA + "StaffCore" + ChatColor.DARK_GRAY + "] " + ChatColor.GRAY + message;
    }

    private String scPlayer(String name) {
        return ChatColor.RED + name + ChatColor.GRAY;
    }

    private String scReason(String reason) {
        return ChatColor.RED + reason + ChatColor.GRAY;
    }

    private static final class ActiveWarn {
        private final String playerName;
        private final String reason;
        private final String staffName;
        private final long expiresAt;

        private ActiveWarn(String playerName, String reason, String staffName, long expiresAt) {
            this.playerName = playerName;
            this.reason = reason;
            this.staffName = staffName;
            this.expiresAt = expiresAt;
        }
    }
}



