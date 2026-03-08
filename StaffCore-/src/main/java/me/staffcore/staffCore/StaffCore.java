package me.staffcore.staffCore;

import java.util.Objects;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class StaffCore extends JavaPlugin {
    private StaffCorePunish staffCorePunish;
    private StaffCoreWarn staffCoreWarn;
    private StaffModeCMD staffModeCMD;
    private StaffCoreFreeze staffCoreFreeze;
    private StaffCoreVanish staffCoreVanish;
    private StaffCoreInventory staffCoreInventory;
    private int actionBarTaskId = -1;

    @Override
    public void onEnable() {
        StaffCoreCMD staffCoreCMD = new StaffCoreCMD();
        Objects.requireNonNull(getCommand("staffcore")).setExecutor(staffCoreCMD);
        Objects.requireNonNull(getCommand("staffcore")).setTabCompleter(staffCoreCMD);

        staffCorePunish = new StaffCorePunish(this);
        Objects.requireNonNull(getCommand("punish")).setExecutor(staffCorePunish);
        Objects.requireNonNull(getCommand("unmute")).setExecutor(staffCorePunish);
        Objects.requireNonNull(getCommand("unban")).setExecutor(staffCorePunish);
        Objects.requireNonNull(getCommand("unban-ip")).setExecutor(staffCorePunish);
        getServer().getPluginManager().registerEvents(staffCorePunish, this);

        staffCoreWarn = new StaffCoreWarn(this);
        Objects.requireNonNull(getCommand("warn")).setExecutor(staffCoreWarn);
        Objects.requireNonNull(getCommand("warn-list")).setExecutor(staffCoreWarn);
        Objects.requireNonNull(getCommand("warn-check")).setExecutor(staffCoreWarn);
        Objects.requireNonNull(getCommand("unwarn")).setExecutor(staffCoreWarn);

        staffCoreFreeze = new StaffCoreFreeze();
        Objects.requireNonNull(getCommand("freeze")).setExecutor(staffCoreFreeze);
        Objects.requireNonNull(getCommand("unfreeze")).setExecutor(staffCoreFreeze);
        getServer().getPluginManager().registerEvents(staffCoreFreeze, this);

        staffCoreInventory = new StaffCoreInventory(this);
        Objects.requireNonNull(getCommand("invlock")).setExecutor(staffCoreInventory);
        Objects.requireNonNull(getCommand("invsee")).setExecutor(staffCoreInventory);
        Objects.requireNonNull(getCommand("endersee")).setExecutor(staffCoreInventory);
        getServer().getPluginManager().registerEvents(staffCoreInventory, this);

        StaffCoreTP staffCoreTP = new StaffCoreTP();
        Objects.requireNonNull(getCommand("tp")).setExecutor(staffCoreTP);
        Objects.requireNonNull(getCommand("tphere")).setExecutor(staffCoreTP);

        staffModeCMD = new StaffModeCMD(this, staffCorePunish, staffCoreFreeze, staffCoreInventory);
        Objects.requireNonNull(getCommand("staffmode")).setExecutor(staffModeCMD);
        getServer().getPluginManager().registerEvents(staffModeCMD, this);

        staffCoreVanish = new StaffCoreVanish(this);
        Objects.requireNonNull(getCommand("vanish")).setExecutor(staffCoreVanish);
        getServer().getPluginManager().registerEvents(staffCoreVanish, this);

        startModeActionBarTask();
    }

    @Override
    public void onDisable() {
        if (actionBarTaskId != -1) {
            getServer().getScheduler().cancelTask(actionBarTaskId);
            actionBarTaskId = -1;
        }
        if (staffModeCMD != null) {
            staffModeCMD.saveData();
        }
        if (staffCorePunish != null) {
            staffCorePunish.saveData();
        }
        if (staffCoreWarn != null) {
            staffCoreWarn.saveData();
        }
        if (staffCoreVanish != null) {
            staffCoreVanish.saveData();
        }
        if (staffCoreInventory != null) {
            staffCoreInventory.saveSnapshots();
        }
    }

    private void startModeActionBarTask() {
        actionBarTaskId = getServer().getScheduler().scheduleSyncRepeatingTask(this, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                boolean inStaffMode = staffModeCMD != null && staffModeCMD.isInStaffMode(player);
                boolean inVanish = staffCoreVanish != null && staffCoreVanish.isVanished(player);

                if (inStaffMode && inVanish) {
                    sendActionBar(player, ChatColor.GOLD + "" + ChatColor.BOLD + "ꜱᴛᴀꜰꜰ ᴍᴏᴅᴇ + ᴠᴀɴɪꜱʜ ᴀᴄᴛɪᴠᴀᴛᴇᴅ  " + ChatColor.GREEN + "✔");
                } else if (inStaffMode) {
                    sendActionBar(player, ChatColor.DARK_AQUA + "" + ChatColor.BOLD + "ꜱᴛᴀꜰꜰ ᴍᴏᴅᴇ ᴀᴄᴛɪᴠᴀᴛᴇᴅ  " + ChatColor.GREEN + "✔");
                } else if (inVanish) {
                    sendActionBar(player, ChatColor.AQUA + "" + ChatColor.BOLD + "ᴠᴀɴɪꜱʜ ᴀᴄᴛɪᴠᴀᴛᴇᴅ  " + ChatColor.GREEN + "✔");
                } else {
                    sendActionBar(player, "");
                }
            }
        }, 20L, 20L);
    }

    private void sendActionBar(Player player, String message) {
        try {
            // Works on modern Spigot/Paper APIs that expose Player#sendActionBar(String).
            player.getClass().getMethod("sendActionBar", String.class).invoke(player, message);
        } catch (ReflectiveOperationException ignored) {
            // Fallback for servers without action bar support through this API.
        }
    }
}
