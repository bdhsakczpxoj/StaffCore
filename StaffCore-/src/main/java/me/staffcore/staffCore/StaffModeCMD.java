package me.staffcore.staffCore;

import java.io.File;
import java.io.IOException;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCreativeEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

public class StaffModeCMD implements CommandExecutor, Listener {
    private static final String PERMISSION = "staffcore.staffmode";
    private static final String DATA_FILE_NAME = "staffmode-data.yml";
    private static final int SLOT_PUNISH = 0;
    private static final int SLOT_FREEZE = 1;
    private static final int SLOT_INVSEE = 2;
    private static final int SLOT_LEAVE = 8;
    private static final String NAME_PUNISH = ChatColor.GOLD + "" + ChatColor.BOLD + "Punish " + ChatColor.GRAY + "(Right Click Player)";
    private static final String NAME_FREEZE = ChatColor.AQUA + "" + ChatColor.BOLD + "Freeze " + ChatColor.GRAY + "(Right Click Player)";
    private static final String NAME_INVSEE = ChatColor.GREEN + "" + ChatColor.BOLD + "InvSee " + ChatColor.GRAY + "(Right Click Player)";
    private static final String NAME_LEAVE = ChatColor.DARK_AQUA + "" + ChatColor.BOLD + "Leave " + ChatColor.GRAY + "(Right Click)";

    private final JavaPlugin plugin;
    private final File dataFile;
    private final StaffCorePunish staffCorePunish;
    private final StaffCoreFreeze staffCoreFreeze;
    private final StaffCoreInventory staffCoreInventory;
    private final Map<UUID, GameMode> previousGameModes = new ConcurrentHashMap<>();
    private final Map<UUID, InventorySnapshot> inventorySnapshots = new ConcurrentHashMap<>();
    private final Set<Integer> protectedSlots = new HashSet<>();

    public StaffModeCMD(JavaPlugin plugin, StaffCorePunish staffCorePunish, StaffCoreFreeze staffCoreFreeze, StaffCoreInventory staffCoreInventory) {
        this.plugin = plugin;
        this.dataFile = new File(plugin.getDataFolder(), DATA_FILE_NAME);
        this.staffCorePunish = staffCorePunish;
        this.staffCoreFreeze = staffCoreFreeze;
        this.staffCoreInventory = staffCoreInventory;
        protectedSlots.add(SLOT_PUNISH);
        protectedSlots.add(SLOT_FREEZE);
        protectedSlots.add(SLOT_INVSEE);
        protectedSlots.add(SLOT_LEAVE);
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

        UUID playerId = player.getUniqueId();
        if (previousGameModes.containsKey(playerId)) {
            disableStaffMode(player, true);
            return true;
        }

        enableStaffMode(player);
        return true;
    }

