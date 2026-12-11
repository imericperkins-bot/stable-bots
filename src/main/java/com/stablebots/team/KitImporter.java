package com.stablebots.team;

import com.google.gson.*;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.util.Identifier;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Reads kit files written by other bot mods. The exact VexBot layout isn't documented anywhere I could find,
 * so this accepts the common JSON shapes:
 *   { "kits": { "name": [ items... ] } }   { "name": { "items": [...], "armor": {...}, "offhand": ... } }
 *   [ { "name": "x", "items": [...] } ]     one kit per file in a folder
 * Items may be "diamond_sword" or { "item"/"id": "minecraft:diamond_sword", "count", "slot", "enchants": {...} }.
 * Unknown items are skipped (and logged). If your file doesn't import, send it to me and I'll match the format exactly.
 */
public final class KitImporter {
    private KitImporter() {}

    private record Entry(ItemStack stack, Integer slot) {}

    public static Map<String, KitDef> read(Path p, RegistryWrapper.WrapperLookup lookup) {
        Map<String, KitDef> out = new TreeMap<>();
        try {
            if (Files.isDirectory(p)) {
                try (var st = Files.list(p)) {
                    for (Path f : st.filter(x -> x.toString().endsWith(".json")).toList()) readFile(f, lookup, out);
                }
            } else readFile(p, lookup, out);
        } catch (Exception e) { System.err.println("[StableBots] kit import failed: " + e); }
        return out;
    }

    private static void readFile(Path f, RegistryWrapper.WrapperLookup lookup, Map<String, KitDef> out) throws IOException {
        JsonElement root = JsonParser.parseString(Files.readString(f));
        String stem = f.getFileName().toString().replaceFirst("\\.json$", "");
        if (root.isJsonObject() && root.getAsJsonObject().has("kits")) root = root.getAsJsonObject().get("kits");

        if (root.isJsonObject()) {
            JsonObject o = root.getAsJsonObject();
            if (looksLikeKit(o)) put(out, nameOf(o, stem), kit(o, lookup));
            else for (var e : o.entrySet()) if (e.getValue().isJsonObject() || e.getValue().isJsonArray()) put(out, e.getKey(), kit(e.getValue(), lookup));
        } else if (root.isJsonArray()) {
            JsonArray a = root.getAsJsonArray();
            boolean kitList = a.size() > 0 && a.get(0).isJsonObject() && looksLikeKit(a.get(0).getAsJsonObject());
            if (kitList) { int i = 0; for (JsonElement el : a) { i++; if (el.isJsonObject()) put(out, nameOf(el.getAsJsonObject(), "kit" + i), kit(el, lookup)); } }
            else put(out, stem, kit(a, lookup));                      // the whole file is one kit
        }
    }

    private static boolean looksLikeKit(JsonObject o) {
        for (String k : new String[]{"items", "inventory", "contents", "hotbar", "armor", "helmet", "chestplate", "leggings", "boots", "offhand"})
            if (o.has(k)) return true;
        return false;
    }

    private static String nameOf(JsonObject o, String fallback) {
        String n = str(o, "name", "id", "kit", "title");
        return n == null ? fallback : n;
    }

    private static void put(Map<String, KitDef> out, String name, KitDef k) { if (!k.isEmpty()) out.put(name.toLowerCase(), k); }

    // ---------------------------------------------------------------- one kit
    private static KitDef kit(JsonElement e, RegistryWrapper.WrapperLookup lookup) {
        Map<Integer, ItemStack> layout = new TreeMap<>();
        if (e.isJsonArray()) { for (JsonElement el : e.getAsJsonArray()) place(layout, parse(el, lookup)); return KitDef.fromStacks(layout, lookup); }
        JsonObject o = e.getAsJsonObject();
        for (String key : new String[]{"items", "inventory", "contents", "hotbar"}) {
            if (!o.has(key)) continue;
            JsonElement v = o.get(key);
            if (v.isJsonArray()) for (JsonElement el : v.getAsJsonArray()) place(layout, parse(el, lookup));
            else if (v.isJsonObject()) for (var en : v.getAsJsonObject().entrySet()) {          // { "0": {...}, "1": {...} }
                Entry p = parse(en.getValue(), lookup);
                try { if (p != null && p.slot() == null) p = new Entry(p.stack(), Integer.parseInt(en.getKey())); } catch (NumberFormatException ignored) {}
                place(layout, p);
            }
        }
        String[][] fixed = {{"helmet", "head"}, {"chestplate", "chest"}, {"leggings", "legs"}, {"boots", "feet"}};
        int[] slots = {39, 38, 37, 36};
        for (int i = 0; i < 4; i++) for (String n : fixed[i]) if (o.has(n)) { Entry p = parse(o.get(n), lookup); if (p != null) layout.put(slots[i], p.stack()); }
        for (String n : new String[]{"offhand", "off_hand", "shield"}) if (o.has(n)) { Entry p = parse(o.get(n), lookup); if (p != null) layout.put(40, p.stack()); }
        if (o.has("armor")) {
            JsonElement a = o.get("armor");
            if (a.isJsonArray()) for (JsonElement el : a.getAsJsonArray()) place(layout, parse(el, lookup));
            else if (a.isJsonObject()) for (var en : a.getAsJsonObject().entrySet()) place(layout, parse(en.getValue(), lookup));
        }
        return KitDef.fromStacks(layout, lookup);
    }

