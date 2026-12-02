package com.kodari.pcc;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class CollectorStore {
    private final PersonalChunkCollector plugin;
    private final File file;
    private final List<Collector> collectors = new ArrayList<>();
    private final Map<Collector, TextDisplay> displays = new HashMap<>();
    private YamlConfiguration data;

    CollectorStore(PersonalChunkCollector plugin) { this.plugin = plugin; this.file = new File(plugin.getDataFolder(), "collectors.yml"); }
    void load() {
        data = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection root = data.getConfigurationSection("collectors");
        if (root == null) return;
        for (String key : root.getKeys(false)) {
            ConfigurationSection section = root.getConfigurationSection(key);
            if (section == null) continue;
            try {
                World world = Bukkit.getWorld(section.getString("world", ""));
                if (world == null) { plugin.getLogger().warning("World for collector " + key + " is not loaded; its saved data will be retained."); continue; }
                Collector c = new Collector(new Location(world, section.getInt("x"), section.getInt("y"), section.getInt("z")), UUID.fromString(section.getString("owner", "")));
                if (at(c.location) != null) continue;
                c.storage = Math.max(1, section.getInt("storage", 1));
                c.radius = Math.max(1, Math.min(5, section.getInt("radius", 1)));
                c.active = Math.max(1, Math.min(c.radius, section.getInt("active", 1)));
                c.desiredRadius = Math.max(1, Math.min(c.radius, section.getInt("desired-radius", c.active)));
                c.expLevel = Math.max(1, section.getInt("exp-level", 1));
                c.filterLevel = Math.max(1, Math.min(2, section.getInt("filter-level", 1)));
                c.exp = Math.max(0, section.getInt("exp", 0));
                c.whitelist = section.getBoolean("whitelist", false);
                for (Object item : section.getList("items", List.of())) if (item instanceof ItemStack stack) c.items.add(stack);
                for (Object item : section.getList("filter", List.of())) if (item instanceof ItemStack stack) c.filter.add(stack);
                collectors.add(c);
            } catch (RuntimeException ex) { plugin.getLogger().warning("Could not load collector " + key + ": " + ex.getMessage()); }
        }
    }
    String key(Collector c) { return c.location.getWorld().getUID() + ":" + c.location.getBlockX() + ":" + c.location.getBlockY() + ":" + c.location.getBlockZ(); }
    void save() {
        for (Collector c : collectors) {
            String path = "collectors." + key(c) + ".";
            data.set(path + "world", c.location.getWorld().getName());
            data.set(path + "x", c.location.getBlockX()); data.set(path + "y", c.location.getBlockY()); data.set(path + "z", c.location.getBlockZ());
            data.set(path + "owner", c.owner.toString()); data.set(path + "storage", c.storage); data.set(path + "radius", c.radius);
            data.set(path + "active", c.active); data.set(path + "desired-radius", c.desiredRadius); data.set(path + "exp-level", c.expLevel); data.set(path + "filter-level", c.filterLevel);
            data.set(path + "exp", c.exp); data.set(path + "whitelist", c.whitelist); data.set(path + "items", c.items); data.set(path + "filter", c.filter);
        }
        try { data.save(file); } catch (IOException ex) { plugin.getLogger().severe("Could not save collectors: " + ex.getMessage()); }
    }
    void add(Collector c) {
        for (Collector other : collectors) while (other.active > 1 && other.overlaps(c, other.active, 1)) other.active--;
        c.active = 1; collectors.add(c); adjustRadii(); save();
    }
    void remove(Collector c) { collectors.remove(c); data.set("collectors." + key(c), null); removeDisplay(c); adjustRadii(); save(); }
    Collector at(Location location) {
        for (Collector c : collectors) if (c.location.equals(location.getBlock().getLocation())) return c;
        return null;
    }
    Collector forOwner(UUID owner, Location location) {
        for (Collector c : collectors) if (c.owner.equals(owner) && c.contains(location, c.active)) return c;
        return null;
    }
    boolean overlaps(Collector c, int size) {
        for (Collector other : collectors) if (other != c && c.overlaps(other, size, other.active)) return true;
        return false;
    }
    boolean sameChunk(Collector c) {
        for (Collector other : collectors) if (c.overlaps(other, 1, 1)) return true;
        return false;
    }
    void adjustRadii() {
        for (Collector c : collectors) {
            while (c.active > c.desiredRadius) c.active--;
            while (c.active < c.desiredRadius && !overlaps(c, c.active + 1)) c.active++;
            refresh(c);
        }
    }
    void refreshLoaded() { for (Collector c : collectors) refresh(c); }
    void transferToHoppers() {
        boolean changed = false;
        for (Collector c : collectors) {
            if (c.items.isEmpty() || !c.location.getWorld().isChunkLoaded(c.location.getBlockX() >> 4, c.location.getBlockZ() >> 4)) continue;
            org.bukkit.block.Block below = c.location.getBlock().getRelative(org.bukkit.block.BlockFace.DOWN);
            if (!(below.getState() instanceof org.bukkit.block.Hopper hopper) || !(below.getBlockData() instanceof org.bukkit.block.data.type.Hopper data) || !data.isEnabled()) continue;
            ItemStack item = c.items.get(0);
            ItemStack one = item.clone(); one.setAmount(1);
            if (!hopper.getInventory().addItem(one).isEmpty()) continue;
            if (item.getAmount() == 1) c.items.remove(0); else item.setAmount(item.getAmount() - 1);
            changed = true;
        }
        if (changed) save();
    }
    void refreshChunk(World world, int x, int z) {
        for (Collector c : collectors) if (c.location.getWorld().equals(world) && (c.location.getBlockX() >> 4) == x && (c.location.getBlockZ() >> 4) == z) refresh(c);
    }
    void unloadChunk(World world, int x, int z) {
        for (Collector c : collectors) if (c.location.getWorld().equals(world) && (c.location.getBlockX() >> 4) == x && (c.location.getBlockZ() >> 4) == z) removeDisplay(c);
    }
    void refresh(Collector c) {
        removeDisplay(c);
        if (!plugin.getConfig().getBoolean("hologram.enabled", true) || !c.location.getWorld().isChunkLoaded(c.location.getBlockX() >> 4, c.location.getBlockZ() >> 4)) return;
        String name = Bukkit.getOfflinePlayer(c.owner).getName();
        if (name == null) name = c.owner.toString();
        List<String> lines = new ArrayList<>();
        for (String line : plugin.getConfig().getStringList("hologram.lines")) lines.add(PersonalChunkCollector.color(line.replace("{owner}", name).replace("{radius}", String.valueOf(c.active))));
        TextDisplay display = c.location.getWorld().spawn(c.location.clone().add(0.5, 1.7, 0.5), TextDisplay.class, entity -> {
            entity.setText(String.join("\n", lines));
            entity.setBillboard(org.bukkit.entity.Display.Billboard.CENTER);
            entity.setPersistent(false);
        });
        displays.put(c, display);
    }
    void removeDisplay(Collector c) { TextDisplay display = displays.remove(c); if (display != null) display.remove(); }
    void removeDisplays() { for (TextDisplay display : displays.values()) display.remove(); displays.clear(); }
}