    @EventHandler
    public void onItemDrop(PlayerDropItemEvent event) {
        if (isInStaffMode(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        if (isInStaffMode(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onBlockPlace(BlockPlaceEvent event) {
        if (isInStaffMode(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !isInStaffMode(player)) {
            return;
        }

        enforceStaffLayout(player);
        event.setCancelled(true);

        if (event.isShiftClick()) {
            return;
        }

        if (event.getClick() == ClickType.CREATIVE) {
            return;
        }

        int slot = event.getSlot();
        if (isProtectedSlot(slot)) {
            return;
        }

        int hotbarButton = event.getHotbarButton();
        if (isProtectedSlot(hotbarButton)) {
            return;
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !isInStaffMode(player)) {
            return;
        }

        enforceStaffLayout(player);
        event.setCancelled(true);

        int topSize = event.getView().getTopInventory().getSize();
        for (int rawSlot : event.getRawSlots()) {
            int playerSlot = rawSlot - topSize;
            if (isProtectedSlot(playerSlot)) {
                return;
            }
        }
    }

    @EventHandler
    public void onCreativeInventoryTake(InventoryCreativeEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !isInStaffMode(player)) {
            return;
        }

        enforceStaffLayout(player);
        event.setCancelled(true);

        if (isProtectedSlot(event.getSlot())) {
            return;
        }

        ItemStack cursor = event.getCursor();
        if (cursor != null && cursor.getType() != Material.AIR) {
            return;
        }
    }

    @EventHandler
    public void onPlayerInteractEntity(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }

        Player player = event.getPlayer();
        if (!isInStaffMode(player) || !(event.getRightClicked() instanceof Player target)) {
            return;
        }

        ItemStack item = player.getInventory().getItemInMainHand();
        if (isPunishTool(item)) {
            if (target.isOp()) {
                event.setCancelled(true);
                player.sendMessage(StaffCoreMessage.of("You cannot punish an operator."));
                return;
            }
            event.setCancelled(true);
            staffCorePunish.openPunishMenu(player, target);
            return;
        }

        if (isFreezeTool(item)) {
            if (target.isOp()) {
                event.setCancelled(true);
                player.sendMessage(StaffCoreMessage.of("You cannot freeze an operator."));
                return;
            }
            event.setCancelled(true);
            boolean nowFrozen = staffCoreFreeze.toggleFreeze(target);
            if (nowFrozen) {
                player.sendMessage(StaffCoreMessage.of("Frozen player: " + StaffCoreMessage.player(target.getName())));
            } else {
                player.sendMessage(StaffCoreMessage.of("Unfrozen player: " + StaffCoreMessage.player(target.getName())));
            }
            return;
        }

        if (isInvSeeTool(item)) {
            event.setCancelled(true);
            staffCoreInventory.openPlayerInventoryView(player, target);
        }
    }

    @EventHandler
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }

        Player player = event.getPlayer();
        if (!isInStaffMode(player)) {
            return;
        }

        ItemStack item = event.getItem();
        if (isInvSeeTool(item)) {
            event.setCancelled(true);
            return;
        }
        if (isLeaveTool(item)) {
            event.setCancelled(true);
            disableStaffMode(player, true);
        }
    }

    @EventHandler
    public void onSwapHandItems(PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();
        if (!isInStaffMode(player)) {
            return;
        }

        enforceStaffLayout(player);
        if (isProtectedSlot(player.getInventory().getHeldItemSlot())
                || isPunishTool(event.getMainHandItem())
                || isFreezeTool(event.getMainHandItem())
                || isInvSeeTool(event.getMainHandItem())
                || isLeaveTool(event.getMainHandItem())
                || isPunishTool(event.getOffHandItem())
                || isFreezeTool(event.getOffHandItem())
                || isInvSeeTool(event.getOffHandItem())
                || isLeaveTool(event.getOffHandItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        saveData();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!isInStaffMode(player)) {
            return;
        }
        player.setGameMode(GameMode.CREATIVE);
        enforceStaffLayout(player);
    }

    @EventHandler
    public void onEntityPickupItem(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player && isInStaffMode(player)) {
            event.setCancelled(true);
            enforceStaffLayout(player);
        }
    }

    private void enableStaffMode(Player player) {
        UUID playerId = player.getUniqueId();
        PlayerInventory inventory = player.getInventory();

        previousGameModes.put(playerId, player.getGameMode());
        inventorySnapshots.put(playerId, new InventorySnapshot(
                cloneItemArray(inventory.getStorageContents()),
                cloneItemArray(inventory.getArmorContents()),
                cloneItem(inventory.getItemInOffHand())
        ));

        inventory.clear();
        inventory.setArmorContents(new ItemStack[4]);
        inventory.setItemInOffHand(null);

        inventory.setItem(SLOT_PUNISH, createTool(Material.GOLDEN_AXE, NAME_PUNISH));
        inventory.setItem(SLOT_FREEZE, createTool(Material.ICE, NAME_FREEZE));
        inventory.setItem(SLOT_INVSEE, createTool(Material.CHEST, NAME_INVSEE));
        inventory.setItem(SLOT_LEAVE, createTool(Material.BARRIER, NAME_LEAVE));
        enforceStaffLayout(player);

        player.setGameMode(GameMode.CREATIVE);
        saveData();
        player.sendMessage(StaffCoreMessage.of("Staff mode enabled."));
    }

    private void disableStaffMode(Player player, boolean notify) {
        UUID playerId = player.getUniqueId();
        GameMode previousMode = previousGameModes.remove(playerId);
        InventorySnapshot snapshot = inventorySnapshots.remove(playerId);

        if (previousMode != null) {
            player.setGameMode(previousMode);
        }

        PlayerInventory inventory = player.getInventory();
        inventory.clear();
        inventory.setArmorContents(new ItemStack[4]);
        inventory.setItemInOffHand(null);

        if (snapshot != null) {
            inventory.setStorageContents(cloneItemArray(snapshot.storageContents));
            inventory.setArmorContents(cloneItemArray(snapshot.armorContents));
            inventory.setItemInOffHand(cloneItem(snapshot.offHand));
        }

        if (notify) {
            player.sendMessage(StaffCoreMessage.of("Staff mode disabled."));
        }
        saveData();
    }

    public boolean isInStaffMode(Player player) {
        return previousGameModes.containsKey(player.getUniqueId());
    }

    public void restoreAllStaffModesOnShutdown() {
        // Restore inventory/mode for players still in staff mode before server saves player data.
        for (UUID uuid : new HashSet<>(previousGameModes.keySet())) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null && player.isOnline()) {
                disableStaffMode(player, false);
            } else {
                previousGameModes.remove(uuid);
                inventorySnapshots.remove(uuid);
            }
        }
    }

