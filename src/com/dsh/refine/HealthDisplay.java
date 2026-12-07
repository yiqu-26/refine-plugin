package com.dsh.refine;

import net.minecraft.server.v1_8_R3.AttributeInstance;
import net.minecraft.server.v1_8_R3.AttributeModifier;
import net.minecraft.server.v1_8_R3.GenericAttributes;
import net.minecraft.server.v1_8_R3.IAttribute;
import net.minecraft.server.v1_8_R3.IChatBaseComponent;
import net.minecraft.server.v1_8_R3.Packet;
import net.minecraft.server.v1_8_R3.PacketPlayOutChat;
import net.minecraft.server.v1_8_R3.PacketPlayOutUpdateAttributes;
import net.minecraft.server.v1_8_R3.PacketPlayOutUpdateHealth;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 血条显示：
 *  - 客户端血条固定 10 颗心（把客户端 maxHealth 伪造成 20）
 *  - 物品栏上方居中 actionbar 显示 "❤ 当前 / 上限"
 *  - 头顶气泡（ArmorStand）显示 Ping / CPS
 *  - 玩家名牌后缀显示血量
 */
public class HealthDisplay implements Listener {

    private final RefinePlugin plugin;
    private final Map<UUID, Integer> swings = new HashMap<UUID, Integer>();
    private final Map<UUID, Integer> cps = new HashMap<UUID, Integer>();
    private final Map<UUID, ArmorStand> holograms = new HashMap<UUID, ArmorStand>();
    private BukkitTask healthTask;
    private boolean warned = false;
    private BukkitTask cpsTask;

