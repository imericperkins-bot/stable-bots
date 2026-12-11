package com.stablebots.ai;

/** Team skill presets. A team with a level keeps every bot's effective skill inside this band (bots still learn within it). */
public enum SkillLevel {
    BEGINNER(0.10, 0.35), DECENT(0.35, 0.60), PRO(0.60, 0.85), SWEATY(0.85, 1.00);

    public final double min, max;
    SkillLevel(double a, double b) { min = a; max = b; }

    public static SkillLevel parse(String s) {
        try { return valueOf(s.toUpperCase()); } catch (Exception e) { return null; }   // null = "auto"
    }
    public SkillLevel next() { SkillLevel[] v = values(); return v[(ordinal() + 1) % v.length]; }
}
