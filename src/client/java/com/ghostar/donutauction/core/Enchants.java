package com.ghostar.donutauction.core;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.ItemEnchantments;

/**
 * 附魔读取：直接读数据组件里的附魔注册表 id 与等级（含储存附魔），
 * 不看 tooltip 文本，中文、英文等任何语言客户端都准确。
 */
public final class Enchants {

    /** 物品的附魔表：注册表 id 路径 -> 等级（含储存附魔）。 */
    public static Map<String, Integer> of(ItemStack stack) {
        Map<String, Integer> result = new LinkedHashMap<>();
        collect(stack.get(DataComponents.ENCHANTMENTS), result);
        collect(stack.get(DataComponents.STORED_ENCHANTMENTS), result);
        return result;
    }

    private static void collect(ItemEnchantments enchants, Map<String, Integer> out) {
        if (enchants == null || enchants.isEmpty()) {
            return;
        }
        for (var entry : enchants.entrySet()) {
            entry.getKey().unwrapKey().ifPresent(key ->
                    out.put(key.identifier().getPath(), entry.getIntValue()));
        }
    }

    private Enchants() {
    }
}
