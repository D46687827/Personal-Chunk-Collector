package com.kodari.pcc;

import org.bukkit.Location;
import org.bukkit.inventory.ItemStack;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class Collector {
    final Location location;
    final UUID owner;
    final List<ItemStack> items = new ArrayList<>();
    final List<ItemStack> filter = new ArrayList<>();
    int storage = 1, radius = 1, active = 1, desiredRadius = 1, expLevel = 1, filterLevel = 1, exp = 0;
    boolean whitelist = false;

    Collector(Location location, UUID owner) { this.location = location; this.owner = owner; }
    boolean contains(Location at, int size) {
        if (at.getWorld() == null || !at.getWorld().equals(location.getWorld())) return false;
        int minX = location.getBlockX() >> 4, minZ = location.getBlockZ() >> 4;
        minX -= (size - 1) / 2; minZ -= (size - 1) / 2;
        int x = at.getBlockX() >> 4, z = at.getBlockZ() >> 4;
        return x >= minX && x < minX + size && z >= minZ && z < minZ + size;
    }
    boolean overlaps(Collector other, int size, int otherSize) {
        if (!location.getWorld().equals(other.location.getWorld())) return false;
        int x = (location.getBlockX() >> 4) - (size - 1) / 2;
        int z = (location.getBlockZ() >> 4) - (size - 1) / 2;
        int ox = (other.location.getBlockX() >> 4) - (otherSize - 1) / 2;
        int oz = (other.location.getBlockZ() >> 4) - (otherSize - 1) / 2;
        return x < ox + otherSize && ox < x + size && z < oz + otherSize && oz < z + size;
    }
    boolean accepts(ItemStack item) {
        boolean found = filter.stream().anyMatch(f -> f != null && f.isSimilar(item));
        return whitelist == found;
    }
    int add(ItemStack source, int capacity) {
        return add(source, capacity, true);
    }
    int add(ItemStack source, int capacity, boolean useFilter) {
        if (source == null || source.getType().isAir() || source.getAmount() <= 0 || (useFilter && !accepts(source))) return 0;
        long stored = items.stream().mapToLong(ItemStack::getAmount).sum();
        int remaining = (int) Math.min(source.getAmount(), Math.max(0L, (long) capacity - stored));
        int accepted = remaining;
        for (ItemStack item : items) {
            if (remaining == 0) break;
            if (item.isSimilar(source)) {
                int move = Math.min(remaining, item.getMaxStackSize() - item.getAmount());
                item.setAmount(item.getAmount() + move); remaining -= move;
                if (remaining == 0) break;
            }
        }
        while (remaining > 0) {
            int move = Math.min(remaining, source.getMaxStackSize());
            ItemStack copy = source.clone(); copy.setAmount(move); items.add(copy); remaining -= move;
        }
        return accepted - remaining;
    }
    int addExp(int amount, int capacity) {
        int added = Math.min(Math.max(0, amount), Math.max(0, capacity - exp));
        exp += added; return added;
    }
}