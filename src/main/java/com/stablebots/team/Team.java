package com.stablebots.team;

import com.stablebots.ai.Technique;
import java.util.HashSet;
import java.util.Set;

/** Per-team settings, all editable in-game. */
public class Team {
    public String id;
    public Set<Technique> disabled = new HashSet<>();
    public double talk = 0.5;          // 0..1 how chatty (also scales chat cooldown)
    public double skillCap = 1.0;      // team can never exceed this effective skill
    public double skillBoost = 0.0;    // added to effective skill
    public boolean friendlyFire = false;   // can teammates hurt each other?
    public String color = "white";        // Minecraft chat colour: name tag / team colour
    public boolean nameTag = true;         // show name tags
    public com.stablebots.ai.SkillLevel level = null;   // null = auto (no band); else BEGINNER/DECENT/PRO/SWEATY
    public int maxFocus = 2;           // max bots attacking the same target at once
    public java.util.Map<String, Integer> knobs = new java.util.HashMap<>(); // per-team skill slider overrides
    public KitDef kit = new KitDef();
    public KitDef commanderKit = new KitDef();
    public double commanderChance = 0.10;

    public Team() {}
    public Team(String id) { this.id = id; }

    public boolean allows(Technique t) { return !disabled.contains(t); }
}
