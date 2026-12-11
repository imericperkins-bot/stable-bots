package com.stablebots.ai;

/** Overall fighting style. Nudges traits, weapon choice and tactics. */
public enum FightStyle {
    BALANCED(0, 0, 0, 0, 0, 0),
    RUSHER(15, 5, 0, 5, -10, 0),      // pushes forward, trades hits
    TANK(-10, 0, 0, -5, 15, 5),       // shield-heavy, patient
    KITER(-5, 0, 5, 10, 5, 0),        // spacing, ranged weapons, hit-and-run
    TRICKSTER(0, 5, 0, 5, 0, 5);      // webs, carts, mace smashes more often

    public final int aggr, react, aim, move, def, aware;
    FightStyle(int a, int r, int ai, int m, int d, int aw) { aggr = a; react = r; aim = ai; move = m; def = d; aware = aw; }

    public int bonus(Trait t) {
        return switch (t) { case AGGRESSION -> aggr; case REACTION -> react; case AIM -> aim; case MOVEMENT -> move; case DEFENSE -> def; case AWARENESS -> aware; };
    }

    public static FightStyle parse(String s) { try { return valueOf(s.toUpperCase()); } catch (Exception e) { return null; } }
}
