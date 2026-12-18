package ru.example.knockdown;

import com.destroystokyo.paper.event.player.PlayerJumpEvent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class KnockdownPlugin extends JavaPlugin implements Listener {

    private final Map<UUID, BukkitTask> downed = new HashMap<>();
    private double knockBase, deathBase, armorBonus, downedHealth, standUpHealth;
    private int downTicks, slowTicks, slowAmp;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        knockBase = getConfig().getDouble("knockdown-damage", 15.0);
        deathBase = getConfig().getDouble("death-damage", 25.0);
        armorBonus = getConfig().getDouble("armor-bonus-per-point", 0.25);
        downedHealth = getConfig().getDouble("downed-health", 2.5);
        standUpHealth = getConfig().getDouble("stand-up-health", 2.5);
        downTicks = getConfig().getInt("down-seconds", 10) * 20;
        slowTicks = getConfig().getInt("slowness-seconds", 120) * 20;
        slowAmp = Math.max(0, getConfig().getInt("slowness-level", 2) - 1);
        Bukkit.getPluginManager().registerEvents(this, this);
    }

    @Override
    public void onDisable() {
        for (UUID id : downed.keySet()) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
                p.setPose(Pose.STANDING, false);
                p.removePotionEffect(PotionEffectType.BLINDNESS);
            }
        }
        downed.clear();
    }

    private boolean isDowned(Player p) {
        return downed.containsKey(p.getUniqueId());
    }

    private double armorOf(Player p) {
        AttributeInstance a = p.getAttribute(Attribute.GENERIC_ARMOR);
        return a == null ? 0 : a.getValue();
    }

    private double maxHealthOf(Player p) {
        AttributeInstance a = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        return a == null ? 20.0 : a.getValue();
    }

    // Лежащий игрок: урон отменяется, кроме удара выше порога смерти
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDownedDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p) || !isDowned(p)) return;
        double deathThreshold = deathBase + armorOf(p) * armorBonus;
        e.setCancelled(true);
        if (e.getFinalDamage() >= deathThreshold) {
            p.setHealth(0);
        }
    }

    // Обычный игрок: проверка порогов
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p) || isDowned(p)) return;

        double dmg = e.getFinalDamage();
        double bonus = armorOf(p) * armorBonus;

        if (dmg >= deathBase + bonus) {
            p.setHealth(0);
            return;
        }
        if (dmg < knockBase + bonus) return;
        if (p.getHealth() - dmg <= 0) return;

        knockDown(p);
    }

    // Запрет лечения в анкунсии
    @EventHandler(ignoreCancelled = true)
    public void onRegain(EntityRegainHealthEvent e) {
        if (e.getEntity() instanceof Player p && isDowned(p)) e.setCancelled(true);
    }

    private void knockDown(Player p) {
        p.setSprinting(false);
        p.setPose(Pose.SWIMMING, true);
        p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, downTicks + 20, 0, false, false, true));
        p.sendMessage("§cВы сбиты с ног!");
        BukkitTask t = Bukkit.getScheduler().runTaskLater(this, () -> standUp(p, true), downTicks);
        downed.put(p.getUniqueId(), t);

        // Через тик, когда урон от удара уже применён
        Bukkit.getScheduler().runTask(this, () -> {
            if (!p.isOnline() || p.isDead() || !isDowned(p)) return;
            p.setHealth(Math.min(downedHealth, maxHealthOf(p)));
        });
    }

    private void standUp(Player p, boolean applySlow) {
        BukkitTask t = downed.remove(p.getUniqueId());
        if (t != null) t.cancel();
        if (!p.isOnline()) return;
        p.setPose(Pose.STANDING, false);
        p.removePotionEffect(PotionEffectType.BLINDNESS);
        if (applySlow && !p.isDead()) {
            double target = Math.min(standUpHealth, maxHealthOf(p));
            p.setHealth(Math.max(p.getHealth(), target));
            p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW, slowTicks, slowAmp));
            p.sendMessage("§eВы поднялись, но едва держитесь на ногах.");
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        if (!isDowned(p)) return;
        Location from = e.getFrom(), to = e.getTo();
        if (to == null) return;
        if (from.getX() != to.getX() || from.getZ() != to.getZ()) {
            e.setTo(new Location(from.getWorld(), from.getX(), to.getY(), from.getZ(),
                    to.getYaw(), to.getPitch()));
        }
    }

    @EventHandler
    public void onJump(PlayerJumpEvent e) {
        if (isDowned(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (isDowned(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler
    public void onAttack(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player p && isDowned(p)) e.setCancelled(true);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        standUp(e.getEntity(), false);
    }

    // Выход в анкунсии = смерть
    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        if (!isDowned(p)) return;
        BukkitTask t = downed.remove(p.getUniqueId());
        if (t != null) t.cancel();
        p.removePotionEffect(PotionEffectType.BLINDNESS);
        p.setPose(Pose.STANDING, false);
        p.setHealth(0);
    }
}
