package com.dsh.refine;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.TabCompleter;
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
public class RefinePlugin extends JavaPlugin implements CommandExecutor, TabCompleter {

    private final Map<String, AttrDef> attrDefs = new LinkedHashMap<String, AttrDef>();
    private final Map<String, StoneType> stones = new LinkedHashMap<String, StoneType>();
    private final Set<Material> refinable = EnumSet.noneOf(Material.class);
    private final StarTable starTable = new StarTable();
    private FileConfiguration messages;
    private EquipmentListener equipmentListener;
    private ScoreboardManager scoreboardManager;
    private HealthDisplay healthDisplay;

    private int refineSeconds = 8;
    private int failLoss = 1;
    private boolean disableStarvation = true;

    @Override
    public void onEnable() {
        copyResource("config.yml");
        copyResource("items.yml");
        copyResource("stones.yml");
        copyResource("stars.yml");
        copyResource("scoreboard.yml");
        copyResource("overhead.yml");
        copyResource("messages.yml");
        loadAll();
        equipmentListener = new EquipmentListener(this);
        getServer().getPluginManager().registerEvents(equipmentListener, this);
        getServer().getPluginManager().registerEvents(new FurnaceListener(this), this);
        // 每秒刷新一次玩家的生命上限/移速（穿脱护甲、淬炼完成都能及时生效）
        getServer().getScheduler().runTaskTimer(this, new Runnable() {
            @Override
            public void run() {
                for (Player online : Bukkit.getOnlinePlayers()) {
                    equipmentListener.applyStats(online);
                }
            }
        }, 20L, 20L);
        registerRecipes();
        scoreboardManager = new ScoreboardManager(this);
        scoreboardManager.load();
        scoreboardManager.start();
        for (Player online : Bukkit.getOnlinePlayers()) {
            scoreboardManager.apply(online);
        }
        healthDisplay = new HealthDisplay(this);
        getServer().getPluginManager().registerEvents(healthDisplay, this);
        healthDisplay.reload();
        healthDisplay.start();
        getCommand("cl").setExecutor(this);
        getCommand("cl").setTabCompleter(this);
        getLogger().info("Refine enabled: " + attrDefs.size() + " attributes, " + stones.size() + " stones");
    }

