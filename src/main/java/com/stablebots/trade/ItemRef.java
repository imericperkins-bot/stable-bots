package com.stablebots.trade;

import java.util.Set;

/** A reference to an item kind: key (sword, chestplate, golden_apple...), quantity, min tier, Protection/Sharpness level. */
public record ItemRef(String key, int qty, int tier, int prot, int sharp) {
    public static final Set<String> GEAR = Set.of("sword", "helmet", "chestplate", "leggings", "boots", "armor");
    public static final String[] ARMOR = {"chestplate", "leggings", "helmet", "boots"};

    public boolean gear() { return GEAR.contains(key); }

    public static String roman(int n) {
        return switch (n) { case 1 -> "I"; case 2 -> "II"; case 3 -> "III"; case 4 -> "IV"; case 5 -> "V"; default -> String.valueOf(n); };
    }

    public static String tierName(int t) {
        return switch (t) { case 5 -> "netherite"; case 4 -> "diamond"; case 3 -> "iron"; case 2 -> "stone"; case 1 -> "wooden"; default -> ""; };
    }

    /** Natural-language name, e.g. "Protection IV diamond chestplate" or "golden apples". */
    public String label() {
        String base = switch (key) {
            case "armor" -> "armor"; case "golden_apple" -> "golden apples"; case "totem" -> "totems"; case "arrow" -> "arrows";
            case "blocks" -> "building blocks"; case "diamond" -> "diamonds"; case "potion" -> "potions"; case "food" -> "food";
            default -> key;
        };
        if (!gear()) return base;
        StringBuilder sb = new StringBuilder();
        if (prot > 0) sb.append("Protection ").append(roman(prot)).append(' ');
        if (sharp > 0) sb.append("Sharpness ").append(roman(sharp)).append(' ');
        if (tier > 0) { String tn = tierName(tier); if (!key.equals("sword") && tier == 2) tn = "chainmail"; sb.append(tn).append(' '); }
        return sb.append(base).toString().trim();
    }
}
