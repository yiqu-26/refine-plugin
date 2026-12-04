package com.dsh.refine;

import org.bukkit.Material;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 星数属性表：每个物品每一星固定一组属性值（来自 stars.yml）
 */
public class StarTable {

    /** 默认表：star -> (属性 key -> 数值) */
    public final Map<Integer, Map<String, Integer>> defaults = new LinkedHashMap<Integer, Map<String, Integer>>();
    /** 物品覆盖表：Material -> star -> 属性 */
    public final Map<Material, Map<Integer, Map<String, Integer>>> items =
            new LinkedHashMap<Material, Map<Integer, Map<String, Integer>>>();

    public int maxStars = 18;

    /**
     * 取某个物品在指定星数下的属性：先取默认表，再用物品覆盖表逐项覆盖
     * （物品只写了自己关心的属性时，其余属性仍然走默认值）
     */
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
        return out;
    }
}
