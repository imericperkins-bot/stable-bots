package com.stablebots.trade;

import com.stablebots.bot.BotPlayer;
import com.stablebots.data.Settings;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Compares a bot's real inventory with the configured loadout and returns exactly what is missing. */
public final class NeedCalculator {
    private NeedCalculator() {}

    public static List<Need> calc(BotPlayer b, Settings s) {
        List<Need> out = new ArrayList<>();
        double hp = b.getHealth() / b.getMaxHealth();

        if (s.wantSwordTier > 0 && !Inv.hasPiece(b, "sword", s.wantSwordTier, 0, s.wantSharpness))
            out.add(new Need("sword", 1, s.wantSwordTier, 0, s.wantSharpness, Inv.count(b, "sword") == 0 ? 85 : 60, false));

        int[] pr = {80, 66, 62, 58};
        for (int i = 0; i < ItemRef.ARMOR.length; i++) {
            String p = ItemRef.ARMOR[i];
            if (s.wantArmorTier > 0 && !Inv.hasPiece(b, p, s.wantArmorTier, s.wantProtection, 0))
                out.add(new Need(p, 1, s.wantArmorTier, s.wantProtection, 0, pr[i] + (Inv.count(b, p) == 0 ? 10 : 0), false));
        }

        stack(out, b, "golden_apple", s.wantGoldenApples, hp < 0.5 ? 95 : 75, hp < 0.5);
        stack(out, b, "totem", s.wantTotems, 72, false);
        if (Inv.count(b, "bow") > 0) stack(out, b, "arrow", s.wantArrows, 50, false);
        stack(out, b, "potion", s.wantPotions, 55, false);
        stack(out, b, "food", s.wantFood, 40, false);
        stack(out, b, "diamond", s.wantDiamonds, 35, false);
        stack(out, b, "blocks", s.wantBlocks, 30, false);

        out.sort(Comparator.comparingInt(Need::priority).reversed());
        return out;
    }

    private static void stack(List<Need> out, BotPlayer b, String key, int want, int prio, boolean urgent) {
        if (want <= 0) return;
        int have = Inv.count(b, key);
        if (have < Math.max(1, want / 2)) out.add(new Need(key, want - have, -1, 0, 0, prio, urgent));
    }

    public static boolean stillNeeded(BotPlayer b, Settings s, String key) {
        return calc(b, s).stream().anyMatch(n -> n.key().equals(key));
    }

    public static int wantFor(Settings s, String key) {
        return switch (key) {
            case "golden_apple" -> s.wantGoldenApples; case "totem" -> Math.max(1, s.wantTotems); case "arrow" -> s.wantArrows;
            case "food" -> s.wantFood; case "potion" -> s.wantPotions; case "blocks" -> s.wantBlocks; case "diamond" -> s.wantDiamonds;
            default -> 0;
        };
    }
}
