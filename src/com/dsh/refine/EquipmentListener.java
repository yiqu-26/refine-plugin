package com.dsh.refine;

import org.bukkit.Effect;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * 装备属性结算：攻击/暴击/冰伤/护甲/防御/生命上限/移速
 */
public class EquipmentListener implements Listener {

    private final RefinePlugin plugin;
    private final Random random = new Random();

    public EquipmentListener(RefinePlugin plugin) {
        this.plugin = plugin;
    }

    // ---------------- 属性合计 ----------------

    public Map<String, Integer> totals(Player player) {
        Map<String, Integer> sum = new HashMap<String, Integer>();
        addItem(sum, player.getItemInHand());
        for (ItemStack armor : player.getInventory().getArmorContents()) {
            addItem(sum, armor);
        }
        return sum;
    }

    private void addItem(Map<String, Integer> sum, ItemStack item) {
        if (item == null) {
            return;
        }
        int stars = ItemUtil.getStars(item);
        if (stars <= 0) {
            return;
        }
        for (Map.Entry<String, Integer> e : plugin.getStarTable().attrsFor(item.getType(), stars).entrySet()) {
            Integer old = sum.get(e.getKey());
            sum.put(e.getKey(), (old == null ? 0 : old) + e.getValue());
        }
    }

    private int get(Map<String, Integer> map, String key) {
        Integer v = map.get(key);
        return v == null ? 0 : v;
    }

    /** 生命上限 / 移速这类需要写到玩家身上的属性 */
    public void applyStats(Player player) {
        Map<String, Integer> t = totals(player);
        double maxHealth = 20.0 + get(t, "max-health");
        if (player.getMaxHealth() != maxHealth) {
            player.setMaxHealth(maxHealth);
        }
        if (player.getHealth() > maxHealth) {
            player.setHealth(maxHealth);
        }
        float speed = (float) (0.2 * (1.0 + get(t, "movement-speed") / 100.0));
        if (speed > 1.0f) {
            speed = 1.0f;
        }
        if (Math.abs(player.getWalkSpeed() - speed) > 0.0001) {
            player.setWalkSpeed(speed);
        }
    }

    public void resetStats(Player player) {
        player.setMaxHealth(20.0);
        player.setWalkSpeed(0.2f);
        if (player.getHealth() > 20.0) {
            player.setHealth(20.0);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        applyStats(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        resetStats(event.getPlayer());
    }

    @EventHandler
    public void onHeld(PlayerItemHeldEvent event) {
        applyStats(event.getPlayer());
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (event.getPlayer() instanceof Player) {
            applyStats((Player) event.getPlayer());
        }
    }

    // ---------------- 战斗结算 ----------------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent event) {
        Player attacker = null;
        if (event.getDamager() instanceof Player) {
            attacker = (Player) event.getDamager();
        } else if (event.getDamager() instanceof org.bukkit.entity.Projectile) {
            org.bukkit.entity.Projectile projectile = (org.bukkit.entity.Projectile) event.getDamager();
            if (projectile.getShooter() instanceof Player) {
                attacker = (Player) projectile.getShooter();
            }
        }
        if (attacker == null) {
            return;
        }
        Map<String, Integer> t = totals(attacker);

        double damage = event.getDamage();
        double bonus = get(t, "attack-damage");
        damage += bonus;

        int critChance = get(t, "crit-chance");
        if (critChance > 0 && random.nextInt(100) < critChance) {
            damage *= 1.0 + get(t, "crit-damage") / 100.0;
            Location loc = event.getEntity().getLocation().add(0, 1, 0);
            loc.getWorld().playEffect(loc, Effect.CRIT, 0);
        }

        int iceChance = get(t, "ice-chance");
        if (iceChance > 0 && random.nextInt(100) < iceChance && event.getEntity() instanceof LivingEntity) {
            ((LivingEntity) event.getEntity()).addPotionEffect(new PotionEffect(PotionEffectType.SLOW, 60, 1));
            event.getEntity().getWorld().playEffect(event.getEntity().getLocation(), Effect.SNOWBALL_BREAK, 0);
        }

        event.setDamage(damage);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamaged(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player)) {
            return;
        }
        Player victim = (Player) event.getEntity();
        Map<String, Integer> t = totals(victim);
        int armor = get(t, "armor");
        int defense = get(t, "defense");
        double reduction = Math.min(0.8, armor * 0.04 + defense / 100.0);
        if (reduction > 0) {
            event.setDamage(event.getDamage() * (1.0 - reduction));
        }
    }
}
