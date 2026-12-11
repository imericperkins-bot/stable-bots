package com.stablebots.chat;

import java.util.*;

/**
 * All bot phrases. Edit in-game: /stablebots phrase add <category> <text>
 * Placeholders: {player} {bot} {how} {weapon} {record}
 */
public class PhraseBank {
    public enum Category {
        SPAWN,        // when the bot joins (empty by default)
        GREET,        // someone says "hi" / greeting; also opens bot-to-bot chats
        FIGHT_START,  // starting a fight
        WIN,          // winning a fight
        LOSE,         // losing a fight
        LOW_HP,       // health is low
        CHASE,        // chasing someone who runs
        DEATH,        // someone kills the bot
        ANSWER,       // someone asks a question
        IDLE_CHAT,    // small talk: bots meeting, silence-breakers
        COMBO, REVENGE, RIVAL, STREAK, TAUNT, TEAM_CALL, TEAM_HELP,
        // trading: {item} {qty} {player} {give}
        REQUEST_STACK, REQUEST_GEAR, REQUEST_ENCHANT, REQUEST_URGENT, REQUEST_REMIND, REQUEST_TARGETED, REQUEST_TRADE,
        OFFER_ACCEPT, OFFER_REJECT, OFFER_NEGOTIATE, TRADE_COUNTER, TRADE_OFFER, NEED_REPLY, NEED_NONE,
        GIVE, DECLINE_NONE, DECLINE_PERM, THANKS
    }

    public Map<String, List<String>> phrases = new HashMap<>();

