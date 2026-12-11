package com.stablebots.ai;

import com.stablebots.data.BotProfile;
import com.stablebots.team.Team;

/** Dynamic skill: improves/regresses from real fight performance; derives aim, reaction and mistake rates. */
public final class SkillModel {
    private SkillModel() {}

    public static double lerp(double a, double b, double t) { return a + (b - a) * t; }

    public static double effective(BotProfile p, WeaponClass w, Team team) {
        double s = 0.6 * p.skill + 0.4 * p.mastery(w);
        if (team != null) {
            s = Math.min(s + team.skillBoost, team.skillCap);
        }
        SkillLevel band = p.level != null ? p.level : (team != null ? team.level : null);      // personal level beats team level
        if (band != null) s = Math.max(band.min, Math.min(band.max, s));
        return BotProfile.clamp(s);
    }

    public static double aimErrorDeg(double s)      { return lerp(10, 0.8, s); }
    public static double mistakeChance(double s)    { return lerp(0.010, 0.0008, s); } // per tick
    public static double turnSpeed(double s)        { return lerp(14, 55, s); }        // deg/tick
    public static double cooldownNeeded(double s)   { return lerp(0.72, 0.97, s); }
    public static int reactionTicks(double s)       { return (int) Math.round(lerp(8, 1, s)); }

    /**
     * Called when a fight ends. perf in 0..1 mixes win/loss with damage traded; skill and the
     * weapon's mastery drift toward performance, so bots that keep losing struggle and bots that win grow.
     */
    public static void endFight(BotProfile p, WeaponClass used, boolean won, double dealt, double taken, double learn) {
        double dmg = (dealt - taken) / Math.max(1.0, dealt + taken);          // -1..1
        double perf = 0.5 + 0.3 * dmg + (won ? 0.2 : -0.2);                    // ~0..1
        perf = Math.max(0.0, Math.min(1.0, perf));
        double rate = 0.08 * learn;
        p.skill = BotProfile.clamp(p.skill + (perf - p.skill) * rate + (won ? 0.006 : -0.004) * learn);
        p.nudgeMastery(used, perf, rate * 1.4);
    }

    /** Tiny learning step from watching someone else fight. */
    public static void observe(BotProfile p, WeaponClass seen, boolean seenCrit) {
        p.skill = BotProfile.clamp(p.skill + 0.0004);
        p.nudgeMastery(seen, Math.min(1.0, p.mastery(seen) + 0.1), 0.01);
        if (seenCrit) p.skill = BotProfile.clamp(p.skill + 0.0003);
    }
}
