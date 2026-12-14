package com.lexaria.shop;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.util.List;
import java.util.Map;

public class LexariaShop extends JavaPlugin implements Listener {
    private static final int BACK_SLOT = 26;
    private static final int MAX_ITEMS = 26;
    private static final String PREFIX = "&8[&6LexariaShop&8] &r";
    private static final String ADMIN_PERM = "lexariashop.admin";
    private Economy economy;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        if (!setupEconomy()) {
            getLogger().severe("Vault ekonomi sağlayıcısı bulunamadı! LexariaShop devre dışı bırakılıyor.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        getServer().getPluginManager().registerEvents(this, this);
        getLogger().info("LexariaShop aktif!");
    }

    private boolean setupEconomy() {
        if (getServer().getPluginManager().getPlugin("Vault") == null) {
            return false;
        }
        RegisteredServiceProvider<Economy> provider =
                getServer().getServicesManager().getRegistration(Economy.class);
        if (provider == null) {
            return false;
        }
        economy = provider.getProvider();
        return economy != null;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("Bu komut sadece oyuncular içindir.");
                return true;
            }
            openMain(player);
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "reload" -> handleReload(sender);
            case "gui" -> handleGui(sender, args);
            default -> sendHelp(sender);
        }
        return true;
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage(color(PREFIX + "&e/lshop &7- Marketi açar"));
        sender.sendMessage(color(PREFIX + "&e/lshop reload &7- Config'i yeniden yükler"));
        sender.sendMessage(color(PREFIX + "&e/lshop gui &7- Kategori yerleşimini gösterir"));
        sender.sendMessage(color(PREFIX + "&e/lshop gui <kategori> <slot> &7- Kategoriyi taşır"));
    }

    private void handleReload(CommandSender sender) {
        if (!sender.hasPermission(ADMIN_PERM)) {
            sender.sendMessage(color(PREFIX + "&cBu komut için yetkin yok."));
            return;
        }
        reloadConfig();
        sender.sendMessage(color(PREFIX + "&aConfig yeniden yüklendi."));
    }

    private void handleGui(CommandSender sender, String[] args) {
        if (!sender.hasPermission(ADMIN_PERM)) {
            sender.sendMessage(color(PREFIX + "&cBu komut için yetkin yok."));
            return;
        }

        ConfigurationSection cats = getConfig().getConfigurationSection("categories");
        if (cats == null) {
            sender.sendMessage(color(PREFIX + "&cConfig'te kategori bulunamadı."));
            return;
        }

        if (args.length == 1) {
            sender.sendMessage(color(PREFIX + "&eMevcut düzen:"));
            for (String key : cats.getKeys(false)) {
                sender.sendMessage(color("&7- &f" + key + " &7→ slot &e" + cats.getInt(key + ".slot")));
            }
            sender.sendMessage(color("&7Kullanım: &f/lshop gui <kategori> <slot 0-25>"));
            return;
        }

        if (args.length != 3) {
            sender.sendMessage(color(PREFIX + "&cKullanım: /lshop gui <kategori> <slot>"));
            return;
        }

        String key = args[1].toLowerCase();
        if (!cats.contains(key)) {
            sender.sendMessage(color(PREFIX + "&cKategori bulunamadı: &f" + key));
            return;
        }

        int newSlot;
        try {
            newSlot = Integer.parseInt(args[2]);
        } catch (NumberFormatException ex) {
            sender.sendMessage(color(PREFIX + "&cSlot bir sayı olmalı."));
            return;
        }

        if (newSlot < 0 || newSlot >= BACK_SLOT) {
            sender.sendMessage(color(PREFIX + "&cSlot 0-25 arasında olmalı (26 geri butonu için ayrılmış)."));
            return;
        }

        int oldSlot = cats.getInt(key + ".slot");
        String swapped = null;
        for (String other : cats.getKeys(false)) {
            if (!other.equals(key) && cats.getInt(other + ".slot", -1) == newSlot) {
                getConfig().set("categories." + other + ".slot", oldSlot);
                swapped = other;
                break;
            }
        }

        getConfig().set("categories." + key + ".slot", newSlot);
        saveConfig();
        reloadConfig();

        sender.sendMessage(color(PREFIX + "&a" + key + " kategorisi slot &e" + newSlot + " &aolarak ayarlandı."));
        if (swapped != null) {
            sender.sendMessage(color(PREFIX + "&7" + swapped + " kategorisi slot &e" + oldSlot + " &7değerine taşındı."));
        }
    }

    private void openMain(Player player) {
        ConfigurationSection cats = getConfig().getConfigurationSection("categories");
        if (cats == null) {
            return;
        }

        Inventory inv = Bukkit.createInventory(new MarketHolder("main", ""), 27, color("&8LexariaShop"));
        for (String key : cats.getKeys(false)) {
            ConfigurationSection c = cats.getConfigurationSection(key);
            if (c == null) {
                continue;
            }
            Material icon = matchOr(c.getString("icon"), Material.STONE);
            inv.setItem(c.getInt("slot"), named(icon, c.getString("title", key)));
        }
        player.openInventory(inv);
    }

    private void openCategory(Player player, String key) {
        String path = "categories." + key;
        Inventory inv = Bukkit.createInventory(new MarketHolder("category", key), 27,
                color(getConfig().getString(path + ".title", key)));

        List<Map<?, ?>> items = getConfig().getMapList(path + ".items");
        for (int i = 0; i < Math.min(items.size(), MAX_ITEMS); i++) {
            Map<?, ?> m = items.get(i);
            Material mat = matchOr(str(m.get("material"), null), null);
            if (mat == null) {
                continue;
            }

            int amount = parseInt(str(m.get("amount"), "1"), 1);
            amount = Math.max(1, Math.min(amount, mat.getMaxStackSize()));
            String price = str(m.get("price"), "0");

            ItemStack item = new ItemStack(mat);
            ItemMeta meta = item.getItemMeta();
            meta.displayName(color("&f" + mat.name()));
            meta.lore(List.of(
                    color("&7Miktar: &f" + amount),
                    color("&7Fiyat: &a" + price + "$"),
                    color("&eSatın almak için tıkla")
            ));
            item.setItemMeta(meta);
            inv.setItem(i, item);
        }

        inv.setItem(BACK_SLOT, named(Material.ARROW, "&cGeri"));
        player.openInventory(inv);
    }

    private void buy(Player player, String key, int index) {
        List<Map<?, ?>> items = getConfig().getMapList("categories." + key + ".items");
        if (index >= items.size()) {
            return;
        }

        Map<?, ?> m = items.get(index);
        Material mat = matchOr(str(m.get("material"), null), null);
        if (mat == null) {
            return;
        }

        int amount = parseInt(str(m.get("amount"), "1"), 1);
        amount = Math.max(1, Math.min(amount, mat.getMaxStackSize()));

        double price;
        try {
            price = Double.parseDouble(str(m.get("price"), "0"));
        } catch (NumberFormatException ex) {
            player.sendMessage(color(PREFIX + "&cÜrün fiyatı geçersiz."));
            return;
        }
        if (price < 0) {
            player.sendMessage(color(PREFIX + "&cÜrün fiyatı geçersiz."));
            return;
        }

        try {
            if (!economy.has(player, price)) {
                player.sendMessage(color(PREFIX + "&cYetersiz bakiye!"));
                return;
            }
            if (!economy.withdrawPlayer(player, price).transactionSuccess()) {
                player.sendMessage(color(PREFIX + "&cBakiye işlemi gerçekleştirilemedi."));
                return;
            }
        } catch (Exception ex) {
            player.sendMessage(color(PREFIX + "&cEkonomi hatası, yetkililere bildir."));
            getLogger().warning("Ekonomi hatası: " + ex.getMessage());
            return;
        }

        Map<Integer, ItemStack> leftover = player.getInventory().addItem(new ItemStack(mat, amount));
        leftover.values().forEach(item -> player.getWorld().dropItemNaturally(player.getLocation(), item));

        player.sendMessage(color(PREFIX + "&a" + amount + "x " + mat.name()
                + " satın alındı! &7(-" + price + "$)"));
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof MarketHolder holder)) {
            return;
        }
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (event.getClickedInventory() == null || event.getClickedInventory() != event.getInventory()) {
            return;
        }

        int slot = event.getSlot();
        if (holder.type.equals("main")) {
            ConfigurationSection cats = getConfig().getConfigurationSection("categories");
            if (cats == null) {
                return;
            }
            for (String key : cats.getKeys(false)) {
                if (cats.getInt(key + ".slot", -1) == slot) {
                    openCategory(player, key);
                    return;
                }
            }
            return;
        }

        if (slot == BACK_SLOT) {
            openMain(player);
            return;
        }
        if (slot < MAX_ITEMS) {
            buy(player, holder.key, slot);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof MarketHolder) {
            event.setCancelled(true);
        }
    }

    private ItemStack named(Material mat, String title) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(color(title));
        stack.setItemMeta(meta);
        return stack;
    }

    private static Component color(String s) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(s)
                .decoration(TextDecoration.ITALIC, false);
    }

    private static Material matchOr(String name, Material def) {
        if (name == null) {
            return def;
        }
        Material m = Material.matchMaterial(name);
        return m == null ? def : m;
    }

    private static int parseInt(String value, int def) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ex) {
            return def;
        }
    }

    private static String str(Object o, String def) {
        return o == null ? def : String.valueOf(o);
    }

    private static class MarketHolder implements InventoryHolder {
        private final String type;
        private final String key;

        MarketHolder(String type, String key) {
            this.type = type;
            this.key = key;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }
}
