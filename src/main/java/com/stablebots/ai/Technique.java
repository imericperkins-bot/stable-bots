package com.stablebots.ai;

/** Skills/techniques a team may be allowed to use. Toggle with /stablebots team <id> technique <name> <on|off>. */
public enum Technique {
    STRAFE, CRITS, SHIELD, RANGED, HEAL, COMBO_BREAK, HIT_AND_RUN, ARENA,
    LOOT, COUNTER, MISTAKES, COORDINATE, TRASH_TALK, SPECTATE,
    WEBS, CARTS, MACE_SMASH, TRADE;

    public static Technique parse(String s) {
        try { return valueOf(s.toUpperCase()); } catch (Exception e) { return null; }
    }
}
