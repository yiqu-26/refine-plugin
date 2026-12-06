package com.dsh.refine;

import org.bukkit.Material;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 星数属性表（stars.yml）
 *
 * 武器：default / items 里的 1~18 星属性，限制为攻击/暴击类
 * 护甲：按部位分开配置（helmet / chestplate / leggings / boots），限制为生命/护甲/防御类
 * Lore：按类别配置（weapon / armor，也可以再细分部位）
 */
public class StarTable {

    /** 默认表：star -> (属性 key -> 数值) */
    public final Map<Integer, Map<String, Integer>> defaults = new LinkedHashMap<Integer, Map<String, Integer>>();
    /** 物品覆盖表：Material -> star -> 属性（一般给武器用） */
    public final Map<Material, Map<Integer, Map<String, Integer>>> items =
            new LinkedHashMap<Material, Map<Integer, Map<String, Integer>>>();

    /** 护甲分部位表：helmet/chestplate/leggings/boots -> star -> 属性 */
    public final Map<String, Map<Integer, Map<String, Integer>>> armorSlots =
            new LinkedHashMap<String, Map<Integer, Map<String, Integer>>>();

    /** 自定义 Lore：类别 -> star -> 行（weapon/armor/helmet/chestplate/leggings/boots） */
    public final Map<String, Map<Integer, List<String>>> lore =
            new LinkedHashMap<String, Map<Integer, List<String>>>();

    public int maxStars = 18;

    public final Set<String> weaponAttrs = new HashSet<String>(Arrays.asList(
            "attack-damage", "crit-chance", "crit-damage"));
    public final Set<String> armorAttrs = new HashSet<String>(Arrays.asList(
            "max-health", "armor", "defense"));

    /** 允许生成属性的护甲材质前缀：钻石 / 铁 / 金，其他护甲（皮革、锁链等）一律不给属性 */
    public final Set<String> armorTiers = new HashSet<String>(Arrays.asList("DIAMOND", "IRON", "GOLD"));

    /** 这个护甲材质是否在允许列表里 */
    public boolean isAllowedArmor(Material material) {
        if (armorSlot(material) == null) {
            return false;
        }
        String name = material.name();
        for (String tier : armorTiers) {
            if (name.startsWith(tier + "_")) {
                return true;
            }
        }
        return false;
    }

    /** 物品是不是护甲 */
    public static boolean isArmor(Material material) {
        return armorSlot(material) != null;
    }

    /** 护甲部位：helmet / chestplate / leggings / boots，非护甲返回 null */
    public static String armorSlot(Material material) {
        if (material == null) {
            return null;
        }
        String name = material.name();
        if (name.endsWith("_HELMET")) {
            return "helmet";
        }
        if (name.endsWith("_CHESTPLATE")) {
            return "chestplate";
        }
        if (name.endsWith("_LEGGINGS")) {
            return "leggings";
        }
        if (name.endsWith("_BOOTS")) {
            return "boots";
        }
        return null;
    }

    /** 取某个物品在指定星数下的属性（按类别与部位过滤） */
    public Map<String, Integer> attrsFor(Material material, int star) {
        Map<String, Integer> out = new LinkedHashMap<String, Integer>();
        String slot = armorSlot(material);
        if (slot != null) {
            // 护甲：只有钻石/铁/金防具才生成属性；其他材质直接返回空
            if (!isAllowedArmor(material)) {
                return out;
            }
            // 护甲：完全由 armor-stars 里对应部位的表决定，不混入武器 default
            Map<Integer, Map<String, Integer>> table = armorSlots.get(slot);
            if (table != null && table.containsKey(star)) {
                out.putAll(table.get(star));
            }
            return out;
        }
        // 武器：default 打底，物品覆盖逐项覆盖，只保留攻击/暴击类
        Map<String, Integer> base = defaults.get(star);
        if (base != null) {
            out.putAll(base);
        }
        Map<Integer, Map<String, Integer>> table = items.get(material);
        if (table != null) {
            Map<String, Integer> v = table.get(star);
            if (v != null) {
                out.putAll(v);
            }
        }
        out.keySet().retainAll(weaponAttrs);
        return out;
    }

    /** 取自定义 Lore：护甲先找部位，再找 armor；武器用 weapon */
    public List<String> loreFor(Material material, int star) {
        String slot = armorSlot(material);
        String category = slot == null ? "weapon" : slot;
        List<String> lines = lookup(category, star);
        if (lines == null && slot != null) {
            lines = lookup("armor", star);
        }
        if (lines == null) {
            lines = lookup("weapon", star);
        }
        return lines;
    }

    private List<String> lookup(String category, int star) {
        Map<Integer, List<String>> map = lore.get(category);
        return map == null ? null : map.get(star);
    }
}
