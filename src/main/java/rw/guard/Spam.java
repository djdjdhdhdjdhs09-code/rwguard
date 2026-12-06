package rw.guard;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Rate limits: too-fast clicking is how most duplication tricks work. */
final class Spam implements Listener {
    private final RWGuard pl;
    private final Map<String, int[]> counts = new HashMap<>();

    Spam(RWGuard pl) {
        this.pl = pl;
    }

    /** true if this player did more than max actions of this kind in the current second. */
    private boolean tooFast(Player p, String kind, int max) {
        int[] c = counts.computeIfAbsent(p.getUniqueId() + kind, k -> new int[2]);
        int sec = (int) (System.currentTimeMillis() / 1000);
        if (c[0] != sec) {
            c[0] = sec;
            c[1] = 0;
        }
        return ++c[1] > max;
    }

    private void check(Player p, Cancellable e, String kind, String key, int def) {
        if (!pl.getConfig().getBoolean("spam.enabled", true) || p.hasPermission("rwguard.bypass")) return;
        if (tooFast(p, kind, pl.getConfig().getInt("spam." + key, def))) {
            e.setCancelled(true);
            pl.flag(p, kind + " too fast");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        if (e.getWhoClicked() instanceof Player p) check(p, e, "inventory click", "max-clicks-per-second", 30);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent e) {
        if (e.getPlayer() instanceof Player p) check(p, e, "inventory open", "max-opens-per-second", 6);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        check(e.getPlayer(), e, "item drop", "max-drops-per-second", 12);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        counts.keySet().removeIf(k -> k.startsWith(id.toString()));
    }
}