    public HealthDisplay(RefinePlugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        healthTask = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            @Override
            public void run() {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    updateHealth(p);
                }
            }
        }, 10L, 10L);
        cpsTask = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            @Override
            public void run() {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    UUID id = p.getUniqueId();
                    cps.put(id, swings.containsKey(id) ? swings.get(id) : 0);
                    swings.put(id, 0);
                    updateNametag(p);
                    updateHologram(p);
                }
            }
        }, 20L, 20L);
        for (Player p : Bukkit.getOnlinePlayers()) {
            apply(p);
        }
    }

    public void stop() {
        if (healthTask != null) {
            healthTask.cancel();
        }
        if (cpsTask != null) {
            cpsTask.cancel();
        }
        for (ArmorStand stand : holograms.values()) {
            stand.remove();
        }
        holograms.clear();
    }

    public void apply(Player player) {
        updateHealth(player);
        updateNametag(player);
        updateHologram(player);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        apply(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player p = event.getPlayer();
        UUID id = p.getUniqueId();
        ArmorStand stand = holograms.remove(id);
        if (stand != null) {
            stand.remove();
        }
        swings.remove(id);
        cps.remove(id);
        Team team = Bukkit.getScoreboardManager().getMainScoreboard().getTeam(teamName(p));
        if (team != null) {
            team.removeEntry(p.getName());
            team.unregister();
        }
    }

    @EventHandler
    public void onSwing(PlayerAnimationEvent event) {
        if (event.getAnimationType() == PlayerAnimationType.ARM_SWING) {
            Integer n = swings.get(event.getPlayer().getUniqueId());
            swings.put(event.getPlayer().getUniqueId(), (n == null ? 0 : n) + 1);
        }
    }

    private double realMax(Player p) {
        return Math.max(1.0, p.getMaxHealth());
    }

    /** 客户端血条固定 10 颗心 + actionbar 数字 */
    private void updateHealth(Player p) {
        double max = realMax(p);
        double health = Math.max(0, Math.min(p.getHealth(), max));
        float shown = (float) Math.min(20.0, health * 20.0 / max);
        try {
            sendPacket(p, new PacketPlayOutUpdateHealth(shown, p.getFoodLevel(), p.getSaturation()));
            sendPacket(p, new PacketPlayOutUpdateAttributes(p.getEntityId(),
                    java.util.Collections.singletonList(new FakeAttribute())));
            String text = ChatColor.RED + "\u2764 " + ChatColor.WHITE + fmt(health)
                    + ChatColor.GRAY + " / " + ChatColor.RED + fmt(max);
            sendActionBar(p, text);
        } catch (Throwable t) {
            if (!warned) {
                warned = true;
                plugin.getLogger().warning("血量显示发包失败: " + t);
            }
        }
    }

    /** 名牌后缀显示血量 */
    private void updateNametag(Player p) {
        try {
            Scoreboard board = Bukkit.getScoreboardManager().getMainScoreboard();
            Team team = board.getTeam(teamName(p));
            if (team == null) {
                team = board.registerNewTeam(teamName(p));
            }
            if (!team.hasEntry(p.getName())) {
                team.addEntry(p.getName());
            }
            team.setSuffix(ChatColor.RED + fmt(p.getHealth()) + ChatColor.GRAY + "/" + fmt(realMax(p)));
        } catch (Throwable ignored) {
        }
    }

    /** 头顶气泡：Ping / CPS */
    private void updateHologram(Player p) {
        try {
            ArmorStand stand = holograms.get(p.getUniqueId());
            if (stand == null || stand.isDead()) {
                stand = p.getWorld().spawn(p.getLocation().add(0, 2.4, 0), ArmorStand.class);
                stand.setVisible(false);
                stand.setGravity(false);
                stand.setSmall(true);
                stand.setMarker(true);
                stand.setBasePlate(false);
                stand.setCustomNameVisible(true);
                holograms.put(p.getUniqueId(), stand);
            }
            stand.setCustomName(ChatColor.AQUA + "Ping:" + ChatColor.WHITE + ping(p)
                    + ChatColor.GRAY + " | " + ChatColor.AQUA + "CPS:" + ChatColor.WHITE + cpsOf(p));
            stand.teleport(p.getLocation().add(0, 2.4, 0));
        } catch (Throwable ignored) {
        }
    }

    private int cpsOf(Player p) {
        Integer v = cps.get(p.getUniqueId());
        return v == null ? 0 : v;
    }

    private int ping(Player p) {
        try {
            Object handle = p.getClass().getMethod("getHandle").invoke(p);
            Field f = handle.getClass().getField("ping");
            return f.getInt(handle);
        } catch (Throwable ignored) {
            return -1;
        }
    }

    private String fmt(double v) {
        if (Math.abs(v - Math.rint(v)) < 0.05) {
            return String.valueOf((int) Math.rint(v));
        }
        return String.format("%.1f", v);
    }

    private String teamName(Player p) {
        String n = p.getName();
        if (n.length() > 12) {
            n = n.substring(0, 12);
        }
        return "hp_" + n;
    }

    private void sendActionBar(Player p, String text) throws Exception {
        IChatBaseComponent base = IChatBaseComponent.ChatSerializer.a("{\"text\":\"" + escape(text) + "\"}");
        sendPacket(p, new PacketPlayOutChat(base, (byte) 2));
    }

    private String escape(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private void sendPacket(Player p, Packet<?> packet) throws Exception {
        Object handle = p.getClass().getMethod("getHandle").invoke(p);
        Field connField = handle.getClass().getField("playerConnection");
        Object conn = connField.get(handle);
        for (java.lang.reflect.Method m : conn.getClass().getMethods()) {
            if (m.getName().equals("sendPacket") && m.getParameterTypes().length == 1) {
                m.invoke(conn, packet);
                return;
            }
        }
    }

    /** 伪造一个 maxHealth = 20 的属性实例，让客户端只显示 10 颗心 */
    private static class FakeAttribute implements AttributeInstance {
        public IAttribute getAttribute() {
            return GenericAttributes.maxHealth;
        }

        public double b() {
            return 20.0;
        }

        public void setValue(double d) {
        }

        public Collection<AttributeModifier> a(int i) {
            return new ArrayList<AttributeModifier>();
        }

        public Collection<AttributeModifier> c() {
            return new ArrayList<AttributeModifier>();
        }

        public boolean a(AttributeModifier modifier) {
            return false;
        }

        public AttributeModifier a(UUID uuid) {
            return null;
        }

        public void b(AttributeModifier modifier) {
        }

        public void c(AttributeModifier modifier) {
        }

        public double getValue() {
            return 20.0;
        }
    }
}
