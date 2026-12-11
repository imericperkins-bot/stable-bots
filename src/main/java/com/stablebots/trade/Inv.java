package com.stablebots.trade;

import com.stablebots.bot.BotPlayer;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKeys;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Read-only helpers over a bot's own inventory (slots 0-35 main, 36-39 armor, 40 offhand). */
public final class Inv {
    private Inv() {}

    public static final String[] KEYS = {"sword", "helmet", "chestplate", "leggings", "boots", "golden_apple", "totem",
            "arrow", "food", "potion", "blocks", "diamond", "bow"};

    private static final Set<String> BLOCKS = Set.of("cobblestone", "stone", "dirt", "netherrack", "obsidian",
            "cobbled_deepslate", "scaffolding", "end_stone");

    public static String path(ItemStack s) { return Registries.ITEM.getId(s.getItem()).getPath(); }

    public static int tierOf(String p) {
        if (p.startsWith("netherite")) return 5;
        if (p.startsWith("diamond")) return 4;
        if (p.startsWith("iron")) return 3;
        if (p.startsWith("chainmail") || p.startsWith("stone")) return 2;
        if (p.startsWith("golden") || p.startsWith("wooden") || p.startsWith("leather") || p.startsWith("turtle")) return 1;
        return 0;
    }

    public static boolean matches(ItemStack s, String key) {
        if (s == null || s.isEmpty()) return false;
        return matches(s, path(s), key);
    }

    private static boolean matches(ItemStack s, String p, String key) {
        return switch (key) {
            case "sword" -> p.endsWith("_sword");
            case "helmet" -> p.endsWith("_helmet");
            case "chestplate" -> p.endsWith("_chestplate");
            case "leggings" -> p.endsWith("_leggings");
            case "boots" -> p.endsWith("_boots");
            case "golden_apple" -> p.equals("golden_apple") || p.equals("enchanted_golden_apple");
            case "totem" -> p.equals("totem_of_undying");
            case "arrow" -> p.equals("arrow");
            case "bow" -> p.equals("bow");
            case "food" -> s.contains(DataComponentTypes.FOOD) && !p.equals("golden_apple") && !p.equals("enchanted_golden_apple");
            case "potion" -> p.equals("potion") || p.equals("splash_potion");
            case "blocks" -> BLOCKS.contains(p) || p.endsWith("_planks");
            case "diamond" -> p.equals("diamond");
            default -> false;
        };
    }

    public static int count(BotPlayer b, String key) {
        int n = 0;
        for (int i = 0; i <= 40; i++) { ItemStack s = b.getInventory().getStack(i); if (matches(s, key)) n += s.getCount(); }
        return n;
    }

    public static Map<String, Integer> summary(BotPlayer b) {
        Map<String, Integer> m = new HashMap<>();
        for (String k : KEYS) m.put(k, 0);
        for (int i = 0; i <= 40; i++) {                                 // one pass, one registry lookup per stack
            ItemStack s = b.getInventory().getStack(i);
            if (s.isEmpty()) continue;
            String p = path(s);
            for (String k : KEYS) if (matches(s, p, k)) m.merge(k, s.getCount(), Integer::sum);
        }
        return m;
    }

    /** Protection (prot=true) or Sharpness level on a stack. */
    public static int enchant(BotPlayer b, ItemStack s, boolean prot) {
        try {
            var reg = b.world().getRegistryManager().getOrThrow(RegistryKeys.ENCHANTMENT);
            return reg.getOptional(prot ? Enchantments.PROTECTION : Enchantments.SHARPNESS)
                    .map(e -> EnchantmentHelper.getLevel(e, s)).orElse(0);
        } catch (Throwable t) { return 0; }
    }

    /** True if some single piece (worn or carried) meets tier AND enchant requirements. */
    public static boolean hasPiece(BotPlayer b, String key, int tier, int prot, int sharp) {
        for (int i = 0; i <= 40; i++) {
            ItemStack s = b.getInventory().getStack(i);
            if (!matches(s, key) || tierOf(path(s)) < tier) continue;
            if (prot > 0 && enchant(b, s, true) < prot) continue;
            if (sharp > 0 && enchant(b, s, false) < sharp) continue;
            return true;
        }
        return false;
    }
}
