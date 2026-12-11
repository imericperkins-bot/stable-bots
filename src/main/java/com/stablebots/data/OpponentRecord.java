package com.stablebots.data;

import com.stablebots.ai.WeaponClass;
import java.util.HashMap;
import java.util.Map;

/** What a bot knows about one opponent: results, how they beat us, and their habits. */
public class OpponentRecord {
    public String name;
    public int botWins, botLosses;
    public String lastLossHow = "";
    public WeaponClass lastLossWeapon = null;
    public int observedKills;           // kills seen while spectating
    public long lastSeen;

    // habit samples (fighting or spectating)
    public int samples, strafeLeft, strafeRight, shieldSamples, retreatSamples, rangedSamples;
    public Map<String, Integer> weaponUse = new HashMap<>();

    public OpponentRecord() {}
    public OpponentRecord(String n) { name = n; }

    public double leftRatio() { int t = strafeLeft + strafeRight; return t < 10 ? 0.5 : (double) strafeLeft / t; }
    public double shieldRatio() { return samples < 20 ? 0 : (double) shieldSamples / samples; }
    public double retreatRatio() { return samples < 20 ? 0 : (double) retreatSamples / samples; }
    public double rangedRatio() { return samples < 20 ? 0 : (double) rangedSamples / samples; }
    public boolean rival() { return botLosses >= 2 && botLosses >= botWins || botWins + botLosses >= 5; }

    public void sampleWeapon(WeaponClass w) { weaponUse.merge(w.name(), 1, Integer::sum); }

    public WeaponClass favoriteWeapon() {
        return weaponUse.entrySet().stream().max(Map.Entry.comparingByValue())
                .map(e -> WeaponClass.valueOf(e.getKey())).orElse(WeaponClass.FIST);
    }
}
