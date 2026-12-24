package id.my.javrocksmp.vanilla.waystone;

import id.my.javrocksmp.vanilla.JavRockVanillaPlugin;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.io.IOException;
import java.util.*;

public final class WaystoneManager implements Listener {

    private final JavRockVanillaPlugin plugin;
    private final Map<String, Location> waystones = new LinkedHashMap<>();
    private final Map<String, String> waystoneNames = new HashMap<>();
    private final Map<UUID, Long> cooldowns = new HashMap<>();
    private final Map<UUID, List<ItemStack>> savedWaystones = new HashMap<>();
    private final Map<UUID, String> pendingRenameKey = new HashMap<>();
    private final NamespacedKey slotKeyKey;
    private File dataFile;

    public WaystoneManager(JavRockVanillaPlugin plugin) {
        this.plugin = plugin;
        this.dataFile = new File(plugin.getDataFolder(), "waystones.yml");
        this.slotKeyKey = new NamespacedKey(plugin, "waystone_slot_key");
    }

    public ItemStack createWaystoneItem() {
        ItemStack item = new ItemStack(Material.LODESTONE, 1);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("Waystone", NamedTextColor.LIGHT_PURPLE).decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text("Place to register a teleport point.", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                Component.text("Right-click to travel to other Waystones.", NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false)
        ));
        int cmd = plugin.getConfig().getInt("waystones.custom-model-data", 2001);
        meta.setCustomModelData(cmd);
        meta.getPersistentDataContainer().set(plugin.getWaystoneKey(), PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    public void registerRecipes() {
        if (!plugin.getConfig().getBoolean("waystones.enabled", true)) return;
        NamespacedKey key = new NamespacedKey(plugin, "waystone_craft");
        Bukkit.removeRecipe(key);
        ShapedRecipe recipe = new ShapedRecipe(key, createWaystoneItem());
        recipe.shape("EAE", "OLO", "EDE");
        recipe.setIngredient('E', Material.ENDER_PEARL);
        recipe.setIngredient('A', Material.AMETHYST_SHARD);
        recipe.setIngredient('O', Material.OBSIDIAN);
        recipe.setIngredient('L', Material.LODESTONE);
        recipe.setIngredient('D', Material.DIAMOND);
        Bukkit.addRecipe(recipe);
    }

    public void loadWaystones() {
        waystones.clear();
        waystoneNames.clear();
        if (!dataFile.exists()) return;
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(dataFile);
        for (String key : cfg.getKeys(false)) {
            if ("names".equals(key)) continue;
            Location loc = cfg.getLocation(key);
            if (loc != null && loc.getWorld() != null) {
                waystones.put(key, loc);
                String customName = cfg.getString("names." + key);
                if (customName != null && !customName.isBlank()) {
                    waystoneNames.put(key, customName);
                }
            }
        }
    }

    public void saveWaystones() {
        YamlConfiguration cfg = new YamlConfiguration();
        for (Map.Entry<String, Location> entry : waystones.entrySet()) {
            cfg.set(entry.getKey(), entry.getValue());
            String customName = waystoneNames.get(entry.getKey());
            if (customName != null && !customName.isBlank()) {
                cfg.set("names." + entry.getKey(), customName);
            }
        }
        try {
            cfg.save(dataFile);
        } catch (IOException e) {
            plugin.getLogger().warning("Failed saving waystones.yml: " + e.getMessage());
        }
    }

    private String locKey(Location loc) {
        return loc.getWorld().getName() + "_" + loc.getBlockX() + "_" + loc.getBlockY() + "_" + loc.getBlockZ();
    }

    private String defaultLabel(Location loc) {
        return loc.getWorld().getName() + " [" + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ() + "]";
    }

    private String displayNameFor(String key, Location loc) {
        String custom = waystoneNames.get(key);
        if (custom != null && !custom.isBlank()) {
            return custom;
        }
        return defaultLabel(loc);
    }

    @EventHandler
    public void onPlace(BlockPlaceEvent event) {
        ItemStack hand = event.getItemInHand();
        if (!hand.hasItemMeta()) return;
        if (!hand.getItemMeta().getPersistentDataContainer().has(plugin.getWaystoneKey(), PersistentDataType.BYTE)) return;
        Location loc = event.getBlockPlaced().getLocation().add(0.5, 1.0, 0.5);
        String key = locKey(event.getBlockPlaced().getLocation());
        waystones.put(key, loc);
        waystoneNames.putIfAbsent(key, defaultLabel(loc));
        saveWaystones();
        event.getPlayer().sendMessage("§dWaystone registered!");
    }

    @EventHandler
    public void onBreak(BlockBreakEvent event) {
        Block b = event.getBlock();
        String key = locKey(b.getLocation());
        if (waystones.remove(key) != null) {
            waystoneNames.remove(key);
            saveWaystones();
            event.getPlayer().sendMessage("§7Waystone removed.");
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null) return;
        String key = locKey(event.getClickedBlock().getLocation());
        if (!waystones.containsKey(key)) return;
        event.setCancelled(true);
        openWaystoneMenu(event.getPlayer(), key);
    }

    private void openWaystoneMenu(Player player, String currentKey) {
        Inventory gui = Bukkit.createInventory(null, 27, Component.text("Waystones", NamedTextColor.DARK_PURPLE));
        int slot = 0;
        for (Map.Entry<String, Location> entry : waystones.entrySet()) {
            if (slot >= 27) break;
            String key = entry.getKey();
            Location loc = entry.getValue();
            boolean isCurrent = key.equals(currentKey);

            ItemStack icon = new ItemStack(isCurrent ? Material.LODESTONE : Material.ENDER_EYE);
            ItemMeta meta = icon.getItemMeta();
            String label = displayNameFor(key, loc);
            meta.displayName(Component.text(label, isCurrent ? NamedTextColor.LIGHT_PURPLE : NamedTextColor.AQUA)
                    .decoration(TextDecoration.ITALIC, false));

            List<Component> lore = new ArrayList<>();
            lore.add(Component.text(defaultLabel(loc), NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
            if (isCurrent) {
                lore.add(Component.text("Waystone saat ini", NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false));
                lore.add(Component.text("Klik Kanan: Ganti / beri nama", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
            } else {
                lore.add(Component.text("Klik Kiri: Teleport", NamedTextColor.GREEN).decoration(TextDecoration.ITALIC, false));
                lore.add(Component.text("Klik Kanan: Ganti / beri nama", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
            }
            meta.lore(lore);
            meta.getPersistentDataContainer().set(slotKeyKey, PersistentDataType.STRING, key);
            icon.setItemMeta(meta);
            gui.setItem(slot++, icon);
        }
        player.openInventory(gui);
    }

    @EventHandler
    public void onGuiClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!event.getView().title().equals(Component.text("Waystones", NamedTextColor.DARK_PURPLE))) return;
        event.setCancelled(true);

        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType().isAir() || !clicked.hasItemMeta()) return;

        String targetKey = clicked.getItemMeta().getPersistentDataContainer().get(slotKeyKey, PersistentDataType.STRING);
        if (targetKey == null || !waystones.containsKey(targetKey)) return;

        Location loc = waystones.get(targetKey);
        if (loc == null || loc.getWorld() == null) return;

        // Klik Kanan -> Ganti / beri nama Waystone via chat
        if (event.isRightClick()) {
            pendingRenameKey.put(player.getUniqueId(), targetKey);
            player.closeInventory();
            player.sendMessage("§eKetik nama baru untuk Waystone di chat (atau ketik §ccancel §euntuk batal).");
            return;
        }

        // Klik Kiri -> Teleport ke Waystone
        if (!event.isLeftClick()) return;

        if (clicked.getType() == Material.LODESTONE) {
            player.sendMessage("§7Kamu sudah berada di Waystone ini.");
            return;
        }

        long cdMs = plugin.getConfig().getLong("waystones.teleport-cooldown-seconds", 5) * 1000L;
        long now = System.currentTimeMillis();
        if (cooldowns.containsKey(player.getUniqueId()) && now - cooldowns.get(player.getUniqueId()) < cdMs) {
            player.sendMessage("§cWaystone is on cooldown!");
            return;
        }

        cooldowns.put(player.getUniqueId(), now);
        player.closeInventory();
        player.teleport(loc);
        player.playSound(loc, Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 1f);
        player.sendMessage("§bTeleported to §f" + displayNameFor(targetKey, loc) + "§b!");
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChatRename(AsyncChatEvent event) {
        Player player = event.getPlayer();
        String targetKey = pendingRenameKey.get(player.getUniqueId());
        if (targetKey == null) return;

        event.setCancelled(true);
        String rawName = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();
        final String newName = rawName.length() > 32 ? rawName.substring(0, 32) : rawName;

        Bukkit.getScheduler().runTask(plugin, () -> {
            pendingRenameKey.remove(player.getUniqueId());

            if (newName.equalsIgnoreCase("cancel")) {
                player.sendMessage("§7Rename Waystone dibatalkan.");
                return;
            }

            if (newName.isEmpty()) {
                player.sendMessage("§cNama Waystone tidak boleh kosong.");
                return;
            }

            if (!waystones.containsKey(targetKey)) {
                player.sendMessage("§cWaystone tersebut sudah tidak ada.");
                return;
            }

            waystoneNames.put(targetKey, newName);
            saveWaystones();
            player.sendMessage("§aNama Waystone diubah menjadi §f" + newName + "§a!");
            openWaystoneMenu(player, targetKey);
        });
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        pendingRenameKey.remove(event.getPlayer().getUniqueId());
    }

    public boolean isWaystoneItem(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(plugin.getWaystoneKey(), PersistentDataType.BYTE);
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        // Jika world sudah memakai keepInventory true, tidak perlu memisahkan item lagi
        if (event.getKeepInventory()) return;

        Player player = event.getEntity();
        List<ItemStack> toKeep = new ArrayList<>();

        Iterator<ItemStack> it = event.getDrops().iterator();
        while (it.hasNext()) {
            ItemStack drop = it.next();
            if (isWaystoneItem(drop)) {
                toKeep.add(drop.clone());
                it.remove();
            }
        }

        if (!toKeep.isEmpty()) {
            savedWaystones.put(player.getUniqueId(), toKeep);
        }
    }

    @EventHandler
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        List<ItemStack> toReturn = savedWaystones.remove(player.getUniqueId());
        if (toReturn == null || toReturn.isEmpty()) return;

        Bukkit.getScheduler().runTask(plugin, () -> {
            for (ItemStack item : toReturn) {
                Map<Integer, ItemStack> overflow = player.getInventory().addItem(item);
                for (ItemStack rem : overflow.values()) {
                    player.getWorld().dropItemNaturally(player.getLocation(), rem);
                }
            }
            player.sendMessage("§dWaystone kamu tetap tersimpan di inventory!");
        });
    }
}
