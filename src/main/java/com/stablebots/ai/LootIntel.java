package com.stablebots.ai;

import com.stablebots.bot.BotPlayer;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.Comparator;
import java.util.List;

/** Finds useful drops, equips better armor, and keeps the hotbar organised. */
public final class LootIntel {
    private LootIntel() {}

    private static String path(ItemStack s) { return Registries.ITEM.getId(s.getItem()).getPath(); }

    public static double value(ItemStack s) {
        if (s.isEmpty()) return 0;
        String p = path(s);
        if (p.endsWith("_helmet") || p.endsWith("_chestplate") || p.endsWith("_leggings") || p.endsWith("_boots")) return 2 + WeaponClass.tier(p);
        if (p.endsWith("_sword") || p.endsWith("_axe")) return 1 + WeaponClass.tier(p);
        return switch (p) {
            case "totem_of_undying" -> 8;
            case "enchanted_golden_apple" -> 8;
            case "golden_apple" -> 6;
            case "shield" -> 5;
            case "bow", "mace", "trident" -> 4;
            case "arrow" -> 1.5;
            default -> 0;
        };
    }

    /** @return world position of the best nearby drop, or null. */
    public static Vec3d findLoot(BotPlayer bot, double radius) {
        Box box = bot.getBoundingBox().expand(radius);
        List<ItemEntity> items = bot.world().getEntitiesByClass(ItemEntity.class, box, e -> value(e.getStack()) > 0);
        return items.stream()
                .max(Comparator.comparingDouble(e -> value(e.getStack()) / (1 + bot.distanceTo(e))))
                .map(e -> new Vec3d(e.getX(), e.getY(), e.getZ())).orElse(null);
    }

    public static void organise(BotPlayer bot) {
        PlayerInventory inv = bot.getInventory();
        equipBest(bot, EquipmentSlot.HEAD, "_helmet", 39);
        equipBest(bot, EquipmentSlot.CHEST, "_chestplate", 38);
        equipBest(bot, EquipmentSlot.LEGS, "_leggings", 37);
        equipBest(bot, EquipmentSlot.FEET, "_boots", 36);

        moveBest(inv, 0, s -> path(s).endsWith("_sword") ? WeaponClass.tier(path(s)) : -1);
        moveBest(inv, 1, s -> path(s).endsWith("_axe") ? WeaponClass.tier(path(s)) : -1);
        moveBest(inv, 2, s -> path(s).equals("bow") ? 1 : -1);
        moveBest(inv, 3, s -> path(s).equals("enchanted_golden_apple") ? 2 : path(s).equals("golden_apple") ? 1 : -1);
        if (inv.getStack(40).isEmpty()) {
            for (int i = 0; i < 36; i++) {
                String p = path(inv.getStack(i));
                if (p.equals("shield") || p.equals("totem_of_undying")) { inv.setStack(40, inv.getStack(i)); inv.setStack(i, ItemStack.EMPTY); break; }
            }
        }
    }

    private static void equipBest(BotPlayer bot, EquipmentSlot slot, String suffix, int invSlot) {
        PlayerInventory inv = bot.getInventory();
        double cur = inv.getStack(invSlot).isEmpty() ? -1 : WeaponClass.tier(path(inv.getStack(invSlot)));
        int bestIdx = -1; double best = cur;
        for (int i = 0; i < 36; i++) {
            ItemStack s = inv.getStack(i);
            if (s.isEmpty() || !path(s).endsWith(suffix)) continue;
            double t = WeaponClass.tier(path(s));
            if (t > best) { best = t; bestIdx = i; }
        }
        if (bestIdx >= 0) {
            ItemStack worn = inv.getStack(invSlot);
            inv.setStack(invSlot, inv.getStack(bestIdx));
            inv.setStack(bestIdx, worn);
        }
    }

    private static void moveBest(PlayerInventory inv, int hotbarSlot, java.util.function.ToDoubleFunction<ItemStack> score) {
        int best = -1; double bs = -1;
        for (int i = 0; i < 36; i++) { double s = score.applyAsDouble(inv.getStack(i)); if (s > bs) { bs = s; best = i; } }
        if (best < 0 || best == hotbarSlot) return;
        ItemStack a = inv.getStack(hotbarSlot);
        if (score.applyAsDouble(a) >= bs) return;
        inv.setStack(hotbarSlot, inv.getStack(best));
        inv.setStack(best, a);
    }
}
