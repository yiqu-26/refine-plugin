package com.dsh.refine;

import org.bukkit.Material;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 星数属性表：每个物品每一星固定一组属性值（来自 stars.yml）
 * 同时支持每一星自定义 Lore 文本（lore 列表，可用 %属性key% 占位）
 */
public class StarTable {

    /** 默认表：star -> (属性 key -> 数值) */
    public final Map<Integer, Map<String, Integer>> defaults = new LinkedHashMap<Integer, Map<String, Integer>>();
    /** 物品覆盖表：Material -> star -> 属性 */
    public final Map<Material, Map<Integer, Map<String, Integer>>> items =
            new LinkedHashMap<Material, Map<Integer, Map<String, Integer>>>();

    /** 默认每星自定义 Lore */
    public final Map<Integer, List<String>> defaultLore = new LinkedHashMap<Integer, List<String>>();
    /** 物品每星自定义 Lore */
    public final Map<Material, Map<Integer, List<String>>> itemLore =
            new LinkedHashMap<Material, Map<Integer, List<String>>>();

    public int maxStars = 18;

    /** 取某个物品在指定星数下的属性：默认表打底，物品覆盖逐项覆盖 */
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

    /** 取自定义 Lore：物品单独配置优先，其次默认；null 表示用属性自动生成 */
    public List<String> loreFor(Material material, int star) {
        Map<Integer, List<String>> table = itemLore.get(material);
        if (table != null && table.containsKey(star)) {
            return table.get(star);
        }
        return defaultLore.get(star);
    }
}
