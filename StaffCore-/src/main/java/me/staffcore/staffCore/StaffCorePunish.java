package me.staffcore.staffCore;

import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.bukkit.BanEntry;
import org.bukkit.BanList;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

public class StaffCorePunish implements CommandExecutor, Listener {
    private static final String MENU_MAIN = ChatColor.DARK_AQUA + "Punish GUI";
    private static final String DATA_FILE_NAME = "punish-data.yml";

    private static final List<PunishRule> RULES = buildRules();

    private final JavaPlugin plugin;
    private final File dataFile;

    private final Map<UUID, UUID> activeTarget = new HashMap<>();
    private final Map<UUID, String> activeTargetName = new HashMap<>();
    private final Map<UUID, Map<Integer, ActiveTierState>> activeTierStatesByTarget = new HashMap<>();

    private final Map<UUID, Long> mutedUntil = new HashMap<>();
    private final Map<UUID, String> muteReason = new HashMap<>();
    private final Map<UUID, String> mutedName = new HashMap<>();
    private final Map<String, UUID> ipBanOwners = new HashMap<>();

    public StaffCorePunish(JavaPlugin plugin) {
        this.plugin = plugin;
        this.dataFile = new File(plugin.getDataFolder(), DATA_FILE_NAME);
        loadData();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String name = command.getName().toLowerCase();
        if ("unmute".equals(name)) {
            return handleUnmuteCommand(sender, label, args);
        }
        if ("unban".equals(name)) {
            return handleUnbanCommand(sender, label, args);
        }
        if ("unban-ip".equals(name)) {
            return handleUnbanIpCommand(sender, label, args);
        }
        return handlePunishCommand(sender, label, args);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player staff)) {
            return;
        }

        if (!MENU_MAIN.equals(event.getView().getTitle())) {
            return;
        }

        event.setCancelled(true);
        ItemStack item = event.getCurrentItem();
        if (item == null || item.getType() == Material.AIR) {
            return;
        }

        int topSize = event.getView().getTopInventory().getSize();
        if (event.getRawSlot() < 0 || event.getRawSlot() >= topSize) {
            return;
        }

        int slot = event.getRawSlot();
        if (slot < 0 || slot >= RULES.size()) {
            return;
        }

        UUID targetUuid = activeTarget.get(staff.getUniqueId());
        if (targetUuid == null) {
            staff.closeInventory();
            staff.sendMessage(scMessage("Use /punish <player>."));
            return;
        }

        ActiveTierState activeState = getActiveTierState(targetUuid, slot);
        int tierIndex = activeState == null ? 0 : activeState.tierIndex;
        PunishRule rule = RULES.get(slot);

        PunishTier appliedTier = applyPunishment(staff, rule, tierIndex);
        if (appliedTier == null) {
            return;
        }

        int nextDisplayTier = Math.min(tierIndex + 1, 3);
        updateTierState(targetUuid, slot, nextDisplayTier, tierIndex, appliedTier);
        ActiveTierState refreshedState = getActiveTierState(targetUuid, slot);
        int displayTier = refreshedState == null ? 0 : refreshedState.tierIndex;
        event.getInventory().setItem(slot, createRuleItem(rule, displayTier));
        saveData();
    }

    @EventHandler
    public void onPlayerChat(AsyncPlayerChatEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        Long until = mutedUntil.get(uuid);
        if (until == null) {
            return;
        }

        if (until != -1L && System.currentTimeMillis() >= until) {
            mutedUntil.remove(uuid);
            muteReason.remove(uuid);
            mutedName.remove(uuid);
            saveData();
            return;
        }

        event.setCancelled(true);
        String reason = muteReason.getOrDefault(uuid, "No reason");
        if (until == -1L) {
            event.getPlayer().sendMessage(scMessage("You are permanently muted. Reason: " + scReason(reason)));
            return;
        }

        long remaining = until - System.currentTimeMillis();
        event.getPlayer().sendMessage(
                scMessage("You are muted for " + ChatColor.RED + formatDuration(remaining) + ChatColor.GRAY + ". Reason: " + scReason(reason))
        );
    }

    @EventHandler
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        String customBanMessage = resolveCustomBanMessage(event.getName(), event.getAddress() == null ? null : event.getAddress().getHostAddress());
        if (customBanMessage == null) {
            return;
        }

        event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, customBanMessage);
    }

    public void saveData() {
        YamlConfiguration cfg = new YamlConfiguration();

        for (Map.Entry<UUID, Map<Integer, ActiveTierState>> targetEntry : activeTierStatesByTarget.entrySet()) {
            String targetPath = "targets." + targetEntry.getKey();
            for (Map.Entry<Integer, ActiveTierState> ruleEntry : targetEntry.getValue().entrySet()) {
                ActiveTierState state = ruleEntry.getValue();
                String path = targetPath + "." + ruleEntry.getKey();
                cfg.set(path + ".tier", state.tierIndex);
                cfg.set(path + ".expiresAt", state.expiresAt);
                cfg.set(path + ".lastAppliedTier", state.lastAppliedTierIndex);
            }
        }

        for (Map.Entry<UUID, Long> entry : mutedUntil.entrySet()) {
            UUID uuid = entry.getKey();
            String path = "mutes." + uuid;
            cfg.set(path + ".until", entry.getValue());
            cfg.set(path + ".reason", muteReason.getOrDefault(uuid, ""));
            cfg.set(path + ".name", mutedName.getOrDefault(uuid, ""));
        }

        for (Map.Entry<String, UUID> entry : ipBanOwners.entrySet()) {
            cfg.set("ipBanOwners." + encodeIpKey(entry.getKey()), entry.getValue().toString());
        }

        try {
            if (!plugin.getDataFolder().exists()) {
                plugin.getDataFolder().mkdirs();
            }
            cfg.save(dataFile);
        } catch (IOException ex) {
            plugin.getLogger().warning("Failed to save punish data: " + ex.getMessage());
        }
    }

    private boolean handlePunishCommand(CommandSender sender, String label, String[] args) {
        if (!(sender instanceof Player staff)) {
            sender.sendMessage(scMessage("Only players can use this command."));
            return true;
        }

        if (args.length != 1) {
            staff.sendMessage(scMessage("Correct usage: /" + label + " <player>"));
            return true;
        }

        OfflinePlayer target = Bukkit.getOfflinePlayer(args[0]);
        if (!target.hasPlayedBefore() && !target.isOnline()) {
            staff.sendMessage(scMessage("Unable to find " + scPlayer(args[0])));
            return true;
        }
        if (target.isOp()) {
            staff.sendMessage(scMessage("You cannot punish an operator."));
            return true;
        }

        String targetName = target.getName() != null ? target.getName() : args[0];
        activeTarget.put(staff.getUniqueId(), target.getUniqueId());
        activeTargetName.put(staff.getUniqueId(), targetName);
        openCategoryMenu(staff, target.getUniqueId());
        return true;
    }

    private boolean handleUnmuteCommand(CommandSender sender, String label, String[] args) {
        if (args.length != 1) {
            sender.sendMessage(scMessage("Correct usage: /" + label + " <player>"));
            return true;
        }

        String input = args[0];
        Player online = Bukkit.getPlayerExact(input);
        UUID targetUuid = null;
        String resolvedName = input;

        if (online != null) {
            targetUuid = online.getUniqueId();
            resolvedName = online.getName();
        } else {
            for (Map.Entry<UUID, String> entry : mutedName.entrySet()) {
                if (entry.getValue() != null && entry.getValue().equalsIgnoreCase(input)) {
                    targetUuid = entry.getKey();
                    resolvedName = entry.getValue();
                    break;
                }
            }
        }

        if (targetUuid == null) {
            sender.sendMessage(scMessage("Muted player not found: " + scPlayer(input)));
            return true;
        }

        boolean hadMute = mutedUntil.remove(targetUuid) != null;
        muteReason.remove(targetUuid);
        mutedName.remove(targetUuid);
        clearMuteTierStates(targetUuid);
        saveData();

        if (!hadMute) {
            sender.sendMessage(scMessage(scPlayer(resolvedName) + " was not muted."));
            return true;
        }

        sender.sendMessage(scMessage("Unmuted " + scPlayer(resolvedName)));
        Player targetOnline = Bukkit.getPlayer(targetUuid);
        if (targetOnline != null) {
            targetOnline.sendMessage(scMessage("You have been unmuted."));
        }
        return true;
    }

    private boolean handleUnbanCommand(CommandSender sender, String label, String[] args) {
        if (args.length != 1) {
            sender.sendMessage(scMessage("Correct usage: /" + label + " <player>"));
            return true;
        }

        String input = args[0];
        Player online = Bukkit.getPlayerExact(input);
        String resolvedName = online != null ? online.getName() : input;

        UUID targetUuid = null;
        if (online != null) {
            targetUuid = online.getUniqueId();
        } else {
            try {
                targetUuid = Bukkit.getOfflinePlayer(input).getUniqueId();
            } catch (Exception ignored) {
                // Ignore lookup errors; unban by name still works.
            }
        }

        BanList nameBanList = Bukkit.getBanList(BanList.Type.NAME);
        boolean wasBanned = nameBanList.isBanned(resolvedName);
        nameBanList.pardon(resolvedName);

        if (online != null && online.getAddress() != null && online.getAddress().getAddress() != null) {
            String ip = online.getAddress().getAddress().getHostAddress();
            Bukkit.getBanList(BanList.Type.IP).pardon(ip);
        }

        if (targetUuid != null) {
            clearBanTierStates(targetUuid);
            saveData();
        }

        if (!wasBanned) {
            sender.sendMessage(scMessage(scPlayer(resolvedName) + " was not banned."));
            return true;
        }

        sender.sendMessage(scMessage("Unbanned " + scPlayer(resolvedName)));
        return true;
    }

    private boolean handleUnbanIpCommand(CommandSender sender, String label, String[] args) {
        if (args.length != 1) {
            sender.sendMessage(scMessage("Correct usage: /" + label + " <player|ip>"));
            return true;
        }

        String input = args[0];
        String ipToPardon = null;
        UUID targetUuid = null;
        String targetLabel = input;

        if (isIpv4(input)) {
            ipToPardon = input;
            UUID mappedUuid = ipBanOwners.remove(ipToPardon);
            if (mappedUuid != null) {
                targetUuid = mappedUuid;
            }
        } else {
            Player online = Bukkit.getPlayerExact(input);
            if (online != null) {
                targetUuid = online.getUniqueId();
                targetLabel = online.getName();
                if (online.getAddress() != null && online.getAddress().getAddress() != null) {
                    ipToPardon = online.getAddress().getAddress().getHostAddress();
                }
            } else {
                OfflinePlayer offline = Bukkit.getOfflinePlayer(input);
                if (offline.isOnline() || offline.hasPlayedBefore()) {
                    targetUuid = offline.getUniqueId();
                    if (offline.getName() != null) {
                        targetLabel = offline.getName();
                    }
                }
            }
        }

        if (ipToPardon == null) {
            if (targetUuid != null) {
                clearIpBanTierStates(targetUuid);
                saveData();
                sender.sendMessage(scMessage("Cleared IP-ban tier for " + scPlayer(targetLabel) + ", but could not resolve current IP. Use /unban-ip <ip>."));
                return true;
            }
            sender.sendMessage(scMessage("Could not resolve IP. Use an online player or direct IP."));
            return true;
        }

        BanList ipBanList = Bukkit.getBanList(BanList.Type.IP);
        boolean wasIpBanned = ipBanList.isBanned(ipToPardon);
        ipBanList.pardon(ipToPardon);
        ipBanOwners.remove(ipToPardon);

        if (targetUuid != null) {
            OfflinePlayer offlineTarget = Bukkit.getOfflinePlayer(targetUuid);
            String targetName = offlineTarget.getName();
            if (targetName != null && !targetName.isBlank()) {
                Bukkit.getBanList(BanList.Type.NAME).pardon(targetName);
            }
        }

        if (targetUuid != null) {
            clearIpBanTierStates(targetUuid);
            saveData();
        }

        if (!wasIpBanned) {
            sender.sendMessage(scMessage("IP " + ipToPardon + " was not banned."));
            return true;
        }

        sender.sendMessage(scMessage("Removed IP ban for " + scPlayer(targetLabel) + " (" + ipToPardon + ")."));
        return true;
    }

    private void openCategoryMenu(Player staff, UUID targetUuid) {
        Inventory inventory = Bukkit.createInventory(null, 27, MENU_MAIN);
        for (int i = 0; i < RULES.size() && i < 27; i++) {
            ActiveTierState state = getActiveTierState(targetUuid, i);
            int displayTier = state == null ? 0 : state.tierIndex;
            inventory.setItem(i, createRuleItem(RULES.get(i), displayTier));
        }
        staff.openInventory(inventory);
    }

    public void openPunishMenu(Player staff, Player target) {
        if (target.isOp()) {
            staff.sendMessage(scMessage("You cannot punish an operator."));
            return;
        }
        activeTarget.put(staff.getUniqueId(), target.getUniqueId());
        activeTargetName.put(staff.getUniqueId(), target.getName());
        openCategoryMenu(staff, target.getUniqueId());
    }

    private PunishTier applyPunishment(Player staff, PunishRule rule, int tierIndex) {
        UUID targetUuid = activeTarget.get(staff.getUniqueId());
        String targetName = activeTargetName.get(staff.getUniqueId());
        if (targetUuid == null || targetName == null || targetName.isBlank()) {
            staff.sendMessage(scMessage("Unable to find target. Use /punish <player>."));
            return null;
        }

        PunishTier tier = rule.tiers.get(tierIndex);
        Player onlineTarget = Bukkit.getPlayer(targetUuid);
        if (onlineTarget != null && onlineTarget.isOp()) {
            staff.sendMessage(scMessage("You cannot punish an operator."));
            return null;
        }

        switch (tier.type) {
            case MUTE -> {
                applyMute(targetUuid, targetName, onlineTarget, tier, rule.name);
                staff.sendMessage(scMessage("Muted " + scPlayer(targetName) + " for " + tier.label + ". Reason: " + scReason(rule.name)));
                Bukkit.broadcastMessage(scMessage(scPlayer(targetName) + " was muted by " + scPlayer(staff.getName()) + " for " + tier.label + ". Reason: " + scReason(rule.name)));
            }
            case BAN -> {
                String banScreen = buildBanKickMessage(rule.name, tier, false, staff.getName());
                applyNameBan(targetName, tier, banScreen, staff.getName());
                if (onlineTarget != null) {
                    onlineTarget.kickPlayer(banScreen);
                }
                staff.sendMessage(scMessage("Banned " + scPlayer(targetName) + " for " + tier.label + ". Reason: " + scReason(rule.name)));
                Bukkit.broadcastMessage(scMessage(scPlayer(targetName) + " was banned by " + scPlayer(staff.getName()) + " for " + tier.label + ". Reason: " + scReason(rule.name)));
            }
            case IP_BAN -> {
                String ipBanScreen = buildBanKickMessage(rule.name, tier, true, staff.getName());
                boolean ipBanned = false;
                if (onlineTarget != null && onlineTarget.getAddress() != null) {
                    InetAddress address = onlineTarget.getAddress().getAddress();
                    if (address != null) {
                        applyIpBan(address.getHostAddress(), targetUuid, tier, ipBanScreen, staff.getName());
                        ipBanned = true;
                    }
                }
                if (!ipBanned) {
                    applyNameBan(targetName, tier, ipBanScreen, staff.getName());
                }
                if (onlineTarget != null) {
                    onlineTarget.kickPlayer(ipBanScreen);
                }
                staff.sendMessage(scMessage("IP banned " + scPlayer(targetName) + " for " + tier.label + ". Reason: " + scReason(rule.name)));
                Bukkit.broadcastMessage(scMessage(scPlayer(targetName) + " was IP banned by " + scPlayer(staff.getName()) + " for " + tier.label + ". Reason: " + scReason(rule.name)));
            }
        }
        return tier;
    }

    private void applyMute(UUID targetUuid, String targetName, Player onlineTarget, PunishTier tier, String ruleName) {
        long until = tier.minutes == -1L ? -1L : System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(tier.minutes);
        mutedUntil.put(targetUuid, until);
        muteReason.put(targetUuid, ruleName + " (" + tier.label + ")");
        mutedName.put(targetUuid, targetName);

        if (onlineTarget != null) {
            if (tier.minutes == -1L) {
                onlineTarget.sendMessage(scMessage("You have been permanently muted. Reason: " + scReason(ruleName)));
            } else {
                onlineTarget.sendMessage(scMessage("You have been muted for " + tier.label + ". Reason: " + scReason(ruleName)));
            }
        }
    }

    private void applyNameBan(String targetName, PunishTier tier, String banMessage, String source) {
        Date expiry = tier.minutes == -1L ? null : new Date(System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(tier.minutes));
        Bukkit.getBanList(BanList.Type.NAME).addBan(targetName, banMessage, expiry, source);
    }

    private void applyIpBan(String ip, UUID targetUuid, PunishTier tier, String banMessage, String source) {
        Date expiry = tier.minutes == -1L ? null : new Date(System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(tier.minutes));
        Bukkit.getBanList(BanList.Type.IP).addBan(ip, banMessage, expiry, source);
        if (targetUuid != null) {
            ipBanOwners.put(ip, targetUuid);
        }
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

    private ItemStack createRuleItem(PunishRule rule, int tierIndex) {
        Material material = getTierMaterial(tierIndex);
        ChatColor color = getTierColor(tierIndex);
        return createItem(material, color + rule.name + " (Tier " + (tierIndex + 1) + ")");
    }

    private Material getTierMaterial(int tierIndex) {
        if (tierIndex == 0) {
            return Material.LIME_WOOL;
        }
        if (tierIndex == 1) {
            return Material.YELLOW_WOOL;
        }
        if (tierIndex == 2) {
            return Material.ORANGE_WOOL;
        }
        return Material.RED_WOOL;
    }

    private ChatColor getTierColor(int tierIndex) {
        if (tierIndex == 0) {
            return ChatColor.GREEN;
        }
        if (tierIndex == 1) {
            return ChatColor.YELLOW;
        }
        if (tierIndex == 2) {
            return ChatColor.GOLD;
        }
        return ChatColor.DARK_AQUA;
    }

    private static ItemStack createItem(Material material, String displayName) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(displayName);
            item.setItemMeta(meta);
        }
        return item;
    }

    private static String formatDuration(long millis) {
        long totalSeconds = Math.max(0L, millis / 1000L);
        long days = totalSeconds / 86400L;
        long hours = (totalSeconds % 86400L) / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        if (days > 0) {
            return days + "d " + hours + "h";
        }
        if (hours > 0) {
            return hours + "h " + minutes + "m";
        }
        return minutes + "m";
    }

    private String buildBanKickMessage(String ruleName, PunishTier tier, boolean ipBan, String author) {
        String type = ipBan ? "IP Ban" : "Ban";
        String timeLine;
        if (tier.minutes == -1L) {
            timeLine = ChatColor.RED + "This " + type.toLowerCase() + " is permanent.";
        } else {
            long remainingMillis = TimeUnit.MINUTES.toMillis(tier.minutes);
            timeLine = ChatColor.RED + "You have " + ChatColor.WHITE + formatDuration(remainingMillis) + ChatColor.RED + " remaining.";
        }

        return ChatColor.AQUA + "StaffCore " + ChatColor.GRAY + "| " + ChatColor.WHITE + type
                + "\n" + ChatColor.RED + "You have been banned from this server."
                + "\n" + timeLine
                + "\n" + ChatColor.GRAY + "Reason: " + ChatColor.RED + ruleName
                + "\n" + ChatColor.GRAY + "By: " + ChatColor.WHITE + author;
    }

    private String resolveCustomBanMessage(String playerName, String ipAddress) {
        BanEntry ipEntry = null;
        if (ipAddress != null && !ipAddress.isBlank()) {
            ipEntry = Bukkit.getBanList(BanList.Type.IP).getBanEntry(ipAddress);
        }
        BanEntry nameEntry = null;
        if (playerName != null && !playerName.isBlank()) {
            nameEntry = Bukkit.getBanList(BanList.Type.NAME).getBanEntry(playerName);
        }

        String ipReason = ipEntry == null ? null : ipEntry.getReason();
        if (ipReason != null && !ipReason.isBlank()) {
            return ipReason;
        }

        String nameReason = nameEntry == null ? null : nameEntry.getReason();
        if (nameReason != null && !nameReason.isBlank()) {
            return nameReason;
        }
        return null;
    }

    private ActiveTierState getActiveTierState(UUID targetUuid, int ruleIndex) {
        Map<Integer, ActiveTierState> ruleStates = activeTierStatesByTarget.get(targetUuid);
        if (ruleStates == null) {
            return null;
        }

        ActiveTierState state = ruleStates.get(ruleIndex);
        if (state == null) {
            return null;
        }

        if (state.expiresAt != -1L && System.currentTimeMillis() >= state.expiresAt) {
            ruleStates.remove(ruleIndex);
            if (ruleStates.isEmpty()) {
                activeTierStatesByTarget.remove(targetUuid);
            }
            return null;
        }
        return state;
    }

    private void updateTierState(UUID targetUuid, int ruleIndex, int tierIndex, int appliedTierIndex, PunishTier appliedTier) {
        long expiresAt = appliedTier.minutes == -1L
                ? -1L
                : System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(appliedTier.minutes);

        Map<Integer, ActiveTierState> ruleStates = activeTierStatesByTarget.computeIfAbsent(targetUuid, ignored -> new HashMap<>());
        ruleStates.put(ruleIndex, new ActiveTierState(tierIndex, expiresAt, appliedTierIndex));
    }

    private void clearMuteTierStates(UUID targetUuid) {
        Map<Integer, ActiveTierState> ruleStates = activeTierStatesByTarget.get(targetUuid);
        if (ruleStates == null) {
            return;
        }

        List<Integer> toRemove = new ArrayList<>();
        for (Map.Entry<Integer, ActiveTierState> entry : ruleStates.entrySet()) {
            int ruleIndex = entry.getKey();
            if (ruleIndex < 0 || ruleIndex >= RULES.size()) {
                continue;
            }
            ActiveTierState state = entry.getValue();
            int appliedTierIndex = state.lastAppliedTierIndex;
            PunishTier tier = RULES.get(ruleIndex).tiers.get(appliedTierIndex);
            if (tier.type == PunishType.MUTE) {
                toRemove.add(ruleIndex);
            }
        }

        for (Integer ruleIndex : toRemove) {
            ruleStates.remove(ruleIndex);
        }

        if (ruleStates.isEmpty()) {
            activeTierStatesByTarget.remove(targetUuid);
        }
    }

    private void clearBanTierStates(UUID targetUuid) {
        Map<Integer, ActiveTierState> ruleStates = activeTierStatesByTarget.get(targetUuid);
        if (ruleStates == null) {
            return;
        }

        List<Integer> toRemove = new ArrayList<>();
        for (Map.Entry<Integer, ActiveTierState> entry : ruleStates.entrySet()) {
            int ruleIndex = entry.getKey();
            if (ruleIndex < 0 || ruleIndex >= RULES.size()) {
                continue;
            }

            ActiveTierState state = entry.getValue();
            int appliedTierIndex = state.lastAppliedTierIndex;
            PunishTier tier = RULES.get(ruleIndex).tiers.get(appliedTierIndex);
            if (tier.type == PunishType.BAN || tier.type == PunishType.IP_BAN) {
                toRemove.add(ruleIndex);
            }
        }

        for (Integer ruleIndex : toRemove) {
            ruleStates.remove(ruleIndex);
        }

        if (ruleStates.isEmpty()) {
            activeTierStatesByTarget.remove(targetUuid);
        }
    }

    private void clearIpBanTierStates(UUID targetUuid) {
        Map<Integer, ActiveTierState> ruleStates = activeTierStatesByTarget.get(targetUuid);
        if (ruleStates == null) {
            return;
        }

        List<Integer> toRemove = new ArrayList<>();
        for (Map.Entry<Integer, ActiveTierState> entry : ruleStates.entrySet()) {
            int ruleIndex = entry.getKey();
            if (ruleIndex < 0 || ruleIndex >= RULES.size()) {
                continue;
            }

            ActiveTierState state = entry.getValue();
            int appliedTierIndex = state.lastAppliedTierIndex;
            PunishTier tier = RULES.get(ruleIndex).tiers.get(appliedTierIndex);
            if (tier.type == PunishType.IP_BAN) {
                toRemove.add(ruleIndex);
            }
        }

        for (Integer ruleIndex : toRemove) {
            ruleStates.remove(ruleIndex);
        }

        if (ruleStates.isEmpty()) {
            activeTierStatesByTarget.remove(targetUuid);
        }
    }

    private boolean isIpv4(String value) {
        return value.matches("^((25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)$");
    }

    private void loadData() {
        if (!dataFile.exists()) {
            return;
        }

        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(dataFile);
        long now = System.currentTimeMillis();

        ConfigurationSection targets = cfg.getConfigurationSection("targets");
        if (targets != null) {
            for (String uuidKey : targets.getKeys(false)) {
                UUID targetUuid = parseUuid(uuidKey);
                if (targetUuid == null) {
                    continue;
                }

                ConfigurationSection rulesSection = targets.getConfigurationSection(uuidKey);
                if (rulesSection == null) {
                    continue;
                }

                for (String ruleKey : rulesSection.getKeys(false)) {
                    int ruleIndex;
                    try {
                        ruleIndex = Integer.parseInt(ruleKey);
                    } catch (NumberFormatException ignored) {
                        continue;
                    }
                    if (ruleIndex < 0 || ruleIndex >= RULES.size()) {
                        continue;
                    }

                    String path = "targets." + uuidKey + "." + ruleKey;
                    int tierIndex = cfg.getInt(path + ".tier", 0);
                    long expiresAt = cfg.getLong(path + ".expiresAt", 0L);
                    int lastAppliedTier = cfg.getInt(path + ".lastAppliedTier", Math.max(0, tierIndex - 1));
                    if (tierIndex < 0 || tierIndex > 3) {
                        continue;
                    }
                    if (lastAppliedTier < 0 || lastAppliedTier > 3) {
                        continue;
                    }
                    if (expiresAt != -1L && expiresAt <= now) {
                        continue;
                    }

                    Map<Integer, ActiveTierState> states = activeTierStatesByTarget.computeIfAbsent(targetUuid, ignored -> new HashMap<>());
                    states.put(ruleIndex, new ActiveTierState(tierIndex, expiresAt, lastAppliedTier));
                }
            }
        }

        ConfigurationSection mutes = cfg.getConfigurationSection("mutes");
        if (mutes != null) {
            for (String uuidKey : mutes.getKeys(false)) {
                UUID uuid = parseUuid(uuidKey);
                if (uuid == null) {
                    continue;
                }

                String path = "mutes." + uuidKey;
                long until = cfg.getLong(path + ".until", 0L);
                if (until != -1L && until <= now) {
                    continue;
                }

                mutedUntil.put(uuid, until);
                muteReason.put(uuid, cfg.getString(path + ".reason", ""));
                mutedName.put(uuid, cfg.getString(path + ".name", ""));
            }
        }

        ConfigurationSection ipOwners = cfg.getConfigurationSection("ipBanOwners");
        if (ipOwners != null) {
            for (String key : ipOwners.getKeys(false)) {
                UUID uuid = parseUuid(ipOwners.getString(key));
                if (uuid == null) {
                    continue;
                }
                ipBanOwners.put(decodeIpKey(key), uuid);
            }
        }
    }

    private UUID parseUuid(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException | NullPointerException ignored) {
            return null;
        }
    }

    private String encodeIpKey(String ip) {
        return ip.replace(".", "_");
    }

    private String decodeIpKey(String key) {
        return key.replace("_", ".");
    }

    private static List<PunishRule> buildRules() {
        List<PunishRule> rules = new ArrayList<>();
        rules.add(new PunishRule("Server Threats", tiers(
                ipBanPermanent("Permanent IP Ban"),
                ipBanPermanent("Permanent IP Ban"),
                ipBanPermanent("Permanent IP Ban"),
                ipBanPermanent("Permanent IP Ban")
        )));
        rules.add(new PunishRule("Revealing Personal Info", tiers(
                banPermanent("Permanent Ban"),
                banPermanent("Permanent Ban"),
                banPermanent("Permanent Ban"),
                banPermanent("Permanent Ban")
        )));
        rules.add(new PunishRule("Dox/DDos Threats", tiers(
                banDays("30 Day Ban", 30),
                banPermanent("Permanent Ban"),
                banPermanent("Permanent Ban"),
                banPermanent("Permanent Ban")
        )));
        rules.add(new PunishRule("Inappropriate User", tiers(
                banDays("7 Day Ban", 7),
                banDays("14 Day Ban", 14),
                banDays("30 Day Ban", 30),
                banPermanent("Permanent Ban")
        )));
        rules.add(new PunishRule("Cheating", tiers(
                banDays("7 Day Ban", 7),
                banDays("14 Day Ban", 14),
                banDays("30 Day Ban", 30),
                banPermanent("Permanent Ban")
        )));
        rules.add(new PunishRule("Refusal SS", tiers(
                banDays("7 Day Ban", 7),
                banDays("14 Day Ban", 14),
                banDays("30 Day Ban", 30),
                banPermanent("Permanent Ban")
        )));
        rules.add(new PunishRule("Bug Abuse", tiers(
                banDays("2 Day Ban", 2),
                banDays("7 Day Ban", 7),
                banDays("14 Day Ban", 14),
                banPermanent("Permanent Ban")
        )));
        rules.add(new PunishRule("Discrimination", tiers(
                muteDays("7 Day Mute", 7),
                muteDays("30 Day Mute", 30),
                banDays("7 Day Ban", 7),
                mutePermanent("Permanent Mute")
        )));
        rules.add(new PunishRule("Advertising", tiers(
                muteDays("7 Day Mute", 7),
                muteDays("14 Day Mute", 14),
                muteDays("30 Day Mute", 30),
                mutePermanent("Permanent Mute")
        )));
        rules.add(new PunishRule("Advertising (Social)", tiers(
                muteHours("12 Hour Mute", 12),
                muteDays("7 Day Mute", 7),
                muteDays("14 Day Mute", 14),
                mutePermanent("Permanent Mute")
        )));
        rules.add(new PunishRule("Death Wishes", tiers(
                muteDays("7 Day Mute", 7),
                muteDays("30 Day Mute", 30),
                banDays("7 Day Ban", 7),
                mutePermanent("Permanent Mute")
        )));
        rules.add(new PunishRule("Staff Disrespect", tiers(
                muteHours("1 Hour Mute", 1),
                muteHours("6 Hour Mute", 6),
                muteHours("12 Hour Mute", 12),
                muteDays("1 Day Mute", 1)
        )));
        rules.add(new PunishRule("Spamming", tiers(
                muteHours("6 Hour Mute", 6),
                muteHours("12 Hour Mute", 12),
                muteDays("1 Day Mute", 1),
                muteDays("1 Day Mute", 1)
        )));
        rules.add(new PunishRule("Toxicity", tiers(
                muteHours("6 Hour Mute", 6),
                muteHours("12 Hour Mute", 12),
                muteDays("1 Day Mute", 1),
                muteDays("1 Day Mute", 1)
        )));
        rules.add(new PunishRule("Begging Staff", tiers(
                muteMinutes("10 Minute Mute", 10),
                muteMinutes("30 Minute Mute", 30),
                muteHours("1 Hour Mute", 1),
                muteHours("1 Hour Mute", 1)
        )));
        rules.add(new PunishRule("Ban Evasion", tiers(
                ipBanDays("7 Day IP Ban", 7),
                ipBanDays("30 Day IP Ban", 30),
                ipBanPermanent("Permanent IP Ban"),
                ipBanPermanent("Permanent IP Ban")
        )));
        rules.add(new PunishRule("Using Other Language", tiers(
                muteHours("6 Hour Mute", 6),
                muteHours("12 Hour Mute", 12),
                muteDays("1 Day Mute", 1),
                muteDays("1 Day Mute", 1)
        )));
        rules.add(new PunishRule("Spawn Killing", tiers(
                banHours("6 Hour Ban", 6),
                banHours("12 Hour Ban", 12),
                banDays("1 Day Ban", 1),
                banDays("1 Day Ban", 1)
        )));
        rules.add(new PunishRule("False Reports", tiers(
                banMinutes("30 Minute Ban", 30),
                banHours("1 Hour Ban", 1),
                banHours("2 Hour Ban", 2),
                banHours("2 Hour Ban", 2)
        )));
        rules.add(new PunishRule("Light Inappropriate Msg", tiers(
                muteHours("6 Hour Mute", 6),
                muteHours("12 Hour Mute", 12),
                muteDays("1 Day Mute", 1),
                muteDays("1 Day Mute", 1)
        )));
        rules.add(new PunishRule("Medium Inappropriate Msg", tiers(
                muteHours("6 Hour Mute", 6),
                muteHours("12 Hour Mute", 12),
                muteDays("1 Day Mute", 1),
                muteDays("3 Day Mute", 3)
        )));
        rules.add(new PunishRule("Extreme Inappropriate Msg", tiers(
                muteDays("7 Day Mute", 7),
                muteDays("30 Day Mute", 30),
                banDays("7 Day Ban", 7),
                mutePermanent("Permanent Mute")
        )));
        rules.add(new PunishRule("Encouraging Server Leave", tiers(
                muteHours("1 Hour Mute", 1),
                muteHours("6 Hour Mute", 6),
                muteDays("1 Day Mute", 1),
                muteDays("3 Day Mute", 3)
        )));
        return rules;
    }

    private static List<PunishTier> tiers(PunishTier... tiers) {
        return Arrays.asList(tiers);
    }

    private static PunishTier muteMinutes(String label, long minutes) {
        return new PunishTier(PunishType.MUTE, label, minutes);
    }

    private static PunishTier muteHours(String label, long hours) {
        return muteMinutes(label, TimeUnit.HOURS.toMinutes(hours));
    }

    private static PunishTier muteDays(String label, long days) {
        return muteMinutes(label, TimeUnit.DAYS.toMinutes(days));
    }

    private static PunishTier mutePermanent(String label) {
        return new PunishTier(PunishType.MUTE, label, -1L);
    }

    private static PunishTier banMinutes(String label, long minutes) {
        return new PunishTier(PunishType.BAN, label, minutes);
    }

    private static PunishTier banHours(String label, long hours) {
        return banMinutes(label, TimeUnit.HOURS.toMinutes(hours));
    }

    private static PunishTier banDays(String label, long days) {
        return banMinutes(label, TimeUnit.DAYS.toMinutes(days));
    }

    private static PunishTier banPermanent(String label) {
        return new PunishTier(PunishType.BAN, label, -1L);
    }

    private static PunishTier ipBanDays(String label, long days) {
        return new PunishTier(PunishType.IP_BAN, label, TimeUnit.DAYS.toMinutes(days));
    }

    private static PunishTier ipBanPermanent(String label) {
        return new PunishTier(PunishType.IP_BAN, label, -1L);
    }

    private enum PunishType {
        MUTE,
        BAN,
        IP_BAN
    }

    private static final class PunishTier {
        private final PunishType type;
        private final String label;
        private final long minutes;

        private PunishTier(PunishType type, String label, long minutes) {
            this.type = type;
            this.label = label;
            this.minutes = minutes;
        }
    }

    private static final class PunishRule {
        private final String name;
        private final List<PunishTier> tiers;

        private PunishRule(String name, List<PunishTier> tiers) {
            this.name = name;
            this.tiers = tiers;
        }
    }

    private static final class ActiveTierState {
        private final int tierIndex;
        private final long expiresAt;
        private final int lastAppliedTierIndex;

        private ActiveTierState(int tierIndex, long expiresAt, int lastAppliedTierIndex) {
            this.tierIndex = tierIndex;
            this.expiresAt = expiresAt;
            this.lastAppliedTierIndex = lastAppliedTierIndex;
        }
    }
}



