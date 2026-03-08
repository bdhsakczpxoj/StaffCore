package me.staffcore.staffCore;

import java.io.File;
import java.io.IOException;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

public class StaffCoreVanish implements CommandExecutor, Listener {
    private static final String PERMISSION = "staffcore.vanish";
    private static final String DATA_FILE_NAME = "vanish-data.yml";

    private final JavaPlugin plugin;
    private final File dataFile;
    private final Set<UUID> vanishedPlayers = ConcurrentHashMap.newKeySet();

    public StaffCoreVanish(JavaPlugin plugin) {
        this.plugin = plugin;
        this.dataFile = new File(plugin.getDataFolder(), DATA_FILE_NAME);
        loadData();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(StaffCoreMessage.of("Only players can use this command."));
            return true;
        }

        if (!player.hasPermission(PERMISSION)) {
            player.sendMessage(StaffCoreMessage.of("You do not have permission to use this command."));
            return true;
        }

        if (isVanished(player)) {
            disableVanish(player, true);
        } else {
            enableVanish(player, true);
        }
        return true;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player joined = event.getPlayer();

        for (UUID vanishedId : vanishedPlayers) {
            Player vanished = Bukkit.getPlayer(vanishedId);
            if (vanished != null && vanished.isOnline()) {
                joined.hidePlayer(plugin, vanished);
            }
        }

        if (isVanished(joined)) {
            for (Player other : Bukkit.getOnlinePlayers()) {
                if (!other.getUniqueId().equals(joined.getUniqueId())) {
                    other.hidePlayer(plugin, joined);
                }
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        saveData();
    }

    public void clearAllVanish() {
        for (UUID vanishedId : vanishedPlayers) {
            Player vanished = Bukkit.getPlayer(vanishedId);
            if (vanished != null && vanished.isOnline()) {
                disableVanish(vanished, false);
            }
        }
        vanishedPlayers.clear();
    }

    private void enableVanish(Player player, boolean notify) {
        vanishedPlayers.add(player.getUniqueId());
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (!other.getUniqueId().equals(player.getUniqueId())) {
                other.hidePlayer(plugin, player);
            }
        }
        saveData();
        if (notify) {
            player.sendMessage(StaffCoreMessage.of("Vanish enabled."));
        }
    }

    private void disableVanish(Player player, boolean notify) {
        vanishedPlayers.remove(player.getUniqueId());
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (!other.getUniqueId().equals(player.getUniqueId())) {
                other.showPlayer(plugin, player);
            }
        }
        saveData();
        if (notify) {
            player.sendMessage(StaffCoreMessage.of("Vanish disabled."));
        }
    }

    public boolean isVanished(Player player) {
        return vanishedPlayers.contains(player.getUniqueId());
    }

    public void saveData() {
        YamlConfiguration cfg = new YamlConfiguration();
        int index = 0;
        for (UUID uuid : vanishedPlayers) {
            cfg.set("vanished." + index, uuid.toString());
            index++;
        }

        try {
            if (!plugin.getDataFolder().exists()) {
                plugin.getDataFolder().mkdirs();
            }
            cfg.save(dataFile);
        } catch (IOException ex) {
            plugin.getLogger().warning("Failed to save vanish data: " + ex.getMessage());
        }
    }

    private void loadData() {
        if (!dataFile.exists()) {
            return;
        }

        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(dataFile);
        ConfigurationSection section = cfg.getConfigurationSection("vanished");
        if (section == null) {
            return;
        }

        for (String key : section.getKeys(false)) {
            String value = cfg.getString("vanished." + key);
            if (value == null || value.isBlank()) {
                continue;
            }
            try {
                vanishedPlayers.add(UUID.fromString(value));
            } catch (IllegalArgumentException ignored) {
                // Ignore invalid UUID entries.
            }
        }
    }
}



