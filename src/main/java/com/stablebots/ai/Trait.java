package com.stablebots.ai;

import com.stablebots.data.BotProfile;

/** Per-bot combat behaviour sliders (0-100%). Shown by /stablebot traits <bot>. */
public enum Trait {
    AGGRESSION("Aggression", "How frequently the bot looks for fights."),
    REACTION("Reaction speed", "How quickly the bot responds to combat events."),
    AIM("Aim accuracy", "Projectile aiming and target tracking."),
    MOVEMENT("Movement skill", "Strafing, spacing, and movement decisions."),
    DEFENSE("Defensive intelligence", "How well the bot recognizes danger."),
    AWARENESS("Combat awareness", "Awareness of nearby opponents and teammates.");

    public final String label, description;
    Trait(String l, String d) { label = l; description = d; }

    public static Trait parse(String s) {
        String u = s.toUpperCase().replace("-", "_");
        if (u.startsWith("DEFENS")) return DEFENSE;
        if (u.startsWith("AWARE")) return AWARENESS;
        if (u.startsWith("AGGR")) return AGGRESSION;
        if (u.startsWith("REACT")) return REACTION;
        if (u.startsWith("MOVE")) return MOVEMENT;
        try { return valueOf(u); } catch (Exception e) { return null; }
    }

    public int get(BotProfile p) {
        return switch (this) { case AGGRESSION -> p.tAggression; case REACTION -> p.tReaction; case AIM -> p.tAim;
            case MOVEMENT -> p.tMovement; case DEFENSE -> p.tDefense; case AWARENESS -> p.tAwareness; };
    }

    public void set(BotProfile p, int v) {
        v = Math.max(0, Math.min(100, v));
        switch (this) { case AGGRESSION -> p.tAggression = v; case REACTION -> p.tReaction = v; case AIM -> p.tAim = v;
            case MOVEMENT -> p.tMovement = v; case DEFENSE -> p.tDefense = v; case AWARENESS -> p.tAwareness = v; }
    }
}
