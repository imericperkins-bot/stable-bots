package com.stablebots.ai;

import java.util.Random;

/** Decides what to do this moment: attack, defend, retreat, reposition, clutch, or wait for a turn. */
public final class CombatIQ {
    private CombatIQ() {}

    public enum Action { ATTACK, DEFEND, RETREAT, REPOSITION, CLUTCH, WAIT }

    public record Ctx(double myHp, double theirHp, double dist, boolean comboed, boolean hasShield,
                      boolean targetReady, int enemiesNear, boolean stale, double skill, boolean waitSlot,
                      boolean tShield, boolean tHitRun, boolean tCombo, boolean tArena,
                      double aggression, double defense) {}

    public static Action decide(Ctx c, Random r) {
        if (c.waitSlot()) return Action.WAIT;
        if (c.myHp() < 0.2 + 0.2 * c.defense()) return Action.CLUTCH;      // better danger recognition = earlier clutch mode
        if (c.comboed() && c.tCombo()) return Action.REPOSITION;
        if (c.stale() && c.tArena()) return Action.REPOSITION;
        if (c.tShield() && c.hasShield() && c.targetReady() && c.dist() < 3.6 && r.nextDouble() < 0.1 + c.defense() * 0.5 + c.skill() * 0.2)
            return Action.DEFEND;
        if (c.tHitRun() && c.dist() < 3.0 && c.myHp() < c.theirHp() - 0.25 && r.nextDouble() < 0.03 + 0.2 * (1 - c.aggression()) * (0.5 + c.skill()))
            return Action.RETREAT;
        if (c.enemiesNear() >= 3 && c.myHp() < 0.35 + 0.4 * c.defense()) return Action.RETREAT;
        return Action.ATTACK;
    }
}
