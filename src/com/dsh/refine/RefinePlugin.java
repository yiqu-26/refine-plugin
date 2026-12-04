package com.dsh.refine;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 淬炼装备插件（Minecraft 1.8.9 / PaperSpigot 1.8.8）
 * 主指令 /cl
 */
public class RefinePlugin extends JavaPlugin implements CommandExecutor {

    private final Map<String, AttrDef> attrDefs = new LinkedHashMap<String, AttrDef>();
    private final Map<String, StoneType> stones = new LinkedHashMap<String, StoneType>();
    private final Set<Material> refinable = EnumSet.noneOf(Material.class);
    private FileConfiguration messages;
    private RefineService service;
    private EquipmentListener equipmentListener;

    private int refineSeconds = 8;
    private int maxStars = 30;
    private int failLoss = 1;

    @Override
    public void onEnable() {
        copyResource("config.yml");
        copyResource("items.yml");
        copyResource("stones.yml");
        copyResource("messages.yml");
        loadAll();
        equipmentListener = new EquipmentListener(this);
        getServer().getPluginManager().registerEvents(equipmentListener, this);
        getServer().getPluginManager().registerEvents(new FurnaceListener(this), this);
        service = new RefineService(this);
        service.start();
        getCommand("cl").setExecutor(this);
        getLogger().info("Refine enabled: " + attrDefs.size() + " attributes, " + stones.size() + " stones");
    }

    @Override
    public void onDisable() {
        if (service != null) {
            service.stop();
        }
    }

    /** 用 UTF-8 原样拷贝内置配置，避免平台默认编码把中文读坏 */
    private void copyResource(String name) {
        File f = new File(getDataFolder(), name);
        if (f.exists()) {
            return;
        }
        java.io.InputStream in = getResource(name);
        if (in == null) {
            return;
        }
        try {
            getDataFolder().mkdirs();
            java.nio.file.Files.copy(in, f.toPath());
            in.close();
        } catch (IOException e) {
            getLogger().warning("无法写出默认配置 " + name + ": " + e.getMessage());
        }
    }

    public void loadAll() {
        FileConfiguration cfg = loadYaml("config.yml");
        refineSeconds = Math.max(1, cfg.getInt("settings.refine-seconds", 8));
        maxStars = Math.max(1, cfg.getInt("settings.max-stars", 30));
        failLoss = Math.max(0, cfg.getInt("settings.fail-star-loss", 1));

        refinable.clear();
        for (String raw : cfg.getStringList("refinable-items")) {
            Material m = parseMaterial(raw);
            if (m != null) {
                refinable.add(m);
            } else {
                getLogger().warning("未知的可淬炼物品: " + raw);
            }
        }

        attrDefs.clear();
        YamlConfiguration items = loadYaml("items.yml");
        ConfigurationSection attrs = items.getConfigurationSection("attributes");
        if (attrs != null) {
            for (String key : attrs.getKeys(false)) {
                ConfigurationSection s = attrs.getConfigurationSection(key);
                if (s == null) {
                    continue;
                }
                attrDefs.put(key, new AttrDef(key,
                        s.getString("name", key),
                        s.getBoolean("percent", false),
                        s.getString("format", ""),
                        s.getInt("default", 0)));
            }
        }

        stones.clear();
        YamlConfiguration stoneCfg = loadYaml("stones.yml");
        ConfigurationSection sec = stoneCfg.getConfigurationSection("stones");
        if (sec != null) {
            for (String id : sec.getKeys(false)) {
                ConfigurationSection s = sec.getConfigurationSection(id);
                if (s == null) {
                    continue;
                }
                Material mat = parseMaterial(s.getString("material", "COAL"));
                if (mat == null) {
                    getLogger().warning("淬炼石 " + id + " 的 material 无效");
                    continue;
                }
                StoneType st = new StoneType(id, mat, (short) s.getInt("data", 0),
                        s.getString("name", id), s.getStringList("lore"),
                        s.getDouble("success-rate", 0.3));
                ConfigurationSection gains = s.getConfigurationSection("gains");
                if (gains != null) {
                    for (String key : gains.getKeys(false)) {
                        List<Integer> l = gains.getIntegerList(key);
                        if (l.size() >= 2) {
                            st.gains.put(key, new int[]{l.get(0), l.get(1)});
                        }
                    }
                }
                stones.put(id, st);
            }
        }

        messages = loadYaml("messages.yml");
        getLogger().info("配置已加载");
    }