    public static PhraseBank defaults() {
        PhraseBank p = new PhraseBank();
        p.addAll(Category.GREET, "yo", "sup", "what's good?", "hey bro", "yo what's up", "wassup", "hello lol",
                "you tryna fight?", "finally someone to talk to", "how's it going?");
        p.addAll(Category.FIGHT_START, "you ready?", "let's see what you got", "don't disappoint me", "run it",
                "good luck bro", "finally, a challenge", "let's get this over with", "hope you brought your gear",
                "first to lose?", "come on then");
        p.addAll(Category.WIN, "too easy", "gg", "you almost had me", "good fight tho", "run it back?",
                "that was close", "not bad", "you need more practice", "another one?", "I wasn't even warmed up");
        p.addAll(Category.LOSE, "nah no way", "okay you're actually good", "run it back", "I lagged 😭",
                "that was lucky", "good fight", "you're getting better", "rematch?", "I wasn't ready",
                "you're not winning twice");
        p.addAll(Category.LOW_HP, "wait wait", "okay this is getting serious", "I need to rethink this",
                "you're actually hitting hard", "not looking good", "this fight isn't over", "gotta play smarter",
                "you're not finishing me that easily", "okay respect", "I'm still in this");
        p.addAll(Category.CHASE, "where you going?", "come back", "don't run now", "we're not done",
                "you started this", "caught you lacking", "stop running lol", "I can see you",
                "there's nowhere to go", "finish the fight");
        p.addAll(Category.DEATH, "nahhh", "I'll remember that", "you're on my list", "revenge is coming",
                "gg bro", "that was personal", "rematch soon", "you got me this time");
        p.addAll(Category.ANSWER, "depends what you're asking", "what do you mean?", "idk honestly", "good question",
                "ask someone else 😭", "lemme think", "probably", "nah I don't think so", "why you asking?");
        p.addAll(Category.IDLE_CHAT, "anyone got spare diamonds?", "this server is quiet today", "what are y'all doing?",
                "I'm just chilling", "anybody wanna duel?", "I need a new sword", "that was crazy");
        p.addAll(Category.REQUEST_STACK, "Anyone got spare {item}?", "Who has extra {item}?", "could use some {item} if anyone has spare",
                "anybody holding {item}?", "anyone got {item} they don't need?");
        p.addAll(Category.REQUEST_GEAR, "Can someone give me a {item}?", "I need a better {item}.", "anyone have a spare {item}?", "I need a {item}, anyone?");
        p.addAll(Category.REQUEST_ENCHANT, "Can someone give me a {item}?", "looking for a {item}, anyone?", "who's got a {item}?");
        p.addAll(Category.REQUEST_URGENT, "low on health, anyone got {item}?", "I really need {item} rn", "{item} please, I'm getting wrecked");
        p.addAll(Category.REQUEST_REMIND, "still looking for {item}", "no one has {item}? ok", "last call for {item}");
        p.addAll(Category.REQUEST_TARGETED, "{player} got any spare {item}?", "{player} you holding {item}?", "yo {player}, can you spare {item}?");
        p.addAll(Category.REQUEST_TRADE, "Anyone willing to trade?", "anybody wanna trade?", "got stuff to swap if anyone's down");
        p.addAll(Category.OFFER_ACCEPT, "yes please!", "yeah I'll take that", "that works, thanks", "perfect, I'll come grab it");
        p.addAll(Category.OFFER_REJECT, "nah I'm good on {item}", "I'm all set, thanks", "don't need that one");
        p.addAll(Category.OFFER_NEGOTIATE, "got anything better? I'm after {item}", "that's a bit low, do you have {item}?", "is it {item} though?");
        p.addAll(Category.TRADE_COUNTER, "I can give you {give} for it", "how about {give} in exchange?", "swap you {give}?");
        p.addAll(Category.TRADE_OFFER, "I've got spare {give} to trade, what do you need?", "I can trade {give} if you need it");
        p.addAll(Category.NEED_REPLY, "I'm looking for {item}", "mostly {item} rn", "could use {item}");
        p.addAll(Category.NEED_NONE, "I'm all stocked, thanks", "nah I'm good");
        p.addAll(Category.GIVE, "here you go", "catch", "sending {give} your way", "dropped {give} for you");
        p.addAll(Category.DECLINE_NONE, "I'm out of {item}", "nah I need mine", "don't have spare {item}");
        p.addAll(Category.DECLINE_PERM, "can't just give stuff away, got something to trade?", "not giving freebies, what you got?");
        p.addAll(Category.THANKS, "Appreciate the gear!", "thanks {player}!", "appreciate it bro", "thanks for the {item}");
        p.addAll(Category.TEAM_CALL, "Taking {player}.");
        p.addAll(Category.TEAM_HELP, "{player} needs help!");
        return p;
    }

    /** Adds any default category that is missing from a loaded file (so updates don't wipe your edits). */
    public void mergeDefaults() {
        defaults().phrases.forEach((k, v) -> phrases.putIfAbsent(k, new ArrayList<>(v)));
    }

    public void addAll(Category c, String... texts) { for (String t : texts) add(c, t); }
    public void add(Category c, String text) { phrases.computeIfAbsent(c.name(), k -> new ArrayList<>()).add(text); }
    public boolean remove(Category c, int idx) {
        List<String> l = phrases.get(c.name());
        if (l == null || idx < 0 || idx >= l.size()) return false;
        l.remove(idx); return true;
    }
    public List<String> list(Category c) { return phrases.getOrDefault(c.name(), List.of()); }

    /** Picks a phrase that is not in `recent` (so a bot never repeats itself back to back), then records it. */
    public String pick(Category c, Random r, Map<String, String> vars, Deque<String> recent) {
        List<String> all = list(c);
        if (all.isEmpty()) return null;
        List<String> fresh = new ArrayList<>(all);
        fresh.removeAll(recent);
        if (fresh.isEmpty()) fresh = all;
        String raw = fresh.get(r.nextInt(fresh.size()));
        recent.addLast(raw);
        while (recent.size() > 6) recent.pollFirst();
        String s = raw;
        for (var e : vars.entrySet()) s = s.replace("{" + e.getKey() + "}", e.getValue());
        return s;
    }
}
