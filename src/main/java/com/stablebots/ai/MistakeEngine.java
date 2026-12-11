package com.stablebots.ai;

import java.util.Random;

/** Human-like mistakes: misaim, early swing, freezing, wrong-way strafe, random jump. */
public class MistakeEngine {
    public enum Kind { NONE, MISAIM, EARLY_SWING, FREEZE, WRONG_STRAFE, RANDOM_JUMP }

    public Kind kind = Kind.NONE;
    public int left;
    public double yawOff, pitchOff;

    public void tick(Random r, double skill, boolean enabled) {
        if (left > 0) { if (--left == 0) kind = Kind.NONE; return; }
        if (!enabled || r.nextDouble() > SkillModel.mistakeChance(skill)) return;
        Kind[] k = Kind.values();
        kind = k[1 + r.nextInt(k.length - 1)];
        left = 3 + r.nextInt(8);
        double mag = 6 + r.nextDouble() * 14;
        yawOff = (r.nextBoolean() ? 1 : -1) * mag;
        pitchOff = (r.nextDouble() - 0.5) * mag;
    }

    public boolean is(Kind k) { return kind == k; }
}
