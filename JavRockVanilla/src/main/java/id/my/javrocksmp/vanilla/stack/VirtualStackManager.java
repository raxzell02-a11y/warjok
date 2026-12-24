package id.my.javrocksmp.vanilla.stack;

import id.my.javrocksmp.vanilla.JavRockVanillaPlugin;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;

public final class VirtualStackManager implements Listener {

    private final JavRockVanillaPlugin plugin;

    public VirtualStackManager(JavRockVanillaPlugin plugin) {
        this.plugin = plugin;
    }

    public int getMaxStack() {
        return 64;
    }

    public boolean isStackableEligible(ItemStack item) {
        return false;
    }

    public int getVirtualCount(ItemStack item) {
        return item == null || item.getType().isAir() ? 0 : item.getAmount();
    }

    public void setVirtualCount(ItemStack item, int totalCount) {
        // Fitur stackable dinonaktifkan (100% vanilla)
    }

    public ItemStack cloneWithCount(ItemStack source, int count) {
        return source == null ? null : source.clone();
    }

    public boolean isSameVirtualType(ItemStack a, ItemStack b) {
        return a != null && b != null && a.isSimilar(b);
    }
}