    private static void place(Map<Integer, ItemStack> layout, Entry p) {
        if (p == null) return;
        String path = Registries.ITEM.getId(p.stack().getItem()).getPath();
        Integer slot = p.slot();
        if (slot != null) {                                           // normalise vanilla NBT armor slots
            slot = switch (slot) { case 100 -> 36; case 101 -> 37; case 102 -> 38; case 103 -> 39; case -106 -> 40; default -> slot; };
            if (slot < 0 || slot > 40) slot = null;
        }
        if (slot == null) {
            if (path.endsWith("_helmet") && !layout.containsKey(39)) slot = 39;
            else if (path.endsWith("_chestplate") && !layout.containsKey(38)) slot = 38;
            else if (path.endsWith("_leggings") && !layout.containsKey(37)) slot = 37;
            else if (path.endsWith("_boots") && !layout.containsKey(36)) slot = 36;
            else if (path.equals("shield") && !layout.containsKey(40)) slot = 40;
            else { int i = 0; while (i < 36 && layout.containsKey(i)) i++; if (i >= 36) return; slot = i; }
        }
        layout.put(slot, p.stack());
    }

    // ---------------------------------------------------------------- one item
    private static Entry parse(JsonElement el, RegistryWrapper.WrapperLookup lookup) {
        String id = null; int count = 1; Integer slot = null; JsonElement ench = null;
        if (el.isJsonPrimitive()) id = el.getAsString();
        else if (el.isJsonObject()) {
            JsonObject o = el.getAsJsonObject();
            id = str(o, "item", "id", "type", "material", "name");
            Integer c = num(o, "count", "amount", "quantity", "Count");
            if (c != null) count = c;
            slot = num(o, "slot", "Slot");
            for (String k : new String[]{"enchants", "enchantments", "enchantment", "enchant"}) if (o.has(k)) { ench = o.get(k); break; }
        }
        if (id == null) return null;
        Identifier ident = Identifier.tryParse(normalize(id));
        if (ident == null || !Registries.ITEM.containsId(ident)) { System.err.println("[StableBots] kit import: unknown item " + id); return null; }
        Item item = Registries.ITEM.get(ident);
        ItemStack st = new ItemStack(item, Math.max(1, Math.min(count, 64)));
        if (ench != null) applyEnchants(st, ench, lookup);
        return new Entry(st, slot);
    }

    private static void applyEnchants(ItemStack st, JsonElement ench, RegistryWrapper.WrapperLookup lookup) {
        if (ench.isJsonObject()) for (var e : ench.getAsJsonObject().entrySet()) {
            try { add(st, e.getKey(), e.getValue().getAsInt(), lookup); } catch (Exception ignored) {}
        } else if (ench.isJsonArray()) for (JsonElement el : ench.getAsJsonArray()) {
            try {
                if (el.isJsonObject()) {
                    JsonObject o = el.getAsJsonObject();
                    String n = str(o, "id", "name", "enchantment", "type"); Integer l = num(o, "level", "lvl", "lv");
                    if (n != null) add(st, n, l == null ? 1 : l, lookup);
                } else {
                    String[] parts = el.getAsString().split("[: ]+(?=\\d+$)");              // "sharpness:5" / "sharpness 5"
                    add(st, parts[0], parts.length > 1 ? Integer.parseInt(parts[1]) : 1, lookup);
                }
            } catch (Exception ignored) {}
        }
    }

    private static final Map<String, String> ALIAS = Map.ofEntries(
            Map.entry("damage_all", "sharpness"), Map.entry("protection_environmental", "protection"), Map.entry("durability", "unbreaking"),
            Map.entry("arrow_damage", "power"), Map.entry("arrow_knockback", "punch"), Map.entry("arrow_infinite", "infinity"),
            Map.entry("loot_bonus_mobs", "looting"), Map.entry("protection_fire", "fire_protection"), Map.entry("protection_explosions", "blast_protection"),
            Map.entry("protection_projectile", "projectile_protection"), Map.entry("protection_fall", "feather_falling"), Map.entry("dig_speed", "efficiency"),
            Map.entry("oxygen", "respiration"), Map.entry("water_worker", "aqua_affinity"), Map.entry("thorns", "thorns"));

    private static void add(ItemStack st, String name, int level, RegistryWrapper.WrapperLookup lookup) {
        String n = normalize(name).replace("minecraft:", "");
        n = ALIAS.getOrDefault(n, n);
        Identifier id = Identifier.tryParse("minecraft:" + n);
        if (id == null) return;
        var reg = lookup.getOrThrow(RegistryKeys.ENCHANTMENT);
        reg.getOptional(RegistryKey.of(RegistryKeys.ENCHANTMENT, id)).ifPresent(e -> st.addEnchantment(e, Math.max(1, level)));
    }

    // ---------------------------------------------------------------- json helpers
    private static String normalize(String s) {
        String t = s.trim().toLowerCase().replace(' ', '_');
        return t.contains(":") ? t : "minecraft:" + t;
    }

    private static String str(JsonObject o, String... keys) {
        for (String k : keys) if (o.has(k) && o.get(k).isJsonPrimitive()) return o.get(k).getAsString();
        return null;
    }

    private static Integer num(JsonObject o, String... keys) {
        for (String k : keys) if (o.has(k) && o.get(k).isJsonPrimitive()) { try { return o.get(k).getAsInt(); } catch (Exception ignored) {} }
        return null;
    }
}