    public void saveData() {
        YamlConfiguration cfg = new YamlConfiguration();
        for (Map.Entry<UUID, GameMode> entry : previousGameModes.entrySet()) {
            UUID uuid = entry.getKey();
            InventorySnapshot snapshot = inventorySnapshots.get(uuid);
            if (snapshot == null) {
                continue;
            }

            String path = "players." + uuid;
            cfg.set(path + ".previousGameMode", entry.getValue().name());
            cfg.set(path + ".storage", cloneItemArray(snapshot.storageContents));
            cfg.set(path + ".armor", cloneItemArray(snapshot.armorContents));
            cfg.set(path + ".offHand", cloneItem(snapshot.offHand));
        }

        try {
            if (!plugin.getDataFolder().exists()) {
                plugin.getDataFolder().mkdirs();
            }
            cfg.save(dataFile);
        } catch (IOException ex) {
            plugin.getLogger().warning("Failed to save staff mode data: " + ex.getMessage());
        }
    }

    private void loadData() {
        if (!dataFile.exists()) {
            return;
        }

        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(dataFile);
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
            String gmName = cfg.getString(base + ".previousGameMode");
            GameMode previousMode;
            try {
                previousMode = gmName == null ? GameMode.SURVIVAL : GameMode.valueOf(gmName);
            } catch (IllegalArgumentException ignored) {
                previousMode = GameMode.SURVIVAL;
            }

            ItemStack[] storage = readItemArray(cfg.getList(base + ".storage"), 36);
            ItemStack[] armor = readItemArray(cfg.getList(base + ".armor"), 4);
            ItemStack offHand = cfg.getItemStack(base + ".offHand");

            previousGameModes.put(uuid, previousMode);
            inventorySnapshots.put(uuid, new InventorySnapshot(storage, armor, offHand));
        }
    }

    private ItemStack[] readItemArray(java.util.List<?> values, int size) {
        ItemStack[] result = new ItemStack[size];
        if (values == null) {
            return result;
        }
        int limit = Math.min(size, values.size());
        for (int i = 0; i < limit; i++) {
            Object value = values.get(i);
            if (value instanceof ItemStack item) {
                result[i] = item;
            }
        }
        return result;
    }

    private boolean isProtectedSlot(int slot) {
        return protectedSlots.contains(slot);
    }

    private void enforceStaffLayout(Player player) {
        PlayerInventory inventory = player.getInventory();

        ItemStack punish = inventory.getItem(SLOT_PUNISH);
        if (!isPunishTool(punish)) {
            inventory.setItem(SLOT_PUNISH, createTool(Material.GOLDEN_AXE, NAME_PUNISH));
        }

        ItemStack freeze = inventory.getItem(SLOT_FREEZE);
        if (!isFreezeTool(freeze)) {
            inventory.setItem(SLOT_FREEZE, createTool(Material.ICE, NAME_FREEZE));
        }

        ItemStack leave = inventory.getItem(SLOT_LEAVE);
        if (!isLeaveTool(leave)) {
            inventory.setItem(SLOT_LEAVE, createTool(Material.BARRIER, NAME_LEAVE));
        }

        ItemStack invSee = inventory.getItem(SLOT_INVSEE);
        if (!isInvSeeTool(invSee)) {
            inventory.setItem(SLOT_INVSEE, createTool(Material.CHEST, NAME_INVSEE));
        }

        ItemStack[] storage = inventory.getStorageContents();
        for (int i = 0; i < storage.length; i++) {
            if (!isProtectedSlot(i) && storage[i] != null && storage[i].getType() != Material.AIR) {
                storage[i] = null;
            }
        }
        inventory.setStorageContents(storage);

        inventory.setArmorContents(new ItemStack[4]);
        inventory.setItemInOffHand(null);
    }

    private ItemStack createTool(Material material, String name) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            item.setItemMeta(meta);
        }
        return item;
    }

    private boolean isPunishTool(ItemStack item) {
        return hasToolName(item, Material.GOLDEN_AXE, NAME_PUNISH);
    }

    private boolean isFreezeTool(ItemStack item) {
        return hasToolName(item, Material.ICE, NAME_FREEZE);
    }

    private boolean isLeaveTool(ItemStack item) {
        return hasToolName(item, Material.BARRIER, NAME_LEAVE);
    }

    private boolean isInvSeeTool(ItemStack item) {
        return hasToolName(item, Material.CHEST, NAME_INVSEE);
    }

    private boolean hasToolName(ItemStack item, Material material, String expectedName) {
        if (item == null || item.getType() != material || !item.hasItemMeta()) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        return meta != null && expectedName.equals(meta.getDisplayName());
    }

    private ItemStack[] cloneItemArray(ItemStack[] source) {
        if (source == null) {
            return null;
        }
        ItemStack[] cloned = new ItemStack[source.length];
        for (int i = 0; i < source.length; i++) {
            cloned[i] = cloneItem(source[i]);
        }
        return cloned;
    }

    private ItemStack cloneItem(ItemStack item) {
        return item == null ? null : item.clone();
    }

    private static final class InventorySnapshot {
        private final ItemStack[] storageContents;
        private final ItemStack[] armorContents;
        private final ItemStack offHand;

        private InventorySnapshot(ItemStack[] storageContents, ItemStack[] armorContents, ItemStack offHand) {
            this.storageContents = storageContents;
            this.armorContents = armorContents;
            this.offHand = offHand;
        }
    }
}
