package com.dsh.refine;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 属性定义（来自 items.yml）
 * key 英文键，name 中文显示名，percent 是否百分比
 */
public class AttrDef {
    public final String key;
    public final String name;
    public final boolean percent;
    public final String format;   // 例如 "攻击力: §c+%s"
    public final int defaultValue;

    public AttrDef(String key, String name, boolean percent, String format, int defaultValue) {
        this.key = key;
        this.name = name;
        this.percent = percent;
        this.format = format;
        this.defaultValue = defaultValue;
    }

    public String render(int value) {
        if (format != null && !format.isEmpty()) {
            return format.replace("%s", String.valueOf(value));
        }
        String suffix = percent ? "%" : "";
        return "§7" + name + ": §c+" + value + suffix;
    }
}
