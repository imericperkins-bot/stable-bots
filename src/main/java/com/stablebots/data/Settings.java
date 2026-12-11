package com.stablebots.data;

/** Global chat/behaviour settings. Every public field is editable with /stablebots settings <key> <value>. */
public class Settings {
    // ---- skill sliders: 0-100, 50 = neutral (see SkillKnob)
    public int skillReaction = 50;               // reaction speed: turn speed, combo/ranged response time
    public int skillAim = 50;                    // aim accuracy
    public int skillWebPlacement = 50;           // cobweb placement accuracy and frequency
    public int skillIQ = 50;                     // decision quality (defend/retreat/reposition), fewer blunders
    public int skillClutch = 50;                 // low-health decisions: healing, committing, panic
    public int skillChatty = 50;                 // 0 = silent, 50 = normal, 100 = twice as talkative
    public int skillMace = 50;                   // wind-charge mace smashes
    public int skillCart = 50;                   // TNT minecart placement/leading

    public int knob(com.stablebots.ai.SkillKnob k) {
        return switch (k) { case REACTION -> skillReaction; case AIM -> skillAim; case WEB -> skillWebPlacement;
            case IQ -> skillIQ; case CLUTCH -> skillClutch; case CHATTY -> skillChatty; case MACE -> skillMace; case CART -> skillCart; };
    }

    // ---- trading & requests (see trade/)
    public boolean tradeEnabled = true;
    // loadout the bots try to keep (0 = don't care)
    public int wantSwordTier = 4;                // 1 wooden/gold, 2 stone/chain, 3 iron, 4 diamond, 5 netherite
    public int wantSharpness = 0;
    public int wantArmorTier = 4;
    public int wantProtection = 0;               // required Protection level on each armor piece (0-4)
    public int wantGoldenApples = 4;
    public int wantTotems = 1;
    public int wantArrows = 32;
    public int wantFood = 8;
    public int wantPotions = 0;
    public int wantBlocks = 32;
    public int wantDiamonds = 0;
    // request behaviour
    public int requestIntervalSeconds = 45;      // min time between one bot's requests
    public int requestRepeatSeconds = 120;       // wait before re-asking for the same thing (grows with each ask)
    public int maxAsksPerNeed = 3;               // then the bot gives up for a while
    public int giveUpMinutes = 10;
    public int receivedCooldownSeconds = 300;    // never re-ask for something it just got
    public int globalRequestGapSeconds = 8;      // across all bots, so a mass spawn doesn't spam
    public int shareRange = 8;                   // blocks: who counts as the giver, how close bots come to collect
    public int offerWindowSeconds = 30;
    // permissions
    public boolean acceptFromTeammates = true;
    public boolean acceptFromPlayers = true;
    public boolean giveToTeammates = true;
    public boolean giveToPlayers = false;        // gifts to arbitrary players are OFF by default
    public boolean allowTrades = true;           // complete agreed swaps (they give first, bot gives back)
    public int giveLimit = 16;                   // max items per hand-over
    public int giveCooldownSeconds = 20;         // per recipient
    public boolean allowlistIsFriendly = true;   // bots won't attack allow-listed players

    private static final java.util.Set<String> TRADE_KEYS = java.util.Set.of("tradeEnabled", "wantSwordTier", "wantSharpness",
            "wantArmorTier", "wantProtection", "wantGoldenApples", "wantTotems", "wantArrows", "wantFood", "wantPotions", "wantBlocks",
            "wantDiamonds", "requestIntervalSeconds", "requestRepeatSeconds", "maxAsksPerNeed", "giveUpMinutes", "receivedCooldownSeconds",
            "globalRequestGapSeconds", "shareRange", "offerWindowSeconds", "acceptFromTeammates", "acceptFromPlayers", "giveToTeammates",
            "giveToPlayers", "allowTrades", "giveLimit", "giveCooldownSeconds", "allowlistIsFriendly");
    public static boolean isTradeKey(String n) { return TRADE_KEYS.contains(n); }

    /** Sane limits for integer settings so a typo can't break behaviour. */
    public static int clampField(String name, int v) {
        int max;
        if (name.startsWith("skill")) max = 100;
        else if (name.equals("wantProtection")) max = 4;
        else if (name.equals("wantSharpness") || name.equals("wantSwordTier") || name.equals("wantArmorTier")) max = 5;
        else max = 100000;
        return Math.max(0, Math.min(max, v));
    }

    public boolean chatEnabled = true;           // master switch for all bot chat
    public boolean replyToPlayers = true;        // answer greetings and questions
    public double replyChance = 0.85;            // chance a heard greeting/question gets a reply (0-1)
    public int replyDelayMinTicks = 20;          // human-like typing delay
    public int replyDelayMaxTicks = 70;
    public int hearRange = 32;                   // blocks a bot can "hear" chat from
    public double repeatIgnoreChance = 0.7;      // if a player repeats a message, chance the bots ignore it
    public boolean initiateWhenSilent = true;    // bots break long silences
    public int silenceSeconds = 90;              // how long chat must be quiet first
    public boolean botConversations = true;      // two bots meeting start a chat
    public int botConvoCooldownSeconds = 60;
    public double botConvoChance = 0.3;          // chance per scan that a nearby idle pair talk
    public boolean fightTalk = true;             // fight start / chase / win / lose lines
    public double fightStartChance = 0.8;
    public double chaseChance = 0.3;
}
