package com.dsh.refine;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 物品工具：淬炼石生成 / 装备淬炼数据读写
 *
 * 隐藏数据行（黑色，背包里看不见）：
 *   §0#cl:<星数>|<属性key:值,key:值>|<base64(原始名字)>
 */
public final class ItemUtil {

    public static final String TAG_PREFIX = "\u00a70#cl:";
    public static final String STONE_TAG_PREFIX = "\u00a70#cl-stone:";

    private ItemUtil() {
    }

    public static String color(String s) {
        return s == null ? "" : ChatColor.translateAlternateColorCodes('&', s);
    }

    public static String stripColor(String s) {
        return s == null ? "" : ChatColor.stripColor(s);
    }

    /** 生成一颗淬炼石 */
    public static ItemStack createStone(StoneType stone) {
        ItemStack item = new ItemStack(stone.material, 1, stone.data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color(stone.displayName));
        List<String> lore = new ArrayList<String>();
        for (String line : stone.lore) {
            lore.add(color(line));
        }
        lore.add(STONE_TAG_PREFIX + stone.id);
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    /** 判断物品是不是淬炼石，返回对应类型 id，否则 null */
    public static String getStoneId(ItemStack item, Map<String, StoneType> stones) {
        if (item == null || item.getType() == Material.AIR) {
            return null;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null || !meta.hasLore()) {
            return null;
        }
        for (String line : meta.getLore()) {
            if (line != null && line.startsWith(STONE_TAG_PREFIX)) {
                String id = ChatColor.stripColor(line.substring(STONE_TAG_PREFIX.length())).trim();
                if (stones.containsKey(id)) {
                    return id;
                }
            }
        }
        return null;
    }

    /** 读取隐藏数据行 */
    private static String[] readTag(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) {
            return null;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null || !meta.hasLore()) {
            return null;
        }
        for (String line : meta.getLore()) {
            if (line != null && line.startsWith(TAG_PREFIX)) {
                String raw = ChatColor.stripColor(line.substring(TAG_PREFIX.length()));
                return raw.split("\\|", -1);
            }
        }
        return null;
    }

    public static int getStars(ItemStack item) {
        String[] parts = readTag(item);
        if (parts == null || parts.length < 1) {
            return 0;
        }
        try {
            return Integer.parseInt(parts[0].trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public static Map<String, Integer> getAttrs(ItemStack item) {
        Map<String, Integer> out = new LinkedHashMap<String, Integer>();
        String[] parts = readTag(item);
        if (parts == null || parts.length < 2 || parts[1].isEmpty()) {
            return out;
        }
        for (String pair : parts[1].split(",")) {
            int idx = pair.indexOf(':');
            if (idx <= 0) {
                continue;
            }
            try {
                out.put(pair.substring(0, idx).trim(), Integer.parseInt(pair.substring(idx + 1).trim()));
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    public static String getBaseName(ItemStack item) {
        String[] parts = readTag(item);
        if (parts != null && parts.length >= 3 && !parts[2].isEmpty()) {
            try {
                return new String(Base64.getDecoder().decode(parts[2]), StandardCharsets.UTF_8);
            } catch (IllegalArgumentException ignored) {
            }
        }
        ItemMeta meta = item == null ? null : item.getItemMeta();
        return meta != null && meta.hasDisplayName() ? meta.getDisplayName() : null;
    }

    /**
     * 把淬炼结果写回物品：星数、属性、名字后缀、可见 lore
     */
    public static void write(ItemStack item, int stars, Map<String, Integer> attrs,
                             String baseName, RefinePlugin plugin) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }
        List<String> lore = new ArrayList<String>();
        lore.add(color(plugin.getMsg("lore-header", "&6[淬炼属性]")));
        for (AttrDef def : plugin.getAttrDefs().values()) {
            Integer v = attrs.get(def.key);
            if (v != null && v != 0) {
                lore.add(ItemUtil.color(def.render(v)));
            }
        }
        if (stars > 0) {
            lore.add(color(plugin.getMsg("lore-stars", "&d★ ")) + chineseNumber(stars) + color(plugin.getMsg("lore-stars-suffix", "星淬炼")));
        }
        StringBuilder attrPart = new StringBuilder();
        for (Map.Entry<String, Integer> e : attrs.entrySet()) {
            if (e.getValue() == null || e.getValue() == 0) {
                continue;
            }
            if (attrPart.length() > 0) {
                attrPart.append(',');
            }
            attrPart.append(e.getKey()).append(':').append(e.getValue());
        }
        String base64Name = "";
        if (baseName != null) {
            base64Name = Base64.getEncoder().encodeToString(baseName.getBytes(StandardCharsets.UTF_8));
        }
        lore.add(TAG_PREFIX + stars + "|" + attrPart + "|" + base64Name);
        meta.setLore(lore);
        String plain = baseName == null ? "" : baseName;
        if (stars > 0) {
            meta.setDisplayName(plain + color(plugin.getMsg("name-suffix", " &d★")) + chineseNumber(stars) + color("星"));
        } else {
            meta.setDisplayName(plain);
        }
        item.setItemMeta(meta);
    }

    /** 中文数字（1-99），用于“九星淬炼”这种显示 */
    public static String chineseNumber(int n) {
        String[] digits = {"零", "一", "二", "三", "四", "五", "六", "七", "八", "九"};
        if (n <= 0) {
            return digits[0];
        }
        if (n < 10) {
            return digits[n];
        }
        if (n < 20) {
            return "十" + (n % 10 == 0 ? "" : digits[n % 10]);
        }
        if (n < 100) {
            return digits[n / 10] + "十" + (n % 10 == 0 ? "" : digits[n % 10]);
        }
        return String.valueOf(n);
    }
}
