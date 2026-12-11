package com.stablebots.data;

import com.stablebots.ai.MovementStyle;
import com.stablebots.ai.WeaponClass;
import java.util.*;

/** Persistent personal history of one bot (saved to config/stablebots/profiles.json). */
public class BotProfile {
    public String name;
    public int wins, losses, kills, deaths, fights, observedFights;
    public int bestStreak, streak;
    public double skill = 0.35;
    public MovementStyle style;
    public Map<String, Double> mastery = new HashMap<>();
    public Map<String, OpponentRecord> opponents = new HashMap<>();
    public Map<String, RequestMemory> requests = new HashMap<>();   // unanswered / fulfilled item requests
    public Map<String, Integer> helpers = new HashMap<>();          // who has given this bot items
    public int given;                                               // items handed to others
    // combat traits (0-100). Defaults are overwritten with a per-bot random spread when a bot is first created.
    public int tAggression = 75, tReaction = 65, tAim = 81, tMovement = 80, tDefense = 75, tAwareness = 85;
    public com.stablebots.ai.FightStyle fightStyle = com.stablebots.ai.FightStyle.BALANCED;
    public com.stablebots.ai.SkillLevel level = null;    // personal difficulty band; null = follow team / auto
    public boolean aggressive = true;                    // false = only fights back
    public Set<String> achievements = new LinkedHashSet<>();

    public BotProfile() {}
    public BotProfile(String n, Random r) {
        name = n;
        style = MovementStyle.forName(n);
        skill = 0.25 + r.nextDouble() * 0.3;
        tAggression = jitter(75, r); tReaction = jitter(65, r); tAim = jitter(81, r);
        tMovement = jitter(80, r); tDefense = jitter(75, r); tAwareness = jitter(85, r);
        for (WeaponClass w : WeaponClass.values()) mastery.put(w.name(), 0.2 + r.nextDouble() * 0.25);
    }

    public double mastery(WeaponClass w) { return mastery.getOrDefault(w.name(), 0.3); }
    public void nudgeMastery(WeaponClass w, double target, double rate) {
        double m = mastery(w);
        mastery.put(w.name(), clamp(m + (target - m) * rate));
    }

    public OpponentRecord opp(String who) { return opponents.computeIfAbsent(who, OpponentRecord::new); }
    public OpponentRecord peek(String who) { return opponents.get(who); }

    /** @return true if newly earned */
    public boolean award(String a) { return achievements.add(a); }

    private static int jitter(int base, Random r) { return Math.max(10, Math.min(100, base + r.nextInt(31) - 15)); }

    public static double clamp(double v) { return Math.max(0.02, Math.min(1.0, v)); }

    public String summary() {
        StringBuilder sb = new StringBuilder();
        sb.append(name).append(": ").append(wins).append("W/").append(losses).append("L, skill ")
          .append(String.format("%.0f%%", skill * 100)).append(", style ").append(style)
          .append(", best streak ").append(bestStreak);
        List<String> riv = new ArrayList<>();
        opponents.values().stream().filter(OpponentRecord::rival).forEach(o -> riv.add(o.name + " (" + o.botWins + "-" + o.botLosses + ")"));
        if (!riv.isEmpty()) sb.append("\nRivals: ").append(String.join(", ", riv));
        if (!achievements.isEmpty()) sb.append("\nAchievements: ").append(String.join(", ", achievements));
        return sb.toString();
    }
}