    @Override
    public void onDisable() {
        if (scoreboardManager != null) {
            scoreboardManager.stop();
        }
        if (healthDisplay != null) {
            healthDisplay.stop();
        }
        // 配方随服务器关闭自动失效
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
        starTable.maxStars = Math.max(1, cfg.getInt("settings.max-stars", 18));
        failLoss = Math.max(0, cfg.getInt("settings.fail-star-loss", 1));
        disableStarvation = cfg.getBoolean("settings.disable-starvation", true);

        List<String> weaponAttrs = cfg.getStringList("attribute-limits.weapon");
        if (!weaponAttrs.isEmpty()) {
            starTable.weaponAttrs.clear();
            starTable.weaponAttrs.addAll(weaponAttrs);
        }
        List<String> armorTiers = cfg.getStringList("armor-tiers");
        if (!armorTiers.isEmpty()) {
            starTable.armorTiers.clear();
            for (String t : armorTiers) {
                starTable.armorTiers.add(t.toUpperCase());
            }
        }
        List<String> armorAttrs = cfg.getStringList("attribute-limits.armor");
        if (!armorAttrs.isEmpty()) {
            starTable.armorAttrs.clear();
            starTable.armorAttrs.addAll(armorAttrs);
        }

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
                ConfigurationSection perStar = s.getConfigurationSection("success-per-star");
                if (perStar != null) {
                    for (String key : perStar.getKeys(false)) {
                        try {
                            st.successByStar.put(Integer.parseInt(key), perStar.getDouble(key));
                        } catch (NumberFormatException ignored) {
                        }
                    }
                }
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

        // 星数属性表
        starTable.defaults.clear();
        starTable.items.clear();
        starTable.armorSlots.clear();
        starTable.lore.clear();
        YamlConfiguration starCfg = loadYaml("stars.yml");
        starTable.maxStars = Math.max(1, starCfg.getInt("max-stars", 18));
        ConfigurationSection defs = starCfg.getConfigurationSection("default");
        if (defs != null) {
            for (String key : defs.getKeys(false)) {
                int star;
                try {
                    star = Integer.parseInt(key);
                } catch (NumberFormatException e) {
                    continue;
                }
                ConfigurationSection defSec = defs.getConfigurationSection(key);
                starTable.defaults.put(star, readAttrMap(defSec));
            }
        }
        ConfigurationSection itemsSec = starCfg.getConfigurationSection("items");
        if (itemsSec != null) {
            for (String matName : itemsSec.getKeys(false)) {
                Material mat = parseMaterial(matName);
                if (mat == null) {
                    continue;
                }
                Map<Integer, Map<String, Integer>> levels = new LinkedHashMap<Integer, Map<String, Integer>>();
                ConfigurationSection lv = itemsSec.getConfigurationSection(matName);
                if (lv != null) {
                    for (String key : lv.getKeys(false)) {
                        int star;
                        try {
                            star = Integer.parseInt(key);
                        } catch (NumberFormatException e) {
                            continue;
                        }
                        levels.put(star, readAttrMap(lv.getConfigurationSection(key)));
                    }
                }
                starTable.items.put(mat, levels);
            }
        }

        // 护甲分部位属性：armor-stars.helmet / chestplate / leggings / boots
        ConfigurationSection armorSec = starCfg.getConfigurationSection("armor-stars");
        if (armorSec != null) {
            for (String slot : armorSec.getKeys(false)) {
                ConfigurationSection slotSec = armorSec.getConfigurationSection(slot);
                if (slotSec == null) {
                    continue;
                }
                Map<Integer, Map<String, Integer>> levels = new LinkedHashMap<Integer, Map<String, Integer>>();
                for (String key : slotSec.getKeys(false)) {
                    try {
                        levels.put(Integer.parseInt(key), readAttrMap(slotSec.getConfigurationSection(key)));
                    } catch (NumberFormatException ignored) {
                    }
                }
                starTable.armorSlots.put(slot.toLowerCase(), levels);
            }
        }

        // 自定义 Lore：lore.weapon / lore.armor / lore.helmet ...
        ConfigurationSection loreSec = starCfg.getConfigurationSection("lore");
        if (loreSec != null) {
            for (String category : loreSec.getKeys(false)) {
                Map<Integer, List<String>> lines = new LinkedHashMap<Integer, List<String>>();
                readCategoryLore(loreSec.getConfigurationSection(category), lines);
                if (!lines.isEmpty()) {
                    starTable.lore.put(category.toLowerCase(), lines);
                }
            }
        }

        messages = loadYaml("messages.yml");
        getLogger().info("星数表: 最高 " + starTable.maxStars + " 星, 默认 "
                + starTable.defaults.size() + " 级, 物品覆盖 " + starTable.items.size() + " 种");
        getLogger().info("配置已加载");
    }

