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
    public final double successRate;
    public final Map<String, int[]> gains = new LinkedHashMap<>();

    public StoneType(String id, Material material, short data, String displayName,
                     List<String> lore, double successRate) {
        this.id = id;
        this.material = material;
        this.data = data;
        this.displayName = displayName;
        this.lore = lore;
        this.successRate = successRate;
    }
}
