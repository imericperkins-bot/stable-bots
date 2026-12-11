package com.stablebots.trade;

import com.stablebots.bot.BotPlayer;
import com.stablebots.data.Settings;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;

/**
 * What a bot can spare. Never touches worn armor, the offhand, or the selected hotbar slot,
 * and always keeps what its own loadout wants.
 */
public final class Surplus {
    private Surplus() {}

    public record Give(int slot, String key, int count, String label) {}

    private static final int[] WORN = {39, 38, 37, 36};   // helmet, chest, legs, boots

    public static Give find(BotPlayer b, Settings s, ItemRef r) {
        String key = r.key();
        PlayerInventory inv = b.getInventory();
        if (key.equals("armor")) {
            for (String p : ItemRef.ARMOR) { Give g = find(b, s, new ItemRef(p, 1, r.tier(), r.prot(), 0)); if (g != null) return g; }
            return null;
        }
        int sel = inv.getSelectedSlot();
        switch (key) {
            case "sword" -> {
                int best = bestSword(b);
                for (int i = 0; i < 36; i++) {
                    ItemStack st = inv.getStack(i);
                    if (i == best || i == sel || !Inv.matches(st, "sword")) continue;
                    if (Inv.tierOf(Inv.path(st)) < r.tier() || (r.sharp() > 0 && Inv.enchant(b, st, false) < r.sharp())) continue;
                    return new Give(i, key, 1, st.getName().getString());
                }
                return null;
            }
            case "helmet", "chestplate", "leggings", "boots" -> {
                int wornIdx = WORN[java.util.Arrays.asList("helmet", "chestplate", "leggings", "boots").indexOf(key)];
                if (inv.getStack(wornIdx).isEmpty()) return null;              // carried piece is our only one: not spare
                for (int i = 0; i < 36; i++) {
                    ItemStack st = inv.getStack(i);
                    if (i == sel || !Inv.matches(st, key)) continue;
                    if (Inv.tierOf(Inv.path(st)) < r.tier() || (r.prot() > 0 && Inv.enchant(b, st, true) < r.prot())) continue;
                    return new Give(i, key, 1, st.getName().getString());
                }
                return null;
            }
            default -> {
                int spare = Inv.count(b, key) - NeedCalculator.wantFor(s, key);
                if (spare < 1) return null;
                int q = Math.min(spare, Math.min(s.giveLimit, r.qty() > 0 ? r.qty() : spare));
                for (int i = 0; i < 36; i++) {
                    ItemStack st = inv.getStack(i);
                    if (i == sel || !Inv.matches(st, key)) continue;
                    int c = Math.min(q, st.getCount());
                    return new Give(i, key, c, (c > 1 ? c + "x " : "") + st.getName().getString());
                }
                return null;
            }
        }
    }

    /** Anything at all the bot could offer in a trade. */
    public static Give any(BotPlayer b, Settings s) {
        for (String k : new String[]{"diamond", "golden_apple", "arrow", "food", "blocks", "potion", "totem"}) {
            Give g = find(b, s, new ItemRef(k, -1, -1, 0, 0));
            if (g != null) return g;
        }
        return null;
    }

    private static int bestSword(BotPlayer b) {
        int best = -1, bs = -1;
        for (int i = 0; i < 36; i++) {
            ItemStack st = b.getInventory().getStack(i);
            if (!Inv.matches(st, "sword")) continue;
            int sc = Inv.tierOf(Inv.path(st)) * 10 + Inv.enchant(b, st, false);
            if (sc > bs) { bs = sc; best = i; }
        }
        return best;
    }
}
