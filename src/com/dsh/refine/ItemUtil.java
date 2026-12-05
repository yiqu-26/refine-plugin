package com.dsh.refine;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 物品工具：星数隐藏标记、淬炼 Lore 生成、还原未淬炼状态
 *
 * 隐藏数据行（黑色不可见）：§0#cl:<星数>
 * 物品自身的 Material / ID / 名字都不改动，只在 Lore 里追加属性。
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

    /** 读取星数（0 表示未淬炼） */
    public static int getStars(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) {
            return 0;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null || !meta.hasLore()) {
            return 0;
        }
        for (String line : meta.getLore()) {
            if (line != null && line.startsWith(TAG_PREFIX)) {
                String raw = ChatColor.stripColor(line.substring(TAG_PREFIX.length())).trim();
                try {
                    return Integer.parseInt(raw);
                } catch (NumberFormatException ignored) {
                    return 0;
                }
            }
        }
        return 0;
    }

    /** 把星数与属性写到物品 Lore 上（名字、材质都不动） */
    public static void apply(ItemStack item, int stars, Map<String, Integer> attrs, RefinePlugin plugin) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }
        List<String> lore = new ArrayList<String>();
        lore.add(color(plugin.getMsg("lore-header", "&6[淬炼属性]")));
        lore.add(color(plugin.getMsg("lore-star-line", "&d★ %s 星淬炼")).replace("%s", String.valueOf(stars)));
        List<String> custom = plugin.getStarTable().loreFor(item.getType(), stars);
        if (custom != null) {
            for (String raw : custom) {
                String line = raw;
                for (Map.Entry<String, Integer> e : attrs.entrySet()) {
                    line = line.replace("%" + e.getKey() + "%", String.valueOf(e.getValue()));
                }
                line = line.replace("%star%", String.valueOf(stars));
                lore.add(color(line));
            }
        } else {
            for (AttrDef def : plugin.getAttrDefs().values()) {
                Integer v = attrs.get(def.key);
                if (v != null && v != 0) {
                    lore.add(color(def.render(v)));
                }
            }
        }
        lore.add(TAG_PREFIX + stars);
        meta.setLore(lore);
        item.setItemMeta(meta);
    }

    /** 还原成没淬炼过的样子（保留附魔与耐久） */
    public static ItemStack reset(ItemStack item) {
        ItemStack copy = item.clone();
        ItemMeta meta = copy.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(null);
            meta.setLore(null);
            copy.setItemMeta(meta);
        }
        return copy;
    }
}
