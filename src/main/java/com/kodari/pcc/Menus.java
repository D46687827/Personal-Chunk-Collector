package com.kodari.pcc;

import org.bukkit.Bukkit;
import org.bukkit.Material;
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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

final class Menus implements Listener {
    private final PersonalChunkCollector plugin;
    private final CollectorStore store;
    Menus(PersonalChunkCollector plugin, CollectorStore store) { this.plugin = plugin; this.store = store; }

    private static final class Holder implements InventoryHolder {
        final Collector collector;
        final String type;
        final int page;
        Inventory inventory;
        Holder(Collector collector, String type, int page) { this.collector = collector; this.type = type; this.page = page; }
        @Override public Inventory getInventory() { return inventory; }
    }
    private static ItemStack icon(String material, String name, String... lore) {
        Material type = Material.matchMaterial(material);
        if (type == null) type = Material.matchMaterial("PAPER");
        ItemStack item = new ItemStack(type);
        ItemMeta meta = item.getItemMeta(); meta.setDisplayName(PersonalChunkCollector.color(name));
        List<String> lines = new ArrayList<>(); for (String line : lore) lines.add(PersonalChunkCollector.color(line));
        meta.setLore(lines); item.setItemMeta(meta); return item;
    }
    static void open(PersonalChunkCollector plugin, Player player, Collector c, String type, int page) {
        Holder h = new Holder(c, type, page);
        int size = type.equals("storage") ? 54 : type.equals("filter") ? c.filterLevel * 9 : 27;
        String title = PersonalChunkCollector.color(plugin.getConfig().getString("titles." + type, "&8Collector"));
        h.inventory = Bukkit.createInventory(h, size, title);
        Inventory inv = h.inventory;
        switch (type) {
            case "main" -> {
                inv.setItem(10, icon("CHEST", "&bStorage", "&7Open collected items"));
                inv.setItem(12, icon("EXPERIENCE_BOTTLE", "&aExperience", "&7Stored: &f" + c.exp + " points"));
                inv.setItem(14, icon("ANVIL", "&eUpgrades", "&7Improve your collector"));
                inv.setItem(16, icon("COMPARATOR", "&dSettings", "&7Radius and item filters"));
            }
            case "storage" -> {
                int start = page * 45;
                for (int i = 0; i < 45 && start + i < c.items.size(); i++) inv.setItem(i, c.items.get(start + i).clone());
                if (page > 0) inv.setItem(45, icon("ARROW", "&ePrevious page"));
                inv.setItem(49, icon("HOPPER", "&aCollect all", "&7Moves as much as fits into your inventory."));
                inv.setItem(50, icon("BARRIER", "&cBack"));
                int pages = Math.max(1, (Math.max(plugin.storageCapacity(c), c.items.size()) + 44) / 45);
                if (page + 1 < pages) inv.setItem(53, icon("ARROW", "&eNext page", "&7Page " + (page + 2) + "/" + pages));
            }
            case "exp" -> {
                inv.setItem(4, icon("EXPERIENCE_BOTTLE", "&aStored experience", "&7" + c.exp + " / " + plugin.expCapacity(c) + " points"));
                inv.setItem(10, icon("LIME_DYE", "&aWithdraw 1 level", "&7Withdraw enough points for your next level."));
                inv.setItem(13, icon("GREEN_DYE", "&aWithdraw 10 levels", "&7Withdraw enough points for your next 10 levels."));
                inv.setItem(16, icon("EMERALD", "&aWithdraw all", "&7Withdraw all stored points."));
                inv.setItem(22, icon("BARRIER", "&cBack"));
            }
            case "upgrades" -> {
                inv.setItem(10, upgradeIcon(plugin, "storage", c.storage, "CHEST", "Storage", plugin.maxLevel("storage")));
                inv.setItem(12, upgradeIcon(plugin, "radius", c.radius, "MAP", "Radius", plugin.maxLevel("radius")));
                inv.setItem(14, upgradeIcon(plugin, "exp", c.expLevel, "EXPERIENCE_BOTTLE", "Experience", plugin.maxLevel("exp")));
                inv.setItem(16, upgradeIcon(plugin, "filter", c.filterLevel, "HOPPER", "Filter slots", plugin.maxLevel("filter")));
                inv.setItem(22, icon("BARRIER", "&cBack"));
            }
            case "settings" -> {
                inv.setItem(10, icon("MAP", "&bActive radius: " + c.active + "x" + c.active, "&7Left click to increase; right click to decrease.", "&7Unlocked: " + c.radius + "x" + c.radius));
                inv.setItem(13, icon("COMPARATOR", "&eFilter mode: " + (c.whitelist ? "Whitelist" : "Blacklist"), "&7Click to toggle."));
                inv.setItem(16, icon("HOPPER", "&dEdit filter", "&7Click with an item on your cursor to add a ghost.", "&7Click a ghost to remove it."));
                inv.setItem(22, icon("BARRIER", "&cBack"));
            }
            case "filter" -> { for (int i = 0; i < c.filter.size() && i < size; i++) inv.setItem(i, c.filter.get(i).clone()); }
            default -> { }
        }
        player.openInventory(inv);
    }
    private static ItemStack upgradeIcon(PersonalChunkCollector plugin, String key, int level, String material, String name, int max) {
        long price = plugin.upgradeCost(key, level);
        String cost = level >= max ? "&eMaximum level" : "&7Next cost: &f" + price + " " + plugin.getConfig().getString("upgrades." + key + ".material", "DIAMOND");
        String current = upgradeValue(plugin, key, level);
        String next = upgradeValue(plugin, key, Math.min(max, level + 1));
        return icon(material, "&b" + name + " &7(level " + level + ")", "&7Saat ini &f" + current + " &8→ &a" + next, cost);
    }
    private static String upgradeValue(PersonalChunkCollector plugin, String key, int level) {
        return switch (key) {
            case "storage" -> Math.min(4096L, (long) Math.max(0, plugin.getConfig().getInt("storage-capacity-per-level", 1024)) * level) + " items";
            case "exp" -> Math.min(5000L, (long) Math.max(0, plugin.getConfig().getInt("exp-capacity-per-level", 1000)) * level) + " EXP";
            case "filter" -> (level * 9) + " slots";
            default -> level + "x" + level + " chunks";
        };
    }
    @EventHandler public void drag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder && event.getRawSlots().stream().anyMatch(slot -> slot < event.getView().getTopInventory().getSize())) event.setCancelled(true);
    }
    @EventHandler public void click(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder h)) return;
        if (!(event.getWhoClicked() instanceof Player player)) return;
        Collector c = h.collector;
        if (!c.owner.equals(player.getUniqueId()) || store.at(c.location) != c) { event.setCancelled(true); player.closeInventory(); return; }
        int slot = event.getRawSlot();
        if (slot >= h.inventory.getSize()) {
            if (h.type.equals("storage") && event.isShiftClick()) {
                event.setCancelled(true);
                ItemStack item = event.getCurrentItem();
                int added = c.add(item, plugin.storageCapacity(c), false);
                if (added > 0) {
                    if (added == item.getAmount()) event.setCurrentItem(null); else item.setAmount(item.getAmount() - added);
                    store.save();
                    Bukkit.getScheduler().runTask(plugin, () -> open(plugin, player, c, "storage", h.page));
                }
                return;
            }
            if (event.isShiftClick() || event.getClick() == org.bukkit.event.inventory.ClickType.DOUBLE_CLICK || event.getClick() == org.bukkit.event.inventory.ClickType.CREATIVE) event.setCancelled(true);
            return;
        }
        event.setCancelled(true);
        if (slot < 0 || slot >= h.inventory.getSize()) return;
        switch (h.type) {
            case "main" -> {
                if (slot == 10) open(plugin, player, c, "storage", 0);
                else if (slot == 12) open(plugin, player, c, "exp", 0);
                else if (slot == 14) open(plugin, player, c, "upgrades", 0);
                else if (slot == 16) open(plugin, player, c, "settings", 0);
            }
            case "storage" -> {
                if (slot < 45) {
                    ItemStack cursor = event.getCursor();
                    if (cursor != null && !cursor.getType().isAir()) {
                        int added = c.add(cursor, plugin.storageCapacity(c), false);
                        if (added > 0) {
                            if (added == cursor.getAmount()) event.setCursor(null); else { ItemStack left = cursor.clone(); left.setAmount(cursor.getAmount() - added); event.setCursor(left); }
                            store.save(); Bukkit.getScheduler().runTask(plugin, () -> open(plugin, player, c, "storage", h.page));
                        }
                        return;
                    }
                    int index = h.page * 45 + slot;
                    if (index < c.items.size()) {
                        ItemStack item = c.items.get(index);
                        Map<Integer, ItemStack> leftovers = player.getInventory().addItem(item.clone());
                        if (leftovers.isEmpty()) c.items.remove(index); else c.items.set(index, leftovers.values().iterator().next());
                        store.save(); open(plugin, player, c, "storage", h.page);
                    }
                } else if (slot == 45 && h.page > 0) open(plugin, player, c, "storage", h.page - 1);
                else if (slot == 53 && h.page + 1 < (Math.max(plugin.storageCapacity(c), c.items.size()) + 44) / 45) open(plugin, player, c, "storage", h.page + 1);
                else if (slot == 50) open(plugin, player, c, "main", 0);
                else if (slot == 49) {
                    for (int i = 0; i < c.items.size();) {
                        Map<Integer, ItemStack> leftovers = player.getInventory().addItem(c.items.get(i).clone());
                        if (leftovers.isEmpty()) c.items.remove(i); else { c.items.set(i, leftovers.values().iterator().next()); i++; }
                    }
                    store.save(); open(plugin, player, c, "storage", h.page);
                }
            }
            case "exp" -> {
                if (slot == 22) { open(plugin, player, c, "main", 0); return; }
                if (slot != 10 && slot != 13 && slot != 16) return;
                int amount = slot == 16 ? c.exp : Math.min(c.exp, pointsForLevels(player, slot == 10 ? 1 : 10));
                c.exp -= amount; player.giveExp(amount); store.save(); open(plugin, player, c, "exp", 0);
            }
            case "upgrades" -> {
                if (slot == 22) { open(plugin, player, c, "main", 0); return; }
                String key = slot == 10 ? "storage" : slot == 12 ? "radius" : slot == 14 ? "exp" : slot == 16 ? "filter" : null;
                if (key != null) { upgrade(player, c, key); open(plugin, player, c, "upgrades", 0); }
            }
            case "settings" -> {
                if (slot == 22) { open(plugin, player, c, "main", 0); return; }
                if (slot == 16) { open(plugin, player, c, "filter", 0); return; }
                if (slot == 10) {
                    int next = event.isRightClick() ? Math.max(1, c.active - 1) : Math.min(c.radius, c.active + 1);
                    if (next > c.active && store.overlaps(c, next)) { plugin.send(player, "overlap"); return; }
                    c.active = next; c.desiredRadius = next; store.adjustRadii();
                }
                else if (slot == 13) c.whitelist = !c.whitelist; else return;
                store.save(); open(plugin, player, c, "settings", 0);
            }
            case "filter" -> {
                if (slot < c.filter.size()) c.filter.remove(slot);
                else {
                    ItemStack cursor = event.getCursor();
                    if (cursor == null || cursor.getType().isAir() || c.filter.size() >= h.inventory.getSize()) return;
                    ItemStack ghost = cursor.clone(); ghost.setAmount(1);
                    if (c.filter.stream().noneMatch(ghost::isSimilar)) c.filter.add(ghost);
                }
                store.save(); open(plugin, player, c, "filter", 0);
            }
            default -> { }
        }
    }
    private int pointsForLevels(Player player, int levels) {
        long total = 0;
        for (int i = 0; i < levels; i++) {
            long level = (long) player.getLevel() + i;
            long needed = level >= 30 ? 9 * level - 158 : level >= 15 ? 5 * level - 38 : 2 * level + 7;
            if (i == 0) needed = Math.max(0, needed - Math.round(player.getExp() * player.getExpToLevel()));
            total += needed;
            if (total >= Integer.MAX_VALUE) return Integer.MAX_VALUE;
        }
        return (int) total;
    }
    private void upgrade(Player player, Collector c, String key) {
        int level = switch (key) { case "storage" -> c.storage; case "radius" -> c.radius; case "exp" -> c.expLevel; default -> c.filterLevel; };
        int max = plugin.maxLevel(key);
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("upgrades." + key);
        if (level >= max) { plugin.send(player, "upgrade-max"); return; }
        if (key.equals("radius") && store.overlaps(c, level + 1)) { plugin.send(player, "overlap"); return; }
        String materialName = section == null ? "DIAMOND" : section.getString("material", "DIAMOND");
        Material material = Material.matchMaterial(materialName);
        long price = plugin.upgradeCost(key, level);
        if (material == null || material.isAir() || price < 0 || price > Integer.MAX_VALUE) { plugin.send(player, "invalid-cost"); return; }
        int cost = (int) price;
        ItemStack payment = new ItemStack(material);
        long count = Arrays.stream(player.getInventory().getStorageContents()).filter(item -> item != null && item.isSimilar(payment)).mapToLong(ItemStack::getAmount).sum();
        if (count < cost) { player.sendMessage(plugin.message("upgrade-cost").replace("{amount}", String.valueOf(cost)).replace("{material}", materialName)); return; }
        int remaining = cost;
        ItemStack[] contents = player.getInventory().getStorageContents();
        for (int i = 0; i < contents.length && remaining > 0; i++) {
            ItemStack item = contents[i]; if (item == null || !item.isSimilar(payment)) continue;
            int take = Math.min(remaining, item.getAmount()); remaining -= take;
            if (take == item.getAmount()) contents[i] = null; else item.setAmount(item.getAmount() - take);
        }
        player.getInventory().setStorageContents(contents);
        switch (key) { case "storage" -> c.storage++; case "radius" -> { c.radius++; c.active = c.radius; c.desiredRadius = c.radius; store.refresh(c); } case "exp" -> c.expLevel++; case "filter" -> c.filterLevel++; default -> { } }
        store.save(); plugin.send(player, "upgrade-success");
    }
}