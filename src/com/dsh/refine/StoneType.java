package com.dsh.refine;

import org.bukkit.Material;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 淬炼石定义（来自 stones.yml）
 */
public class StoneType {
    public final String id;
    public final Material material;
    public final short data;
    public final String displayName;
    public final List<String> lore;
    /** 基础成功率（0~1） */
    public final double successRate;
    /** 按当前星数单独设置的成功率：star -> rate，没写就用基础成功率 */
    public final Map<Integer, Double> successByStar = new LinkedHashMap<Integer, Double>();
    public final Map<String, int[]> gains = new LinkedHashMap<String, int[]>();

    public StoneType(String id, Material material, short data, String displayName,
                     List<String> lore, double successRate) {
        this.id = id;
        this.material = material;
        this.data = data;
        this.displayName = displayName;
        this.lore = lore;
        this.successRate = successRate;
    }

    /** 当前星数下这颗淬炼石的成功率 */
    public double rateFor(int star) {
        Double rate = successByStar.get(star);
        return rate == null ? successRate : rate;
    }
}
