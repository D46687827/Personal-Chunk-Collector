package com.kodari.pcc;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import java.io.File;

public final class PersonalChunkCollector extends JavaPlugin {
    private NamespacedKey itemKey;
    private YamlConfiguration messages;
    private CollectorStore store;

    @Override public void onEnable() {
        saveDefaultConfig();
        if (!new File(getDataFolder(), "messages.yml").exists()) saveResource("messages.yml", false);
        messages = YamlConfiguration.loadConfiguration(new File(getDataFolder(), "messages.yml"));
        itemKey = new NamespacedKey(this, "collector");
        store = new CollectorStore(this);
        store.load();
        Bukkit.getPluginManager().registerEvents(new CollectorListener(this, store), this);
        Bukkit.getPluginManager().registerEvents(new Menus(this, store), this);
        store.refreshLoaded();
        Bukkit.getScheduler().runTaskTimer(this, store::transferToHoppers, 8L, 8L);
    }

    @Override public void onDisable() {
        if (store != null) { store.save(); store.removeDisplays(); }
    }

    public static String color(String text) { return ChatColor.translateAlternateColorCodes('&', text == null ? "" : text); }
    public String message(String key) { return color(messages.getString("prefix", "") + messages.getString(key, key)); }
    public void send(CommandSender sender, String key) { sender.sendMessage(message(key)); }
    public int maxLevel(String key) {
        int limit = switch (key) { case "radius" -> 5; case "filter" -> 2; default -> 1000; };
        int fallback = switch (key) { case "storage" -> 4; case "filter" -> 2; default -> 5; };
        return Math.max(1, Math.min(limit, getConfig().getInt("upgrades." + key + ".max-level", fallback)));
    }
    public int storageCapacity(Collector c) {
        return (int) Math.min(4096L, (long) Math.max(0, getConfig().getInt("storage-capacity-per-level", 1024)) * c.storage);
    }
    public int expCapacity(Collector c) {
        return (int) Math.min(5000L, (long) Math.max(0, getConfig().getInt("exp-capacity-per-level", 1000)) * c.expLevel);
    }
    public long upgradeCost(String key, int level) {
        return (long) getConfig().getInt("upgrades." + key + ".base-cost", getConfig().getInt("upgrades.base-cost", 256)) * level;
    }
    public NamespacedKey itemKey() { return itemKey; }
    public ItemStack collectorItem(int amount) {
        ItemStack item = new ItemStack(Material.matchMaterial("CHEST"), amount);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color(getConfig().getString("collector-name", "&bPersonal Chunk Collector")));
        meta.getPersistentDataContainer().set(itemKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }
    ItemStack collectorItem(Collector c) {
        ItemStack item = collectorItem(1);
        ItemMeta meta = item.getItemMeta();
        YamlConfiguration saved = new YamlConfiguration();
        saved.set("owner", c.owner.toString());
        saved.set("storage", c.storage); saved.set("radius", c.radius); saved.set("active", c.desiredRadius);
        saved.set("exp-level", c.expLevel); saved.set("filter-level", c.filterLevel);
        saved.set("whitelist", c.whitelist); saved.set("filter", c.filter);
        meta.getPersistentDataContainer().set(new NamespacedKey(this, "collector-data"), PersistentDataType.STRING, saved.saveToString());
        meta.setLore(java.util.List.of(color("&7Storage level: &f" + c.storage), color("&7Radius level: &f" + c.radius), color("&7EXP level: &f" + c.expLevel), color("&7Filter level: &f" + c.filterLevel)));
        item.setItemMeta(meta);
        return item;
    }
    Collector collectorFromItem(ItemStack item, org.bukkit.Location location, java.util.UUID owner) {
        Collector c = new Collector(location, owner);
        String encoded = item.getItemMeta().getPersistentDataContainer().get(new NamespacedKey(this, "collector-data"), PersistentDataType.STRING);
        if (encoded == null) return c;
        YamlConfiguration saved = new YamlConfiguration();
        try { saved.loadFromString(encoded); } catch (org.bukkit.configuration.InvalidConfigurationException ex) { return null; }
        if (!owner.toString().equals(saved.getString("owner"))) return null;
        c.storage = Math.max(1, saved.getInt("storage", 1));
        c.radius = Math.max(1, Math.min(5, saved.getInt("radius", 1)));
        c.active = Math.max(1, Math.min(c.radius, saved.getInt("active", 1)));
        c.desiredRadius = c.active;
        c.expLevel = Math.max(1, saved.getInt("exp-level", 1));
        c.filterLevel = Math.max(1, Math.min(2, saved.getInt("filter-level", 1)));
        c.whitelist = saved.getBoolean("whitelist", false);
        for (Object value : saved.getList("filter", java.util.List.of())) if (value instanceof ItemStack stack && c.filter.size() < c.filterLevel * 9) c.filter.add(stack);
        return c;
    }
    public boolean isCollector(ItemStack item) {
        return item != null && item.hasItemMeta() && item.getItemMeta().getPersistentDataContainer().has(itemKey, PersistentDataType.BYTE);
    }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("pcc.admin")) { send(sender, "no-permission"); return true; }
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            reloadConfig();
            messages = YamlConfiguration.loadConfiguration(new File(getDataFolder(), "messages.yml"));
            store.refreshLoaded();
            send(sender, "reloaded"); return true;
        }
        if (args.length < 2 || args.length > 3 || !args[0].equalsIgnoreCase("give")) return false;
        Player player = Bukkit.getPlayerExact(args[1]);
        if (player == null) { send(sender, "player-offline"); return true; }
        int amount = 1;
        try { if (args.length == 3) amount = Integer.parseInt(args[2]); }
        catch (NumberFormatException ex) { send(sender, "invalid-amount"); return true; }
        if (amount < 1 || amount > 2304) { send(sender, "amount-range"); return true; }
        while (amount > 0) {
            int count = Math.min(64, amount);
            for (ItemStack left : player.getInventory().addItem(collectorItem(count)).values()) player.getWorld().dropItemNaturally(player.getLocation(), left);
            amount -= count;
        }
        send(sender, "given"); return true;
    }
}