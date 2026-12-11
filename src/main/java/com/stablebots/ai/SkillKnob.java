package com.stablebots.ai;

import com.stablebots.data.BotProfile;

/**
 * Adjustable skill sliders (0-100, 50 = neutral). They shift the bot's own dynamic skill by -0.5..+0.5,
 * so bots still improve/struggle on their own but you can bias them. CHATTY scales talking (50 = normal).
 * Set globally in /stablebots settings (skillReaction, skillAim, ...) or per team: /stablebots team <id> skill <knob> <0-100>.
 */
public enum SkillKnob {
    REACTION, AIM, WEB, IQ, CLUTCH, CHATTY, MACE, CART;

    public static SkillKnob parse(String s) {
        String u = s.toUpperCase();
        if (u.equals("WEBPLACEMENT")) u = "WEB";
        try { return valueOf(u); } catch (Exception e) { return null; }
    }

    public static double apply(double skill, int pct) {
        return BotProfile.clamp(skill + (pct - 50) / 100.0);
    }
}
