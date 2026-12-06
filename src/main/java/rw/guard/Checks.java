package rw.guard;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerVelocityEvent;
import org.bukkit.potion.PotionEffectType;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Fly, fast-click and nuker checks. Hits are cancelled, nobody is kicked unless punish.kick is on. */
final class Checks implements Listener {
    private static final class S {
        int air;
        Location ground;
        long velocityUntil;
        long hitWin;
        int hits;
        long breakWin;
        int breaks;
    }

    private final RWGuard pl;
    private final Map<UUID, S> data = new HashMap<>();

    Checks(RWGuard pl) {
        this.pl = pl;
    }

    private S s(Player p) {
        return data.computeIfAbsent(p.getUniqueId(), k -> new S());
    }

    private boolean exempt(Player p) {
        GameMode g = p.getGameMode();
        return p.hasPermission("rwguard.bypass") || p.getAllowFlight() || p.isFlying() || p.isGliding()
                || p.isInsideVehicle() || p.isRiptiding() || p.isDead() || p.isSwimming() || p.isClimbing()
                || g == GameMode.CREATIVE || g == GameMode.SPECTATOR
                || p.hasPotionEffect(PotionEffectType.LEVITATION) || p.hasPotionEffect(PotionEffectType.SLOW_FALLING)
                || p.hasPotionEffect(PotionEffectType.JUMP_BOOST);
    }

    private boolean support(Location l) {
        for (double dx = -0.3; dx <= 0.3; dx += 0.3) {
            for (double dz = -0.3; dz <= 0.3; dz += 0.3) {
                for (double dy = -0.6; dy <= 0.1; dy += 0.35) {
                    Block b = l.clone().add(dx, dy, dz).getBlock();
                    Material m = b.getType();
                    if (!b.isPassable() || b.isLiquid() || Tag.CLIMBABLE.isTagged(m) || m == Material.COBWEB
                            || m == Material.POWDER_SNOW || m == Material.SWEET_BERRY_BUSH || m == Material.HONEY_BLOCK) return true;
                }
            }
        }
        return false;
    }

    @EventHandler
    public void onVelocity(PlayerVelocityEvent e) {
        s(e.getPlayer()).velocityUntil = System.currentTimeMillis() + 3000;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (!pl.getConfig().getBoolean("fly.enabled", true) || e.getTo() == null) return;
        Player p = e.getPlayer();
        S d = s(p);
        if (exempt(p) || System.currentTimeMillis() < d.velocityUntil || support(e.getTo())) {
            d.air = 0;
            if (support(e.getTo())) d.ground = e.getTo().clone();
            return;
        }
        double dy = e.getTo().getY() - e.getFrom().getY();
        if (dy > -0.03) d.air++;
        else d.air = Math.max(0, d.air - 2);
        if (d.air > pl.getConfig().getInt("fly.max-hover-moves", 25)) {
            d.air = 0;
            if (d.ground != null) p.teleport(d.ground);
            pl.flag(p, "fly");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player p) || p.hasPermission("rwguard.bypass")) return;
        S d = s(p);
        long now = System.currentTimeMillis();
        if (now - d.hitWin > 1000) {
            d.hitWin = now;
            d.hits = 0;
        }
        if (++d.hits > pl.getConfig().getInt("fast-click.max-hits-per-second", 12)) {
            e.setCancelled(true);
            pl.flag(p, "too many hits per second");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        if (p.hasPermission("rwguard.bypass") || p.getGameMode() == GameMode.CREATIVE) return;
        S d = s(p);
        long now = System.currentTimeMillis();
        if (now - d.breakWin > 1000) {
            d.breakWin = now;
            d.breaks = 0;
        }
        if (++d.breaks > pl.getConfig().getInt("nuker.max-blocks-per-second", 14)) {
            e.setCancelled(true);
            pl.flag(p, "nuker (too many blocks per second)");
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        data.remove(e.getPlayer().getUniqueId());
    }
                        }
