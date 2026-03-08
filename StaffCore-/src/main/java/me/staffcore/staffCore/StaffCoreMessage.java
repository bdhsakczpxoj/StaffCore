package me.staffcore.staffCore;

import org.bukkit.ChatColor;

public final class StaffCoreMessage {
    private static final String PREFIX = ChatColor.DARK_GRAY + "[" + ChatColor.AQUA + "StaffCore" + ChatColor.DARK_GRAY + "] " + ChatColor.GRAY;

    private StaffCoreMessage() {
    }

    public static String of(String message) {
        return PREFIX + message;
    }

    public static String player(String name) {
        return ChatColor.RED + name + ChatColor.GRAY;
    }
}
