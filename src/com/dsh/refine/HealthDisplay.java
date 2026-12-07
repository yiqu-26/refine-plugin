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
import org.bukkit.entity.Entity;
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
 * 头顶 / 血条显示（全部实时跟随，其他玩家也能看到）
 *
 * overhead.yml：
 *   action-bar       物品栏上方那行
 *   nametag-suffix   名牌后缀
 *   hologram         头顶那行（ArmorStand 作为玩家乘客，零延迟跟随）
 * 占位符：%health% %max-health% %ping% %cps% %player%
 */
public class HealthDisplay implements Listener {

    private final RefinePlugin plugin;
    private final Map<UUID, Integer> swings = new HashMap<UUID, Integer>();
    private final Map<UUID, Integer> cps = new HashMap<UUID, Integer>();
    private final Map<UUID, ArmorStand> holograms = new HashMap<UUID, ArmorStand>();
    private BukkitTask task;
    private BukkitTask secondTask;
    private boolean warned = false;

    private boolean enabled = true;
    private int updateTicks = 3;
    private String actionBar = "&c\u2764 %health% &7/ &c%max-health%";
    private String nametagSuffix = " &c\u2764%health%&7/&c%max-health%";
    private String hologram = "&bPing:%ping% &7| &bCPS:%cps%";

    public HealthDisplay(RefinePlugin plugin) {
        this.plugin = plugin;
    }

    public void reload() {
        org.bukkit.configuration.file.YamlConfiguration cfg = plugin.loadYamlPublic("overhead.yml");
        enabled = cfg.getBoolean("enabled", true);
        updateTicks = Math.max(1, cfg.getInt("update-ticks", 3));
        actionBar = cfg.getString("action-bar", "&c\u2764 %health% &7/ &c%max-health%");
        nametagSuffix = cfg.getString("nametag-suffix", " &c\u2764%health%&7/&c%max-health%");
        hologram = cfg.getString("hologram", "&bPing:%ping% &7| &bCPS:%cps%");
    }

    public void start() {
        stop();
        if (!enabled) {
            return;
        }
        // 主任务：每 updateTicks 更新文字 / 保证乘客实体存在
        task = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            int tick = 0;

            @Override
            public void run() {
                tick += updateTicks;
                for (Player p : Bukkit.getOnlinePlayers()) {
                    updateAll(p, tick % 20 == 0);
                }
            }
        }, 1L, updateTicks);
        // 每秒重置 CPS
        secondTask = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            @Override
            public void run() {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    UUID id = p.getUniqueId();
                    cps.put(id, swings.containsKey(id) ? swings.get(id) : 0);
                    swings.put(id, 0);
                }
            }
        }, 20L, 20L);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        if (secondTask != null) {
            secondTask.cancel();
            secondTask = null;
        }
        for (ArmorStand stand : holograms.values()) {
            stand.remove();
        }
        holograms.clear();
    }

    public void apply(Player player) {
        updateAll(player, true);
    }

    private void updateAll(Player p, boolean full) {
        if (!enabled) {
            return;
        }
        updateHealthPackets(p, full);
        updateActionBar(p);
        updateNametag(p);
        updateHologram(p);
    }

    private double realMax(Player p) {
        return Math.max(1.0, p.getMaxHealth());
    }

    /** 客户端血条固定 10 颗心（maxHealth 伪造 20），血量按比例缩放 */
    private void updateHealthPackets(Player p, boolean full) {
        double max = realMax(p);
        double health = Math.max(0, Math.min(p.getHealth(), max));
        float shown = (float) Math.min(20.0, health * 20.0 / max);
        try {
            if (full) {
                sendPacket(p, new PacketPlayOutUpdateAttributes(p.getEntityId(),
                        java.util.Collections.singletonList(new FakeAttribute())));
            }
            sendPacket(p, new PacketPlayOutUpdateHealth(shown, p.getFoodLevel(), p.getSaturation()));
        } catch (Throwable t) {
            if (!warned) {
                warned = true;
                plugin.getLogger().warning("血量显示发包失败: " + t);
            }
        }
    }

    private void updateActionBar(Player p) {
        try {
            sendActionBar(p, render(actionBar, p));
        } catch (Throwable ignored) {
        }
    }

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
            team.setSuffix(limit(ItemUtil.color(render(nametagSuffix, p))));
        } catch (Throwable ignored) {
        }
    }

    /** 头顶文字：ArmorStand 直接挂在玩家身上，跟随零延迟 */
    private void updateHologram(Player p) {
        try {
            ArmorStand stand = holograms.get(p.getUniqueId());
            if (stand == null || stand.isDead() || !stand.getWorld().equals(p.getWorld())) {
                if (stand != null) {
                    stand.remove();
                }
                stand = p.getWorld().spawn(p.getLocation(), ArmorStand.class);
                stand.setVisible(false);
                stand.setGravity(false);
                stand.setSmall(true);
                stand.setMarker(true);
                stand.setBasePlate(false);
                stand.setCustomNameVisible(true);
                holograms.put(p.getUniqueId(), stand);
            }
            Entity passenger = p.getPassenger();
            if (passenger == null || !passenger.getUniqueId().equals(stand.getUniqueId())) {
                try {
                    if (passenger != null) {
                        p.eject();
                    }
                    p.setPassenger(stand);
                } catch (Throwable ignored) {
                }
            }
            if (!stand.getUniqueId().equals(p.getPassenger() == null ? stand.getUniqueId() : p.getPassenger().getUniqueId())) {
                // 上不去就退化为跟随传送
                stand.teleport(p.getLocation().add(0, 2.2, 0));
            }
            stand.setCustomName(ItemUtil.color(render(hologram, p)));
        } catch (Throwable ignored) {
        }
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

    private String render(String template, Player p) {
        String s = template == null ? "" : template;
        s = s.replace("%player%", p.getName());
        s = s.replace("%health%", fmt(p.getHealth()));
        s = s.replace("%max-health%", fmt(realMax(p)));
        s = s.replace("%ping%", String.valueOf(ping(p)));
        s = s.replace("%cps%", String.valueOf(cpsOf(p)));
        return s;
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

    /** 队伍后缀最多 16 字符（含颜色码），超长安全截断 */
    private String limit(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        int visible = 0;
        int i = 0;
        while (i < s.length() && visible < 16) {
            char c = s.charAt(i);
            if (c == '\u00a7' && i + 1 < s.length()) {
                out.append(c).append(s.charAt(i + 1));
                i += 2;
                continue;
            }
            out.append(c);
            visible++;
            i++;
        }
        return out.toString();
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

    /** 伪造 maxHealth = 20 的属性实例，让客户端只显示 10 颗心 */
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
