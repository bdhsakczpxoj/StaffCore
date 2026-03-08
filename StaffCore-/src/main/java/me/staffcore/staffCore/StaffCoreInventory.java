package me.staffcore.staffCore;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCreativeEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;

public class StaffCoreInventory implements CommandExecutor, Listener {
    private static final String COMMAND_INVLOCK = "invlock";
    private static final String COMMAND_INVSEE = "invsee";
    private static final String COMMAND_ENDERSEE = "endersee";
    private static final String SNAPSHOT_FILE_NAME = "inventory-cache.yml";

    private final JavaPlugin plugin;
    private final File snapshotFile;
    private final Set<UUID> inventoryLocked = ConcurrentHashMap.newKeySet();
    private final Map<UUID, InventorySnapshot> offlineSnapshots = new ConcurrentHashMap<>();

    public StaffCoreInventory(JavaPlugin plugin) {
        this.plugin = plugin;
        this.snapshotFile = new File(plugin.getDataFolder(), SNAPSHOT_FILE_NAME);
        loadSnapshots();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length != 1) {
            sender.sendMessage(StaffCoreMessage.of("Correct usage: /" + label + " <player>"));
            return true;
        }

        String commandName = command.getName().toLowerCase();
        if (COMMAND_INVLOCK.equals(commandName)) {
            return handleInvLock(sender, args[0]);
        }
        if (COMMAND_INVSEE.equals(commandName)) {
            return handleInvSee(sender, args[0]);
        }
        if (COMMAND_ENDERSEE.equals(commandName)) {
            return handleEnderSee(sender, args[0]);
        }
        return true;
    }

    public boolean openPlayerInventoryView(Player staff, Player target) {
        if (target.isOp()) {
            staff.sendMessage(StaffCoreMessage.of("You cannot use this on an operator."));
            return false;
        }

        cacheSnapshot(target);
        staff.openInventory(target.getInventory());
        staff.sendMessage(StaffCoreMessage.of("Opened inventory of " + StaffCoreMessage.player(target.getName())));
        return true;
    }

    public void saveSnapshots() {
        YamlConfiguration cfg = new YamlConfiguration();
        for (Map.Entry<UUID, InventorySnapshot> entry : offlineSnapshots.entrySet()) {
            String path = "players." + entry.getKey();
            InventorySnapshot snapshot = entry.getValue();
            cfg.set(path + ".name", snapshot.playerName);
            cfg.set(path + ".storage", Arrays.asList(cloneArray(snapshot.storageContents)));
            cfg.set(path + ".armor", Arrays.asList(cloneArray(snapshot.armorContents)));
            cfg.set(path + ".offhand", Arrays.asList(cloneArray(snapshot.offHand)));
            cfg.set(path + ".ender", Arrays.asList(cloneArray(snapshot.enderContents)));
        }

        try {
            if (!plugin.getDataFolder().exists()) {
                plugin.getDataFolder().mkdirs();
            }
            cfg.save(snapshotFile);
        } catch (IOException ex) {
            plugin.getLogger().warning("Failed to save inventory snapshots: " + ex.getMessage());
        }
    }

    private boolean handleInvLock(CommandSender sender, String targetName) {
        Player target = Bukkit.getPlayerExact(targetName);
        if (target == null) {
            sender.sendMessage(StaffCoreMessage.of("Unable to find " + StaffCoreMessage.player(targetName)));
            return true;
        }
        if (target.isOp()) {
            sender.sendMessage(StaffCoreMessage.of("You cannot lock an operator."));
            return true;
        }

        UUID targetId = target.getUniqueId();
        if (inventoryLocked.contains(targetId)) {
            inventoryLocked.remove(targetId);
            sender.sendMessage(StaffCoreMessage.of("Unlocked inventory of " + StaffCoreMessage.player(target.getName())));
            target.sendMessage(StaffCoreMessage.of("Your inventory has been unlocked."));
        } else {
            inventoryLocked.add(targetId);
            target.closeInventory();
            sender.sendMessage(StaffCoreMessage.of("Locked inventory of " + StaffCoreMessage.player(target.getName())));
            target.sendMessage(StaffCoreMessage.of("Your inventory has been locked."));
        }
        return true;
    }

    private boolean handleInvSee(CommandSender sender, String targetName) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(StaffCoreMessage.of("Only players can use this command."));
            return true;
        }

        OfflinePlayer target = Bukkit.getOfflinePlayer(targetName);
        if (!target.hasPlayedBefore() && !target.isOnline()) {
            player.sendMessage(StaffCoreMessage.of("Unable to find " + StaffCoreMessage.player(targetName)));
            return true;
        }
        if (target.isOp()) {
            player.sendMessage(StaffCoreMessage.of("You cannot use this on an operator."));
            return true;
        }

        Player online = target.getPlayer();
        if (target.isOnline() && online != null) {
            return openPlayerInventoryView(player, online);
        }

        InventorySnapshot snapshot = offlineSnapshots.get(target.getUniqueId());
        if (snapshot == null) {
            player.sendMessage(StaffCoreMessage.of("No offline inventory data for " + StaffCoreMessage.player(resolveName(target, targetName)) + "."));
            return true;
        }

        openOfflineInventoryView(player, resolveName(target, targetName), snapshot);
        return true;
    }

    private boolean handleEnderSee(CommandSender sender, String targetName) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(StaffCoreMessage.of("Only players can use this command."));
            return true;
        }

        OfflinePlayer target = Bukkit.getOfflinePlayer(targetName);
        if (!target.hasPlayedBefore() && !target.isOnline()) {
            player.sendMessage(StaffCoreMessage.of("Unable to find " + StaffCoreMessage.player(targetName)));
            return true;
        }
        if (target.isOp()) {
            player.sendMessage(StaffCoreMessage.of("You cannot use this on an operator."));
            return true;
        }

        Player online = target.getPlayer();
        if (target.isOnline() && online != null) {
            cacheSnapshot(online);
            player.openInventory(online.getEnderChest());
            player.sendMessage(StaffCoreMessage.of("Opened Ender Chest of " + StaffCoreMessage.player(online.getName())));
            return true;
        }

        InventorySnapshot snapshot = offlineSnapshots.get(target.getUniqueId());
        if (snapshot == null) {
            player.sendMessage(StaffCoreMessage.of("No offline Ender Chest data for " + StaffCoreMessage.player(resolveName(target, targetName)) + "."));
            return true;
        }

        String title = trimTitle(ChatColor.DARK_AQUA + "EnderSee: " + resolveName(target, targetName) + " (offline)");
        Inventory offlineEnder = Bukkit.createInventory(null, 27, title);
        offlineEnder.setContents(cloneArray(snapshot.enderContents));
        player.openInventory(offlineEnder);
        player.sendMessage(StaffCoreMessage.of("Opened offline Ender Chest of " + StaffCoreMessage.player(resolveName(target, targetName))));
        return true;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !isInventoryLocked(player)) {
            return;
        }
        event.setCancelled(true);
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getWhoClicked() instanceof Player player && isInventoryLocked(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onCreativeInventory(InventoryCreativeEvent event) {
        if (event.getWhoClicked() instanceof Player player && isInventoryLocked(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        if (isInventoryLocked(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onPickup(EntityPickupItemEvent event) {
        Entity entity = event.getEntity();
        if (entity instanceof Player player && isInventoryLocked(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        if (isInventoryLocked(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onBlockPlace(BlockPlaceEvent event) {
        if (isInventoryLocked(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        if (isInventoryLocked(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (isInventoryLocked(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        if (isInventoryLocked(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        cacheSnapshot(event.getPlayer());
        saveSnapshots();
    }

    private boolean isInventoryLocked(Player player) {
        return inventoryLocked.contains(player.getUniqueId()) && !player.isOp();
    }

    private void openOfflineInventoryView(Player staff, String targetName, InventorySnapshot snapshot) {
        String title = trimTitle(ChatColor.DARK_AQUA + "InvSee: " + targetName + " (offline)");
        Inventory offlineView = Bukkit.createInventory(null, 54, title);

        for (int i = 0; i < Math.min(36, snapshot.storageContents.length); i++) {
            offlineView.setItem(i, cloneItem(snapshot.storageContents[i]));
        }

        if (snapshot.armorContents.length > 0) {
            offlineView.setItem(45, cloneItem(snapshot.armorContents[0]));
        }
        if (snapshot.armorContents.length > 1) {
            offlineView.setItem(46, cloneItem(snapshot.armorContents[1]));
        }
        if (snapshot.armorContents.length > 2) {
            offlineView.setItem(47, cloneItem(snapshot.armorContents[2]));
        }
        if (snapshot.armorContents.length > 3) {
            offlineView.setItem(48, cloneItem(snapshot.armorContents[3]));
        }
        if (snapshot.offHand.length > 0) {
            offlineView.setItem(49, cloneItem(snapshot.offHand[0]));
        }

        staff.openInventory(offlineView);
        staff.sendMessage(StaffCoreMessage.of("Opened offline inventory of " + StaffCoreMessage.player(targetName)));
    }

    private void cacheSnapshot(Player target) {
        PlayerInventory inventory = target.getInventory();
        ItemStack[] offHand = new ItemStack[] { cloneItem(inventory.getItemInOffHand()) };
        InventorySnapshot snapshot = new InventorySnapshot(
                target.getName(),
                cloneArray(inventory.getStorageContents()),
                cloneArray(inventory.getArmorContents()),
                offHand,
                cloneArray(target.getEnderChest().getContents())
        );
        offlineSnapshots.put(target.getUniqueId(), snapshot);
    }

    private void loadSnapshots() {
        if (!snapshotFile.exists()) {
            return;
        }

        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(snapshotFile);
        ConfigurationSection players = cfg.getConfigurationSection("players");
        if (players == null) {
            return;
        }

        for (String uuidKey : players.getKeys(false)) {
            UUID uuid;
            try {
                uuid = UUID.fromString(uuidKey);
            } catch (IllegalArgumentException ignored) {
                continue;
            }

            String base = "players." + uuidKey;
            String name = cfg.getString(base + ".name", "Unknown");
            ItemStack[] storage = readItemArray(cfg.getList(base + ".storage"), 36);
            ItemStack[] armor = readItemArray(cfg.getList(base + ".armor"), 4);
            ItemStack[] offHand = readItemArray(cfg.getList(base + ".offhand"), 1);
            ItemStack[] ender = readItemArray(cfg.getList(base + ".ender"), 27);

            offlineSnapshots.put(uuid, new InventorySnapshot(name, storage, armor, offHand, ender));
        }
    }

    private ItemStack[] readItemArray(List<?> values, int size) {
        ItemStack[] result = new ItemStack[size];
        if (values == null) {
            return result;
        }

        int length = Math.min(size, values.size());
        for (int i = 0; i < length; i++) {
            Object value = values.get(i);
            if (value instanceof ItemStack item) {
                result[i] = item;
            }
        }
        return result;
    }

    private ItemStack[] cloneArray(ItemStack[] source) {
        if (source == null) {
            return new ItemStack[0];
        }

        ItemStack[] clone = new ItemStack[source.length];
        for (int i = 0; i < source.length; i++) {
            clone[i] = cloneItem(source[i]);
        }
        return clone;
    }

    private ItemStack cloneItem(ItemStack item) {
        return item == null ? null : item.clone();
    }

    private String resolveName(OfflinePlayer target, String fallback) {
        return target.getName() != null ? target.getName() : fallback;
    }

    private String trimTitle(String title) {
        return title.length() > 32 ? title.substring(0, 32) : title;
    }

    private static final class InventorySnapshot {
        private final String playerName;
        private final ItemStack[] storageContents;
        private final ItemStack[] armorContents;
        private final ItemStack[] offHand;
        private final ItemStack[] enderContents;

        private InventorySnapshot(String playerName, ItemStack[] storageContents, ItemStack[] armorContents, ItemStack[] offHand, ItemStack[] enderContents) {
            this.playerName = playerName;
            this.storageContents = storageContents;
            this.armorContents = armorContents;
            this.offHand = offHand;
            this.enderContents = enderContents;
        }
    }
}
