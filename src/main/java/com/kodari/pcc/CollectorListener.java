package com.kodari.pcc;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.inventory.ItemStack;
import java.util.Iterator;

final class CollectorListener implements Listener {
    private final PersonalChunkCollector plugin;
    private final CollectorStore store;
    CollectorListener(PersonalChunkCollector plugin, CollectorStore store) { this.plugin = plugin; this.store = store; }
    private boolean enabled(String key) { return plugin.getConfig().getBoolean("collection." + key, true); }
    private boolean chest(Block block) { String name = block.getType().name(); return name.equals("CHEST") || name.equals("TRAPPED_CHEST"); }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void place(BlockPlaceEvent event) {
        Block block = event.getBlockPlaced();
        int[][] offsets = {{1,0},{-1,0},{0,1},{0,-1}};
        if (chest(block)) for (int[] offset : offsets) {
            Block neighbor = block.getRelative(offset[0], 0, offset[1]);
            if ((plugin.isCollector(event.getItemInHand()) && chest(neighbor)) || store.at(neighbor.getLocation()) != null) {
                event.setCancelled(true); plugin.send(event.getPlayer(), "chest-adjacent"); return;
            }
        }
        if (!plugin.isCollector(event.getItemInHand())) return;
        Collector c = plugin.collectorFromItem(event.getItemInHand(), block.getLocation(), event.getPlayer().getUniqueId());
        if (c == null) { event.setCancelled(true); plugin.send(event.getPlayer(), "no-permission"); return; }
        if (store.sameChunk(c)) { event.setCancelled(true); plugin.send(event.getPlayer(), "overlap"); return; }
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void placed(BlockPlaceEvent event) {
        if (!plugin.isCollector(event.getItemInHand())) return;
        Collector c = plugin.collectorFromItem(event.getItemInHand(), event.getBlockPlaced().getLocation(), event.getPlayer().getUniqueId());
        if (c == null) return;
        store.add(c);
        plugin.send(event.getPlayer(), "placed");
    }
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void interact(PlayerInteractEvent event) {
        if (event.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null) return;
        Collector c = store.at(event.getClickedBlock().getLocation());
        if (c == null) return;
        event.setCancelled(true);
        if (event.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) return;
        if (!c.owner.equals(event.getPlayer().getUniqueId())) { plugin.send(event.getPlayer(), "no-permission"); return; }
        Menus.open(plugin, event.getPlayer(), c, "main", 0);
    }
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void breakBlock(BlockBreakEvent event) {
        Collector c = store.at(event.getBlock().getLocation());
        if (c != null) {
            if (!c.owner.equals(event.getPlayer().getUniqueId())) { event.setCancelled(true); plugin.send(event.getPlayer(), "no-permission"); return; }
            if (!c.items.isEmpty() || c.exp > 0) { event.setCancelled(true); plugin.send(event.getPlayer(), "empty-first"); return; }
            event.setDropItems(false); event.setExpToDrop(0);
            return;
        }
        c = store.forOwner(event.getPlayer().getUniqueId(), event.getBlock().getLocation());
        if (c != null && enabled("block-exp") && event.getExpToDrop() > 0) {
            int added = c.addExp(event.getExpToDrop(), plugin.expCapacity(c)); event.setExpToDrop(event.getExpToDrop() - added); if (added > 0) store.save();
        }
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void broken(BlockBreakEvent event) {
        Collector c = store.at(event.getBlock().getLocation());
        if (c == null) return;
        store.remove(c);
        event.getBlock().getWorld().dropItemNaturally(event.getBlock().getLocation(), plugin.collectorItem(c));
    }
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void drops(BlockDropItemEvent event) {
        if (!enabled("block-items")) return;
        Collector c = store.forOwner(event.getPlayer().getUniqueId(), event.getBlock().getLocation());
        if (c == null) return;
        boolean changed = false;
        Iterator<Item> iterator = event.getItems().iterator();
        while (iterator.hasNext()) {
            Item item = iterator.next(); ItemStack stack = item.getItemStack(); int added = c.add(stack, plugin.storageCapacity(c));
            if (added > 0) { changed = true; if (added == stack.getAmount()) iterator.remove(); else { stack.setAmount(stack.getAmount() - added); item.setItemStack(stack); } }
        }
        if (changed) store.save();
    }
    @EventHandler(priority = EventPriority.HIGH)
    public void death(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller(); if (killer == null) return;
        Collector c = store.forOwner(killer.getUniqueId(), event.getEntity().getLocation()); if (c == null) return;
        boolean changed = false;
        Iterator<ItemStack> iterator = event.getDrops().iterator();
        while (iterator.hasNext()) {
            ItemStack item = iterator.next(); int added = enabled("mob-items") ? c.add(item, plugin.storageCapacity(c)) : 0;
            if (added > 0) { changed = true; if (added == item.getAmount()) iterator.remove(); else item.setAmount(item.getAmount() - added); }
        }
        int added = enabled("mob-exp") ? c.addExp(event.getDroppedExp(), plugin.expCapacity(c)) : 0; event.setDroppedExp(event.getDroppedExp() - added);
        if (changed || added > 0) store.save();
    }
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void fish(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH || !(event.getCaught() instanceof Item item)) return;
        Collector c = store.forOwner(event.getPlayer().getUniqueId(), item.getLocation()); if (c == null) return;
        ItemStack stack = item.getItemStack(); int added = enabled("fishing-items") ? c.add(stack, plugin.storageCapacity(c)) : 0;
        if (added == stack.getAmount()) item.remove(); else if (added > 0) { stack.setAmount(stack.getAmount() - added); item.setItemStack(stack); }
        int exp = enabled("fishing-exp") ? c.addExp(event.getExpToDrop(), plugin.expCapacity(c)) : 0; event.setExpToDrop(event.getExpToDrop() - exp);
        if (added > 0 || exp > 0) store.save();
    }
    @EventHandler(ignoreCancelled = true) public void explode(EntityExplodeEvent event) { event.blockList().removeIf(b -> store.at(b.getLocation()) != null); }
    @EventHandler(ignoreCancelled = true) public void explode(BlockExplodeEvent event) { event.blockList().removeIf(b -> store.at(b.getLocation()) != null); }
    @EventHandler(ignoreCancelled = true) public void burn(BlockBurnEvent event) { if (store.at(event.getBlock().getLocation()) != null) event.setCancelled(true); }
    @EventHandler(ignoreCancelled = true) public void extend(BlockPistonExtendEvent event) { if (event.getBlocks().stream().anyMatch(b -> store.at(b.getLocation()) != null)) event.setCancelled(true); }
    @EventHandler(ignoreCancelled = true) public void retract(BlockPistonRetractEvent event) { if (event.getBlocks().stream().anyMatch(b -> store.at(b.getLocation()) != null)) event.setCancelled(true); }
    @EventHandler(ignoreCancelled = true) public void moveItem(InventoryMoveItemEvent event) {
        Collector source = event.getSource().getLocation() == null ? null : store.at(event.getSource().getLocation());
        Collector destination = event.getDestination().getLocation() == null ? null : store.at(event.getDestination().getLocation());
        if (source == null && destination == null) return;
        event.setCancelled(true);
        if (source != null || destination == null) return;
        ItemStack item = event.getItem().clone();
        int added = destination.add(item, plugin.storageCapacity(destination), false);
        if (added > 0) {
            item.setAmount(added);
            event.getSource().removeItem(item);
            store.save();
        }
    }
    @EventHandler public void loadWorld(WorldLoadEvent event) { store.load(); store.refreshLoaded(); }
    @EventHandler public void load(ChunkLoadEvent event) { store.refreshChunk(event.getWorld(), event.getChunk().getX(), event.getChunk().getZ()); }
    @EventHandler public void unload(ChunkUnloadEvent event) { store.unloadChunk(event.getWorld(), event.getChunk().getX(), event.getChunk().getZ()); }
}