    private void readCategoryLore(ConfigurationSection sec, Map<Integer, List<String>> target) {
        if (sec == null) {
            return;
        }
        for (String key : sec.getKeys(false)) {
            try {
                int star = Integer.parseInt(key);
                List<String> lines = sec.getStringList(key);
                if (!lines.isEmpty()) {
                    target.put(star, lines);
                }
            } catch (NumberFormatException ignored) {
            }
        }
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


    private Map<String, Integer> readAttrMap(ConfigurationSection sec) {
        Map<String, Integer> map = new LinkedHashMap<String, Integer>();
        if (sec == null) {
            return map;
        }
        for (String key : sec.getKeys(false)) {
            if (key.equalsIgnoreCase("lore")) {
                continue;
            }
            map.put(key, sec.getInt(key));
        }
        return map;
    }

    public StarTable getStarTable() {
        return starTable;
    }

    public int getMaxStars() {
        return starTable.maxStars;
    }

    public boolean isDisableStarvation() {
        return disableStarvation;
    }

    public int getFailLoss() {
        return failLoss;
    }

    /** 给所有可淬炼物品注册原版熔炉配方（输入自己），这样才有原版进度条与产物格 */
    private void registerRecipes() {
        for (Material material : refinable) {
            org.bukkit.inventory.FurnaceRecipe recipe =
                    new org.bukkit.inventory.FurnaceRecipe(new ItemStack(material), material);
            Bukkit.addRecipe(recipe);
        }
    }

    public ScoreboardManager getScoreboardManager() {
        return scoreboardManager;
    }

    public org.bukkit.configuration.file.YamlConfiguration loadYamlPublic(String name) {
        return loadYaml(name);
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

    private void sendHelp(CommandSender sender) {
        sender.sendMessage(ItemUtil.color("&8&m--------------------------------"));
        sender.sendMessage(ItemUtil.color("&6&l淬炼装备 &7指令列表"));
        sender.sendMessage(ItemUtil.color("&e/cl help &7- 显示这个帮助"));
        sender.sendMessage(ItemUtil.color("&e/cl give <玩家> <淬炼石> [数量] &7- 给予淬炼石"));
        sender.sendMessage(ItemUtil.color("&e/cl setstar [玩家] <星数> &7- 设置手持物品星数（0=还原）"));
        sender.sendMessage(ItemUtil.color("&e/cl stats &7- 查看自己当前装备属性"));
        sender.sendMessage(ItemUtil.color("&e/cl info &7- 查看星数表/配方诊断"));
        sender.sendMessage(ItemUtil.color("&e/cl list &7- 列出所有淬炼石"));
        sender.sendMessage(ItemUtil.color("&e/cl reload &7- 重载配置"));
        sender.sendMessage(ItemUtil.color("&7除 &f/cl help &7外，其余指令都需要 &cOP &7权限"));
        sender.sendMessage(ItemUtil.color("&8&m--------------------------------"));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("cl")) {
            return false;
        }
        // /cl 和 /cl help 所有人都能看；其余子命令只有 OP 可用
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            sendHelp(sender);
            return true;
        }
        if (!sender.hasPermission("refine.admin") && !sender.isOp()) {
            sender.sendMessage(prefix() + getMsg("no-permission", "&c你没有权限，只有 /cl help 可以查看"));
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
        if (sub.equals("info")) {
            int recipes = Bukkit.getRecipesFor(new ItemStack(Material.DIAMOND_SWORD)).size();
            sender.sendMessage(prefix() + ItemUtil.color("&e最高星数: &f" + starTable.maxStars
                    + " &7| &e可淬炼物品: &f" + refinable.size()
                    + " &7| &e钻石剑熔炉配方: &f" + recipes));
            java.util.Map<String, Integer> demo = starTable.attrsFor(Material.DIAMOND_SWORD, 3);
            sender.sendMessage(prefix() + ItemUtil.color("&73 星钻石剑属性: &f" + demo));
            java.util.Map<String, Integer> demo2 = starTable.attrsFor(Material.DIAMOND_CHESTPLATE, 3);
            sender.sendMessage(prefix() + ItemUtil.color("&73 星钻石甲属性: &f" + demo2));
            sender.sendMessage(prefix() + ItemUtil.color("&73 星头盔属性: &f"
                    + starTable.attrsFor(Material.DIAMOND_HELMET, 3)
                    + " &7| &73 星靴子属性: &f" + starTable.attrsFor(Material.DIAMOND_BOOTS, 3)));
            sender.sendMessage(prefix() + ItemUtil.color("&73 星皮革胸甲属性(应为空): &f"
                    + starTable.attrsFor(Material.LEATHER_CHESTPLATE, 3)));
            List<String> wl = starTable.loreFor(Material.DIAMOND_SWORD, 3);
            List<String> al = starTable.loreFor(Material.DIAMOND_CHESTPLATE, 3);
            sender.sendMessage(prefix() + ItemUtil.color("&7武器 3 星 Lore 行数: &f" + (wl == null ? 0 : wl.size())
                    + " &7护甲 3 星 Lore 行数: &f" + (al == null ? 0 : al.size())));
            return true;
        }
        if (sub.equals("setstar")) {
            return setStar(sender, args);
        }
        if (sub.equals("who")) {
            Player target = args.length >= 2 ? Bukkit.getPlayerExact(args[1]) : (sender instanceof Player ? (Player) sender : null);
            if (target == null) {
                sender.sendMessage(prefix() + ItemUtil.color("&c找不到玩家"));
                return true;
            }
            sender.sendMessage(prefix() + ItemUtil.color("&e" + target.getName()
                    + " &7血量=&f" + String.format("%.2f", target.getHealth()) + "&7/&f" + String.format("%.2f", target.getMaxHealth())
                    + " &7饥饿=&f" + target.getFoodLevel() + " &7饱和=&f" + String.format("%.2f", target.getSaturation())
                    + " &7移速=&f" + String.format("%.3f", target.getWalkSpeed())));
            sender.sendMessage(prefix() + ItemUtil.color("&7位置: &f" + target.getWorld().getName() + " "
                    + String.format("%.1f", target.getLocation().getX()) + ", "
                    + String.format("%.1f", target.getLocation().getY()) + ", "
                    + String.format("%.1f", target.getLocation().getZ())
                    + " &7飞行=&f" + target.isFlying() + " &7游戏模式=&f" + target.getGameMode()));
            return true;
        }
        if (sub.equals("stats")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(prefix() + ItemUtil.color("&c该指令只能玩家使用"));
                return true;
            }
            Player p = (Player) sender;
            Map<String, Integer> totals = equipmentListener.totals(p);
            sender.sendMessage(ItemUtil.color("&8&m----------------------------"));
            sender.sendMessage(ItemUtil.color("&6&l当前装备淬炼属性"));
            boolean any = false;
            for (AttrDef def : attrDefs.values()) {
                Integer v = totals.get(def.key);
                if (v != null && v != 0) {
                    sender.sendMessage(ItemUtil.color("&e" + def.name + ": &f+" + v + (def.percent ? "%" : "")));
                    any = true;
                }
            }
            if (!any) {
                sender.sendMessage(ItemUtil.color("&7(没有任何淬炼属性，先穿/拿带星的装备)"));
            }
            int armor = totals.containsKey("armor") ? totals.get("armor") : 0;
            int defense = totals.containsKey("defense") ? totals.get("defense") : 0;
            double reduction = Math.min(80.0, armor * 4.0 + defense);
            sender.sendMessage(ItemUtil.color("&8&m----------------------------"));
            sender.sendMessage(ItemUtil.color("&6&l实际效果"));
            sender.sendMessage(ItemUtil.color("&7总减伤: &f" + String.format("%.1f", reduction) + "% &8(护甲 " + armor + " 点 ×4% + 防御 " + defense + "%)"));
            sender.sendMessage(ItemUtil.color("&7移动速度: &f" + String.format("%.3f", p.getWalkSpeed()) + " &8(基础 0.200)"));
            sender.sendMessage(ItemUtil.color("&7生命上限: &f" + String.format("%.1f", p.getMaxHealth())));
            sender.sendMessage(ItemUtil.color("&8&m----------------------------"));
            return true;
        }
        if (sub.equals("reload")) {
            loadAll();
            if (scoreboardManager != null) {
                scoreboardManager.load();
                scoreboardManager.start();
                for (Player online : Bukkit.getOnlinePlayers()) {
                    scoreboardManager.apply(online);
                }
            }
            if (healthDisplay != null) {
                healthDisplay.stop();
                healthDisplay.reload();
                healthDisplay.start();
            }
            sender.sendMessage(prefix() + getMsg("reloaded", "&a配置已重新加载"));
            return true;
        }
        sender.sendMessage(prefix() + getMsg("unknown-sub", "&c未知子命令"));
        return true;
    }


