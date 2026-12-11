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
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Team;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 血条显示（仅保留：固定 10 颗心 + 物品栏上方 actionbar 数字）
 * 头顶气泡与名牌后缀已移除，并在启动时清理残留的浮动 ArmorStand
 */
public class HealthDisplay implements Listener {

    private final RefinePlugin plugin;
    private final Map<UUID, Float> lastShown = new HashMap<UUID, Float>();
    private final Map<UUID, Double> lastMax = new HashMap<UUID, Double>();
    private final Map<UUID, Long> lastRefresh = new HashMap<UUID, Long>();
    private final Map<UUID, Integer> swings = new HashMap<UUID, Integer>();
    private final Map<UUID, Integer> cps = new HashMap<UUID, Integer>();
    private BukkitTask task;
    private BukkitTask secondTask;
    private boolean warned = false;

    private boolean enabled = true;
    private int updateTicks = 10;
    private String actionBar = "&c\u2764 &a%health% &7/ &c%max-health%";
    /** true=把客户端血条固定成两排(伪造 maxHealth)；false=按真实上限显示，不会出现回血闪红 */
    private boolean fakeHearts = true;

    public HealthDisplay(RefinePlugin plugin) {
        this.plugin = plugin;
    }

    public void reload() {
        org.bukkit.configuration.file.YamlConfiguration cfg = plugin.loadYamlPublic("overhead.yml");
        enabled = cfg.getBoolean("enabled", true);
        updateTicks = Math.max(1, cfg.getInt("update-ticks", 10));
        actionBar = cfg.getString("action-bar", "&c\u2764 &a%health% &7/ &c%max-health%");
        fakeHearts = cfg.getBoolean("fake-hearts", true);
        try {
            cfg.set("hologram", null);
            cfg.set("nametag-suffix", null);
            cfg.save(new java.io.File(plugin.getDataFolder(), "overhead.yml"));
        } catch (Exception ignored) {
        }
    }