    private YamlConfiguration loadYaml(String name) {
        File f = new File(getDataFolder(), name);
        if (!f.exists()) {
            saveResource(name, false);
        }
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            java.io.FileInputStream fis = new java.io.FileInputStream(f);
            yaml.load(new InputStreamReader(fis, StandardCharsets.UTF_8));
            fis.close();
        } catch (Exception e) {
            getLogger().warning("读取 " + name + " 失败: " + e.getMessage());
        }
        InputStream in = getResource(name);
        if (in != null) {
            YamlConfiguration defaults = new YamlConfiguration();
            try {
                defaults.load(new InputStreamReader(in, StandardCharsets.UTF_8));
                yaml.setDefaults(defaults);
            } catch (Exception ignored) {
            }
        }
        return yaml;
    }

    private Material parseMaterial(String raw) {
        if (raw == null) {
            return null;
        }
        raw = raw.trim();
        if (raw.matches("\\d+")) {
            return Material.getMaterial(Integer.parseInt(raw));
        }
        return Material.getMaterial(raw.toUpperCase());
    }

    public boolean isRefinable(ItemStack item) {
        return item != null && item.getType() != Material.AIR && refinable.contains(item.getType());
    }

    public Map<String, AttrDef> getAttrDefs() {
        return attrDefs;
    }

    public Map<String, StoneType> getStones() {
        return stones;
    }

    public int getRefineSeconds() {
        return refineSeconds;
    }

    public int getMaxStars() {
        return maxStars;
    }

    public int getFailLoss() {
        return failLoss;
    }

    public RefineService getService() {
        return service;
    }

    public EquipmentListener getEquipmentListener() {
        return equipmentListener;
    }

    public String prefix() {
        return ItemUtil.color(getMsg("prefix", "&8[&6淬炼&8] &r"));
    }

    public String getMsg(String key, String def) {
        if (messages == null) {
            return ItemUtil.color(def);
        }
        return ItemUtil.color(messages.getString(key, def));
    }

    // ---------------- 指令 ----------------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("cl")) {
            return false;
        }
        if (!sender.hasPermission("refine.admin") && !sender.isOp()) {
            sender.sendMessage(prefix() + getMsg("no-permission", "&c你没有权限"));
            return true;
        }
        if (args.length == 0) {
            sender.sendMessage(prefix() + getMsg("help", "&e/cl give <玩家> <淬炼石> [数量]  &7|  &e/cl list  &7|  &e/cl reload"));
            return true;
        }
        String sub = args[0].toLowerCase();
        if (sub.equals("give")) {
            return give(sender, args);
        }
        if (sub.equals("list")) {
            sender.sendMessage(prefix() + getMsg("list-header", "&e可用淬炼石:"));
            for (StoneType st : stones.values()) {
                sender.sendMessage(ItemUtil.color("  &7- &f" + st.id + " &7(" + ItemUtil.stripColor(ItemUtil.color(st.displayName))
                        + "&7) 成功率 " + (int) (st.successRate * 100) + "%"));
            }
            return true;
        }
        if (sub.equals("reload")) {
            loadAll();
            sender.sendMessage(prefix() + getMsg("reloaded", "&a配置已重新加载"));
            return true;
        }
        sender.sendMessage(prefix() + getMsg("unknown-sub", "&c未知子命令"));
        return true;
    }

    private boolean give(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(prefix() + getMsg("give-usage", "&e用法: /cl give <玩家> <淬炼石> [数量]"));
            return true;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage(prefix() + getMsg("player-not-found", "&c找不到玩家"));
            return true;
        }
        StoneType stone = stones.get(args[2].toLowerCase());
        if (stone == null) {
            sender.sendMessage(prefix() + getMsg("stone-not-found", "&c没有这种淬炼石"));
            return true;
        }
        int amount = 1;
        if (args.length >= 4) {
            try {
                amount = Math.max(1, Math.min(64, Integer.parseInt(args[3])));
            } catch (NumberFormatException ignored) {
            }
        }
        List<ItemStack> drops = new ArrayList<ItemStack>();
        for (int i = 0; i < amount; i++) {
            drops.add(ItemUtil.createStone(stone));
        }
        for (ItemStack drop : drops) {
            if (target.getInventory().firstEmpty() == -1) {
                target.getWorld().dropItemNaturally(target.getLocation(), drop);
            } else {
                target.getInventory().addItem(drop);
            }
        }
        sender.sendMessage(prefix() + getMsg("give-success", "&a已给予 &f%player% &a%amount% 颗 &f%stone%")
                .replace("%player%", target.getName())
                .replace("%amount%", String.valueOf(amount))
                .replace("%stone%", ItemUtil.stripColor(ItemUtil.color(stone.displayName))));
        return true;
    }
}