    @Override
    public java.util.List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        java.util.List<String> out = new ArrayList<String>();
        boolean op = sender.hasPermission("refine.admin") || sender.isOp();
        if (args.length == 1) {
            out.add("help");
            if (op) {
                out.addAll(java.util.Arrays.asList("give", "setstar", "stats", "info", "list", "reload"));
            }
            return filter(out, args[0]);
        }
        String sub = args[0].toLowerCase();
        if (!op) {
            return out;
        }
        if (args.length == 2) {
            if (sub.equals("give") || sub.equals("setstar")) {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    out.add(p.getName());
                }
                return filter(out, args[1]);
            }
        }
        if (args.length == 3) {
            if (sub.equals("give")) {
                out.addAll(stones.keySet());
                return filter(out, args[2]);
            }
            if (sub.equals("setstar")) {
                for (int i = 0; i <= starTable.maxStars; i++) {
                    out.add(String.valueOf(i));
                }
                return filter(out, args[2]);
            }
        }
        if (args.length == 4 && sub.equals("give")) {
            out.addAll(java.util.Arrays.asList("1", "5", "10", "32", "64"));
            return filter(out, args[3]);
        }
        return out;
    }

    private java.util.List<String> filter(java.util.List<String> list, String prefix) {
        java.util.List<String> out = new ArrayList<String>();
        String p = prefix == null ? "" : prefix.toLowerCase();
        for (String s : list) {
            if (s.toLowerCase().startsWith(p)) {
                out.add(s);
            }
        }
        return out;
    }

    /** /cl setstar <星数>  或  /cl setstar <玩家> <星数>：把手持物品设成指定星数并按物品类型套用属性表 */
    private boolean setStar(CommandSender sender, String[] args) {
        Player target;
        int stars;
        if (args.length == 2) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(prefix() + getMsg("setstar-usage", "&e用法: /cl setstar <玩家> <星数>"));
                return true;
            }
            target = (Player) sender;
            try {
                stars = Integer.parseInt(args[1]);
            } catch (NumberFormatException e) {
                sender.sendMessage(prefix() + getMsg("setstar-usage", "&e用法: /cl setstar <玩家> <星数>"));
                return true;
            }
        } else if (args.length == 3) {
            target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                sender.sendMessage(prefix() + getMsg("player-not-found", "&c找不到该玩家"));
                return true;
            }
            try {
                stars = Integer.parseInt(args[2]);
            } catch (NumberFormatException e) {
                sender.sendMessage(prefix() + getMsg("setstar-usage", "&e用法: /cl setstar <玩家> <星数>"));
                return true;
            }
        } else {
            sender.sendMessage(prefix() + getMsg("setstar-usage", "&e用法: /cl setstar <玩家> <星数>"));
            return true;
        }

        ItemStack hand = target.getItemInHand();
        if (hand == null || hand.getType() == Material.AIR) {
            sender.sendMessage(prefix() + getMsg("setstar-noitem", "&c目标手上没有物品"));
            return true;
        }
        if (!isRefinable(hand)) {
            sender.sendMessage(prefix() + getMsg("setstar-notrefinable", "&c这个物品不在可淬炼列表里"));
            return true;
        }

        boolean clamped = stars > starTable.maxStars;
        if (stars > starTable.maxStars) {
            stars = starTable.maxStars;
        }
        if (stars < 0) {
            stars = 0;
        }

        if (stars == 0) {
            target.setItemInHand(ItemUtil.reset(hand));
        } else {
            ItemStack copy = hand.clone();
            copy.setAmount(1);
            ItemUtil.apply(copy, stars, starTable.attrsFor(copy.getType(), stars), this);
            target.setItemInHand(copy);
        }
        equipmentListener.applyStats(target);

        sender.sendMessage(prefix() + getMsg("setstar-success",
                "&a已把 &f%player% &a的 &f%item% &a设为 &e%stars% &a星")
                .replace("%player%", target.getName())
                .replace("%item%", hand.getType().name())
                .replace("%stars%", String.valueOf(stars)));
        if (clamped) {
            sender.sendMessage(prefix() + getMsg("setstar-clamped", "&7已按最高星数 %max% 星处理")
                    .replace("%max%", String.valueOf(starTable.maxStars)));
        }
        if (!target.equals(sender)) {
            target.sendMessage(prefix() + getMsg("setstar-notify", "&7你的 &f%item% &7被设置为 &e%stars% &7星")
                    .replace("%item%", hand.getType().name())
                    .replace("%stars%", String.valueOf(stars)));
        }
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
