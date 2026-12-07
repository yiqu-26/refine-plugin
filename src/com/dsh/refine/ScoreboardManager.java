package com.dsh.refine;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * 侧边计分板（读取 scoreboard.yml）
 * 每行用队伍前缀/后缀渲染，空行用不可见颜色代码占位；
 * 复用同一个计分板对象更新，避免每秒重建导致闪烁。
 */
public class ScoreboardManager {

    private static final String OBJECTIVE = "refine_side";

    private final RefinePlugin plugin;
    private final List<String> lines = new ArrayList<String>();
    private String title = "&e监狱风云";
    private boolean enabled = true;
    private BukkitTask task;

    public ScoreboardManager(RefinePlugin plugin) {
        this.plugin = plugin;
    }

    public void load() {
        org.bukkit.configuration.file.YamlConfiguration cfg = plugin.loadYamlPublic("scoreboard.yml");
        enabled = cfg.getBoolean("enabled", true);
        title = cfg.getString("title", "&e监狱风云");
        lines.clear();
        lines.addAll(cfg.getStringList("lines"));
        if (lines.isEmpty()) {
            lines.add("");
            lines.add("&f等级: &a%level%");
            lines.add("");
            lines.add("&f金币: &6%money%");
            lines.add("&f点券: &e%points%");
            lines.add("&f称号: &b%title%");
            lines.add("");
            lines.add("&f在线: &a%online%");
            lines.add("&f菜单: &b/cd");
            lines.add("");
            lines.add("&e国服版: 欧迈噶-虎牙宇宙");
        }
    }

    public void start() {
        if (task != null) {
            task.cancel();
        }
        if (!enabled) {
            return;
        }
        task = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            @Override
            public void run() {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    apply(p);
                }
            }
        }, 20L, 20L);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    public void apply(Player player) {
        if (!enabled || lines.isEmpty()) {
            return;
        }
        Scoreboard board = player.getScoreboard();
        Objective obj = board == null ? null : board.getObjective(OBJECTIVE);
        boolean rebuild = obj == null || board.getTeams().size() != lines.size();
        if (rebuild) {
            board = Bukkit.getScoreboardManager().getNewScoreboard();
            obj = board.registerNewObjective(OBJECTIVE, "dummy");
            obj.setDisplaySlot(DisplaySlot.SIDEBAR);
            int n = lines.size();
            for (int i = 0; i < n; i++) {
                String entry = entry(i);
                Team team = board.registerNewTeam("l" + i);
                team.addEntry(entry);
                obj.getScore(entry).setScore(n - i);
            }
            player.setScoreboard(board);
        }
        obj.setDisplayName(ItemUtil.color(title));
        int n = lines.size();
        for (int i = 0; i < n; i++) {
            Team team = board.getTeam("l" + i);
            if (team == null) {
                continue;
            }
            String text = ItemUtil.color(format(lines.get(i), player));
            String[] parts = split(text);
            team.setPrefix(parts[0]);
            team.setSuffix(parts[1]);
            if (obj.getScore(entry(i)).getScore() != n - i) {
                obj.getScore(entry(i)).setScore(n - i);
            }
        }
    }

    private String format(String line, Player player) {
        String out = line;
        out = out.replace("%player%", player.getName());
        out = out.replace("%online%", String.valueOf(Bukkit.getOnlinePlayers().size()));
        out = out.replace("%money%", String.valueOf((long) balance(player)));
        out = out.replace("%points%", "0");
        out = out.replace("%level%", "");
        out = out.replace("%title%", "");
        return out;
    }

    /** 按 16/16 切成前缀、后缀；后缀补上当时的颜色代码，避免颜色丢失 */
    private String[] split(String text) {
        if (text == null) {
            return new String[]{"", ""};
        }
        StringBuilder pre = new StringBuilder();
        StringBuilder suf = new StringBuilder();
        String lastColor = "";
        int visible = 0;
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (c == '\u00a7' && i + 1 < text.length()) {
                lastColor = "\u00a7" + text.charAt(i + 1);
                if (visible < 16) {
                    pre.append(lastColor);
                } else {
                    suf.append(lastColor);
                }
                i += 2;
                continue;
            }
            if (visible < 16) {
                pre.append(c);
            } else if (visible < 32) {
                if (suf.length() == 0) {
                    suf.append(lastColor);
                }
                suf.append(c);
            }
            visible++;
            i++;
        }
        return new String[]{pre.toString(), suf.toString()};
    }

    /** 不可见的唯一记分项（纯颜色代码） */
    private String entry(int index) {
        ChatColor[] colors = ChatColor.values();
        return "\u00a7" + colors[index % 16].getChar() + "\u00a7" + colors[(index / 16) % 16].getChar() + "\u00a7r";
    }

    private double balance(Player player) {
        try {
            Class<?> ecoClass = Class.forName("net.milkbowl.vault.economy.Economy");
            Object reg = Bukkit.getServicesManager().getRegistration((Class) ecoClass);
            if (reg == null) {
                return 0;
            }
            Method getProvider = reg.getClass().getMethod("getProvider");
            Object provider = getProvider.invoke(reg);
            Method getBalance = ecoClass.getMethod("getBalance", org.bukkit.OfflinePlayer.class);
            Object value = getBalance.invoke(provider, player);
            return value instanceof Double ? (Double) value : 0;
        } catch (Throwable ignored) {
            return 0;
        }
    }
}
