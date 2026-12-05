package com.dsh.refine;

import org.bukkit.Material;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 星数属性表：每个物品每一星固定一组属性值（来自 stars.yml）
 *
 * 属性按类别过滤：武器只有攻击/暴击，护甲只有生命/护甲/防御。
 * Lore 也按类别自定义：stars.yml 的 lore.weapon / lore.armor 下按星数写列表。
 */
public class StarTable {

    /** 默认表：star -> (属性 key -> 数值) */
    public final Map<Integer, Map<String, Integer>> defaults = new LinkedHashMap<Integer, Map<String, Integer>>();
    /** 物品覆盖表：Material -> star -> 属性 */
    public final Map<Material, Map<Integer, Map<String, Integer>>> items =
            new LinkedHashMap<Material, Map<Integer, Map<String, Integer>>>();

    /** 武器每星 Lore（1~18） */
    public final Map<Integer, List<String>> weaponLore = new LinkedHashMap<Integer, List<String>>();
    /** 护甲每星 Lore（1~18） */
    public final Map<Integer, List<String>> armorLore = new LinkedHashMap<Integer, List<String>>();

    public int maxStars = 18;

    /** 武器允许的属性（config.yml 可改） */
    public final Set<String> weaponAttrs = new HashSet<String>(Arrays.asList(
            "attack-damage", "crit-chance", "crit-damage"));
    /** 护甲允许的属性（config.yml 可改） */
    public final Set<String> armorAttrs = new HashSet<String>(Arrays.asList(
            "max-health", "armor", "defense"));

    /** 判断物品是不是护甲（按材质名后缀） */
    public static boolean isArmor(Material material) {
        if (material == null) {
            return false;
        }
        String name = material.name();
        return name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE")
                || name.endsWith("_LEGGINGS") || name.endsWith("_BOOTS");
    }

    /** 取某个物品在指定星数下的属性（默认表打底，物品覆盖逐项覆盖，再按类别过滤） */
    public Map<String, Integer> attrsFor(Material material, int star) {
        Map<String, Integer> out = new LinkedHashMap<String, Integer>();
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
        Set<String> allowed = isArmor(material) ? armorAttrs : weaponAttrs;
        out.keySet().retainAll(allowed);
        return out;
    }

    /** 取该类别的自定义 Lore；没有配置返回 null（回落到自动生成） */
    public List<String> loreFor(Material material, int star) {
        Map<Integer, List<String>> map = isArmor(material) ? armorLore : weaponLore;
        return map.get(star);
    }
}
