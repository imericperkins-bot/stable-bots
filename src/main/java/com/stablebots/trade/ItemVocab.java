package com.stablebots.trade;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Understands item talk in chat: items, quantities, tiers, Protection/Sharpness levels, and the speaker's intent. */
public final class ItemVocab {
    private ItemVocab() {}

    public enum Intent { NONE, OFFER, REQUEST, TRADE_ASK, NEED_QUERY }
    public record Parsed(List<ItemRef> items, Intent intent) {}

    private static final Pattern GEAR = Pattern.compile(
            "\\b(?:(netherite|diamond|iron|chainmail|stone|golden|gold|wooden|wood)\\s+)?(sword|chest ?plate|helmet|helm|leggings|pants|boots|armou?r)\\b");
    private static final String[][] STACKS = {
            {"\\b(golden apples?|enchanted golden apples?|gapples?|gaps?|g apples?|notch apples?|apples?)\\b", "golden_apple"},
            {"\\btotems?\\b", "totem"},
            {"\\barrows?\\b", "arrow"},
            {"\\b(food|steak|steaks|beef|bread|porkchops?)\\b", "food"},
            {"\\b(potions?|pots?|healing)\\b", "potion"},
            {"\\b(blocks?|cobble(?:stone)?|planks|obsidian|building materials?)\\b", "blocks"},
            {"\\bdiamonds?\\b", "diamond"}};

    private static final Pattern NEED_QUERY = Pattern.compile("what (?:do )?(?:you|u|ya) (?:need|want)|you need anything|need anything|what are you (?:looking|missing)|what you looking for|anything you need");
    private static final Pattern OFFER = Pattern.compile("\\b(i have|i got|ive got|i've got|i can give|i could give|i'll give|ill give|here you go|here u go|take (?:this|these|it|them)|dropping|dropped|giving you|you can have|u can have|got a spare|got spare|have a spare|have spare|free|gift|sending you|sending u|catch)\\b");
    private static final Pattern REQUEST = Pattern.compile("\\b(i need|i want|id like|i'd like|can i (?:have|get)|could i|may i|give me|gimme|can you give|can u give|can you spare|can someone|could someone|can anyone|does anyone|anyone (?:got|have|has|spare|willing)|anybody (?:got|have|has)|who has|who got|who have|got any|you got any|do you have|do u have|have any|looking for|any spare|spare)\\b");
    private static final Pattern TRADE = Pattern.compile("\\b(trade|trading|swap|exchange)\\b");

    public static Parsed parse(String raw) {
        String t = " " + raw.toLowerCase().replaceAll("[^a-z0-9?' ]", " ") + " ";
        int prot = level(t, "prot(?:ection)?"), sharp = level(t, "sharp(?:ness)?");
        List<ItemRef> items = new ArrayList<>();

        Matcher m = GEAR.matcher(t);
        StringBuilder rest = new StringBuilder();
        int last = 0;
        while (m.find()) {
            String g = m.group(2);
            String key = g.startsWith("sword") ? "sword" : g.startsWith("chest") ? "chestplate" : g.startsWith("hel") ? "helmet"
                    : (g.equals("leggings") || g.equals("pants")) ? "leggings" : g.equals("boots") ? "boots" : "armor";
            int tier = tier(m.group(1));
            items.add(new ItemRef(key, qtyBefore(t, m.start()), tier, key.equals("sword") ? 0 : prot, key.equals("sword") ? sharp : 0));
            rest.append(t, last, m.start()).append(' ');
            last = m.end();
        }
        rest.append(t.substring(last));
        String r = rest.toString();                                  // gear phrases removed so "diamond sword" isn't "diamonds"

        for (String[] s : STACKS) {
            Matcher sm = Pattern.compile(s[0]).matcher(r);
            if (sm.find()) items.add(new ItemRef(s[1], qtyBefore(r, sm.start()), -1, 0, 0));
        }

        String low = t;
        if (NEED_QUERY.matcher(low).find()) return new Parsed(items, Intent.NEED_QUERY);
        boolean trade = TRADE.matcher(low).find();
        if (!items.isEmpty()) {
            if (OFFER.matcher(low).find()) return new Parsed(items, Intent.OFFER);
            if (REQUEST.matcher(low).find() || low.contains("?")) return new Parsed(items, Intent.REQUEST);
            if (trade) return new Parsed(items, Intent.TRADE_ASK);
            return new Parsed(items, Intent.NONE);
        }
        return new Parsed(items, trade ? Intent.TRADE_ASK : Intent.NONE);
    }

    private static int tier(String w) {
        if (w == null) return -1;
        return switch (w) { case "netherite" -> 5; case "diamond" -> 4; case "iron" -> 3; case "chainmail", "stone" -> 2; default -> 1; };
    }

    private static int qtyBefore(String t, int idx) {
        Matcher m = Pattern.compile("(\\d{1,2})\\s*x?\\s*$").matcher(t.substring(0, idx));
        if (m.find()) return Integer.parseInt(m.group(1));
        Matcher x = Pattern.compile("x(\\d{1,2})\\s*$").matcher(t.substring(0, idx));
        return x.find() ? Integer.parseInt(x.group(1)) : -1;
    }

    private static int level(String t, String name) {
        Matcher m = Pattern.compile(name + "\\s*(iv|v|iii|ii|i|[1-5])\\b").matcher(t);
        if (m.find()) return roman(m.group(1));
        return Pattern.compile("\\b" + name + "\\b").matcher(t).find() ? 1 : 0;
    }

    private static int roman(String s) {
        return switch (s) { case "i", "1" -> 1; case "ii", "2" -> 2; case "iii", "3" -> 3; case "iv", "4" -> 4; default -> 5; };
    }
}