    public void start() {
        stop();
        if (!enabled) {
            cleanup();
            return;
        }
        cleanup();
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                cleanup();
            }
        }, 100L);
        // 定期再扫一遍，防止旧存档里的残留实体延迟加载后复活
        Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            @Override
            public void run() {
                cleanup();
            }
        }, 1200L, 1200L);
        // 每 tick 都发一次血量包，盖掉服务端自己发的真实血量包（否则界面上血条会瞬间掉一半）
        task = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            int tick = 0;

            @Override
            public void run() {
                tick++;
                boolean bar = tick % Math.max(2, updateTicks) == 0;
                for (Player p : Bukkit.getOnlinePlayers()) {
                    updateHealthPackets(p, tick % 20 == 0);
                    if (bar) {
                        updateActionBar(p);
                    }
                }
            }
        }, 1L, 1L);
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
    }

    @EventHandler
    public void onSwing(PlayerAnimationEvent event) {
        if (event.getAnimationType() == PlayerAnimationType.ARM_SWING) {
            Integer n = swings.get(event.getPlayer().getUniqueId());
            swings.put(event.getPlayer().getUniqueId(), (n == null ? 0 : n) + 1);
        }
    }

    public void apply(Player player) {
        update(player, true);
    }

    /** 清掉之前版本留下的头顶气泡与名牌队伍 */
    public void cleanup() {
        int removed = 0;
        try {
            for (World world : Bukkit.getWorlds()) {
                for (Entity entity : world.getEntities()) {
                    if (!(entity instanceof ArmorStand)) {
                        continue;
                    }
                    String name = entity.getCustomName();
                    if (name != null && (name.contains("Ping:") || name.contains("CPS:"))) {
                        entity.remove();
                        removed++;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        if (removed > 0) {
            plugin.getLogger().info("已清理头顶残留实体: " + removed + " 个");
        }
        try {
            org.bukkit.scoreboard.Scoreboard board = Bukkit.getScoreboardManager().getMainScoreboard();
            for (Team team : new ArrayList<Team>(board.getTeams())) {
                if (team.getName().startsWith("hp_")) {
                    team.unregister();
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private void update(Player p, boolean full) {
        if (!enabled) {
            return;
        }
        updateHealthPackets(p, full);
        updateActionBar(p);
    }

    private double realMax(Player p) {
        return Math.max(1.0, p.getMaxHealth());
    }

    private void updateHealthPackets(Player p, boolean full) {
        if (!fakeHearts) {
            removeFilter(p);
            return;
        }
        installFilter(p);
        try {
            // 每轮都补发"客户端上限=40"的属性包，确保血条始终两排
            PacketPlayOutUpdateAttributes attr = new PacketPlayOutUpdateAttributes(p.getEntityId(),
                    java.util.Collections.singletonList(new FakeAttribute()));
            HealthFilter.ALLOW.add(attr);
            sendPacket(p, attr);

            // 只在“上限发生变化”（穿/脱装备）时补一条缩放血量包；
            // 平时回血/受伤完全走服务端原生包（被 netty 改写），避免和原生包抢时序造成闪红
            double max = realMax(p);
            Double prevMax = lastMax.get(p.getUniqueId());
            long now = System.currentTimeMillis();
            if (prevMax == null || Math.abs(prevMax - max) > 0.001) {
                final double real = Math.max(0, Math.min(p.getHealth(), max));
                final float shown = quantize(real * 40.0 / max);
                final Player target = p;
                // 延后 1 tick 发，确保客户端先把 maxHealth=40 的属性包处理完，避免血量被旧上限截断
                Bukkit.getScheduler().runTask(plugin, new Runnable() {
                    @Override
                    public void run() {
                        try {
                            PacketPlayOutUpdateHealth hp = new PacketPlayOutUpdateHealth(shown, target.getFoodLevel(), target.getSaturation());
                            HealthFilter.ALLOW.add(hp);
                            sendPacket(target, hp);
                        } catch (Throwable ignored) {
                        }
                    }
                });
                lastShown.put(p.getUniqueId(), shown);
                lastMax.put(p.getUniqueId(), max);
                lastRefresh.put(p.getUniqueId(), now);
            }
        } catch (Throwable t) {
            if (!warned) {
                warned = true;
                plugin.getLogger().warning("血量显示发包失败: " + t);
            }
        }
    }

    static float quantize(double v) {
        double x = Math.max(0.0, Math.min(40.0, v));
        return (float) (Math.round(x * 2.0) / 2.0);
    }

    private void updateActionBar(Player p) {
        try {
            sendActionBar(p, ItemUtil.color(render(actionBar, p)));
        } catch (Throwable ignored) {
        }
    }

    private String render(String template, Player p) {
        String s = template == null ? "" : template;
        s = s.replace("%player%", p.getName());
        s = s.replace("%health%", fmt(p.getHealth()));
        s = s.replace("%max-health%", fmt(realMax(p)));
        s = s.replace("%cps%", String.valueOf(cpsOf(p)));
        return s;
    }

    private int cpsOf(Player p) {
        Integer v = cps.get(p.getUniqueId());
        return v == null ? 0 : v;
    }

    private String fmt(double v) {
        if (Math.abs(v - Math.rint(v)) < 0.05) {
            return String.valueOf((int) Math.rint(v));
        }
        return String.format("%.1f", v);
    }

    private void installFilter(Player p) {
        try {
            Object handle = p.getClass().getMethod("getHandle").invoke(p);
            Object conn = handle.getClass().getField("playerConnection").get(handle);
            Object nm = conn.getClass().getField("networkManager").get(conn);
            io.netty.channel.Channel channel = (io.netty.channel.Channel) nm.getClass().getField("channel").get(nm);
            if (channel.pipeline().get("dsh_health") == null) {
                channel.pipeline().addFirst("dsh_health", new HealthFilter(p));
            }
        } catch (Throwable ignored) {
        }
    }

    private void removeFilter(Player p) {
        try {
            Object handle = p.getClass().getMethod("getHandle").invoke(p);
            Object conn = handle.getClass().getField("playerConnection").get(handle);
            Object nm = conn.getClass().getField("networkManager").get(conn);
            io.netty.channel.Channel channel = (io.netty.channel.Channel) nm.getClass().getField("channel").get(nm);
            if (channel.pipeline().get("dsh_health") != null) {
                channel.pipeline().remove("dsh_health");
            }
        } catch (Throwable ignored) {
        }
    }

    public static class HealthFilter extends io.netty.channel.ChannelDuplexHandler {
        static final java.util.Set<Object> ALLOW =
                java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<Object, Boolean>());
        private static java.lang.reflect.Field healthField;
        private final Player player;
        private boolean attrSent = false;

        public HealthFilter(Player player) {
            this.player = player;
        }

        @Override
        public void write(io.netty.channel.ChannelHandlerContext ctx, Object msg,
                          io.netty.channel.ChannelPromise promise) throws Exception {
            try {
                if (msg instanceof PacketPlayOutUpdateHealth) {
                    if (ALLOW.remove(msg)) {
                        super.write(ctx, msg, promise);
                        return;
                    }
                    // 第一条血量包之前先补一条 maxHealth=40 的属性包，保证客户端先有两排上限
                    if (!attrSent) {
                        attrSent = true;
                        PacketPlayOutUpdateAttributes fakeAttr = new PacketPlayOutUpdateAttributes(player.getEntityId(),
                                java.util.Collections.singletonList(new FakeAttribute()));
                        ctx.write(fakeAttr);
                    }
                    if (healthField == null) {
                        healthField = PacketPlayOutUpdateHealth.class.getDeclaredField("a");
                        healthField.setAccessible(true);
                    }
                    float real = healthField.getFloat(msg);
                    float scaled = quantize(real * 40.0 / Math.max(1.0, player.getMaxHealth()));
                    healthField.setFloat(msg, scaled);
                } else if (msg instanceof PacketPlayOutUpdateAttributes) {
                    if (!ALLOW.remove(msg)) {
                        int entityId = player.getEntityId();
                        try {
                            java.lang.reflect.Field idField = PacketPlayOutUpdateAttributes.class.getDeclaredField("a");
                            idField.setAccessible(true);
                            entityId = idField.getInt(msg);
                        } catch (Throwable ignored) {
                        }
                        PacketPlayOutUpdateAttributes fake = new PacketPlayOutUpdateAttributes(entityId,
                                java.util.Collections.singletonList(new FakeAttribute()));
                        super.write(ctx, fake, promise);
                        return;
                    }
                }
            } catch (Throwable ignored) {
            }
            super.write(ctx, msg, promise);
        }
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

    private static class FakeAttribute implements AttributeInstance {
        public IAttribute getAttribute() {
            return GenericAttributes.maxHealth;
        }

        public double b() {
            return 40.0;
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
            return 40.0;
        }
    }
}
