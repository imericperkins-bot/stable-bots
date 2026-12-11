package com.stablebots.ai;

import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;

public enum WeaponClass {
    SWORD, AXE, MACE, TRIDENT, BOW, FIST;

    public static WeaponClass of(ItemStack s) {
        if (s == null || s.isEmpty()) return FIST;
        String p = Registries.ITEM.getId(s.getItem()).getPath();
        if (p.endsWith("_sword")) return SWORD;
        if (p.endsWith("_axe")) return AXE;
        if (p.equals("mace")) return MACE;
        if (p.equals("trident")) return TRIDENT;
        if (p.equals("bow") || p.equals("crossbow")) return BOW;
        return FIST;
    }

    public boolean ranged() { return this == BOW || this == TRIDENT; }

    /** Ticks of charge before release for ranged weapons. */
    public int chargeTicks() { return this == BOW ? 20 : 10; }

    public static double tier(String path) {
        if (path.startsWith("netherite")) return 5;
        if (path.startsWith("diamond")) return 4;
        if (path.startsWith("iron")) return 3;
        if (path.startsWith("chainmail")) return 2.5;
        if (path.startsWith("stone")) return 2;
        if (path.startsWith("golden")) return 1.5;
        if (path.startsWith("turtle")) return 1.5;
        return 1; // wooden / leather
    }
}
