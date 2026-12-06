package rw.guard;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class RWGuard extends JavaPlugin implements Listener {
    private final Map<UUID, Long> axeHit = new HashMap<>();
    private final Map<UUID, ArrayDeque<Long>> blocked = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(new Spam(this), this);
        getServer().getPluginManager().registerEvents(new Checks(this), this);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player p)) return;
        if (e.getCause() != EntityDamageByEntityEvent.DamageCause.ENTITY_ATTACK
                && e.getCause() != EntityDamageByEntityEvent.DamageCause.ENTITY_SWEEP_ATTACK) return;
        if (p.hasPermission("rwguard.bypass")) return;
        if (e.getCause() == EntityDamageByEntityEvent.DamageCause.ENTITY_ATTACK && badReach(p, e.getEntity())) {
            e.setCancelled(true);
            flag(p, "hitbox/reach");
            return;
        }
        Material m = p.getInventory().getItemInMainHand().getType();
        long now = System.currentTimeMillis();
        if (m.name().endsWith("_AXE")) {
            axeHit.put(p.getUniqueId(), now);
        } else if (m == Material.MACE && getConfig().getBoolean("stun-slam.enabled", true)) {
            Long last = axeHit.get(p.getUniqueId());
            if (last != null && now - last < getConfig().getLong("stun-slam.min-swap-ms", 250)) {
                e.setCancelled(true);
                flag(p, "auto stun slam");
            }
        }
    }

    private boolean badReach(Player p, Entity victim) {
        if (!getConfig().getBoolean("hitbox.enabled", true)) return false;
        double reach = getConfig().getDouble(p.getGameMode() == GameMode.CREATIVE ? "hitbox.creative-reach" : "hitbox.reach", 3.0);
        double tol = getConfig().getDouble("hitbox.tolerance", 0.35)
                + Math.min(Math.max(p.getPing(), 0), 400) / 1000.0 * getConfig().getDouble("hitbox.ping-factor", 6.0);
        BoundingBox box = victim.getBoundingBox().expand(tol);
        var eye = p.getEyeLocation();
        RayTraceResult r = box.rayTrace(eye.toVector(), eye.getDirection(), reach + tol);
        return r == null;
    }

    void flag(Player p, String what) {
        long now = System.currentTimeMillis();
        long win = getConfig().getLong("punish.within-seconds", 60) * 1000L;
        ArrayDeque<Long> q = blocked.computeIfAbsent(p.getUniqueId(), k -> new ArrayDeque<>());
        q.add(now);
        while (!q.isEmpty() && now - q.peekFirst() > win) q.pollFirst();
        String msg = p.getName() + " blocked: " + what + " (" + q.size() + ")";
        if (getConfig().getBoolean("log", true)) getLogger().warning(msg);
        if (getConfig().getBoolean("alerts", true)) {
            Component c = Component.text("[RWGuard] ", NamedTextColor.RED).append(Component.text(msg, NamedTextColor.YELLOW));
            for (Player a : Bukkit.getOnlinePlayers()) if (a.hasPermission("rwguard.admin")) a.sendMessage(c);
        }
        if (getConfig().getBoolean("punish.kick", true) && q.size() >= getConfig().getInt("punish.violations", 8)) {
            q.clear();
            p.kick(Component.text(getConfig().getString("punish.kick-message", "Hack mod detected.")));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        axeHit.remove(e.getPlayer().getUniqueId());
        blocked.remove(e.getPlayer().getUniqueId());
    }

    @Override
    public boolean onCommand(CommandSender s, Command c, String l, String[] a) {
        if (!s.hasPermission("rwguard.admin")) return true;
        reloadConfig();
        s.sendMessage(Component.text("[RWGuard] Config reloaded.", NamedTextColor.GREEN));
        return true;
    }
}
