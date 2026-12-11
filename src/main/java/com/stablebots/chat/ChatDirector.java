package com.stablebots.chat;

import com.stablebots.bot.BotBrain;
import com.stablebots.bot.BotManager;
import com.stablebots.bot.BotPlayer;
import com.stablebots.chat.PhraseBank.Category;
import com.stablebots.data.Settings;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.*;

/** Handles conversation: replying to players, avoiding repeats, bot-to-bot chats, breaking silences. */
public class ChatDirector {
    private final BotManager mgr;
    private final Random rnd = new Random();
    private int lastHumanChat, lastInitiate;
    private final Map<String, String> lastMsg = new HashMap<>();
    private final Map<String, Integer> lastMsgTick = new HashMap<>();
    private final Map<String, Integer> convoUntil = new HashMap<>();

    private static final Set<String> GREETS = Set.of("hi", "hey", "hello", "yo", "sup", "wassup", "heyo", "hola", "hii", "hiya", "ayo");
    private static final Set<String> QWORDS = Set.of("who", "what", "why", "how", "where", "when", "can", "could", "do", "does",
            "did", "is", "are", "anyone", "anybody", "wanna", "should");

    public ChatDirector(BotManager mgr) { this.mgr = mgr; }

    private Settings s() { return mgr.store.settings; }

    // ------------------------------------------------------------------ a human spoke
    public void onPlayerChat(ServerPlayerEntity sender, String text) {
        if (sender instanceof BotPlayer || text == null) return;
        Settings s = s();
        lastHumanChat = mgr.ticks();
        if (!s.chatEnabled || !s.replyToPlayers) return;

        String who = sender.getName().getString();
        String norm = text.toLowerCase().replaceAll("[^a-z0-9? ]", "").trim();
        boolean repeat = norm.equals(lastMsg.get(who)) && mgr.ticks() - lastMsgTick.getOrDefault(who, -99999) < 1200;
        lastMsg.put(who, norm); lastMsgTick.put(who, mgr.ticks());

        if (mgr.trade.onChat(sender, text, repeat)) return;         // item requests / offers / trades

        Category c = classify(norm);
        if (c == null) return;
        if (repeat && rnd.nextDouble() < s.repeatIgnoreChance) return;   // don't answer spam
        if (rnd.nextDouble() > s.replyChance) return;

        List<BotPlayer> hearing = new ArrayList<>();
        for (BotPlayer b : mgr.all())
            if (b.isAlive() && b.brain != null && !b.brain.engaged && b.getEntityWorld() == sender.getEntityWorld()
                    && b.distanceTo(sender) <= s.hearRange) hearing.add(b);
        if (hearing.isEmpty()) return;

        BotPlayer responder = hearing.get(rnd.nextInt(hearing.size()));   // one bot answers, not all
        int delay = s.replyDelayMinTicks + rnd.nextInt(Math.max(1, s.replyDelayMaxTicks - s.replyDelayMinTicks));
        BotBrain br = responder.brain;
        mgr.schedule(delay, () -> br.speak(c, who, "", true));
    }

    private Category classify(String norm) {
        if (norm.isEmpty()) return null;
        String first = norm.split(" ")[0];
        if (GREETS.contains(first) || norm.startsWith("whats up") || norm.startsWith("wassup") || norm.startsWith("what up")) return Category.GREET;
        if (norm.contains("?") || QWORDS.contains(first)) return Category.ANSWER;
        return null;
    }

    // ------------------------------------------------------------------ periodic: silence breaker + bot chats
    public void tick() {
        Settings s = s();
        int now = mgr.ticks();
        if (!s.chatEnabled || now % 40 != 0) return;

        if (s.initiateWhenSilent && now - lastHumanChat > s.silenceSeconds * 20 && now - lastInitiate > s.silenceSeconds * 20) {
            BotPlayer b = pickIdleNearHuman();
            if (b != null) { lastInitiate = now; b.brain.speak(Category.IDLE_CHAT, "", "", true); }
        }

        if (s.botConversations && rnd.nextDouble() < s.botConvoChance) startBotConversation();
    }

    private BotPlayer pickIdleNearHuman() {
        List<BotPlayer> c = new ArrayList<>();
        for (BotPlayer b : mgr.all()) {
            if (!b.isAlive() || b.brain == null || b.brain.engaged || b.brain.target != null) continue;
            for (ServerPlayerEntity p : b.getServer().getPlayerManager().getPlayerList())
                if (!(p instanceof BotPlayer) && p.getEntityWorld() == b.getEntityWorld() && b.distanceTo(p) <= s().hearRange) { c.add(b); break; }
        }
        return c.isEmpty() ? null : c.get(rnd.nextInt(c.size()));
    }

    private void startBotConversation() {
        int now = mgr.ticks();
        List<BotPlayer> idle = new ArrayList<>();
        for (BotPlayer b : mgr.all())
            if (b.isAlive() && b.brain != null && b.brain.target == null && !b.brain.engaged
                    && convoUntil.getOrDefault(b.getName().getString(), 0) < now) idle.add(b);
        Collections.shuffle(idle, rnd);
        for (int i = 0; i < idle.size(); i++) {
            BotPlayer a = idle.get(i);
            for (int j = i + 1; j < idle.size(); j++) {
                BotPlayer b = idle.get(j);
                if (a.getEntityWorld() != b.getEntityWorld() || a.distanceTo(b) > 12) continue;
                if (!Objects.equals(a.brain.teamId, b.brain.teamId)) continue;     // enemies fight, they don't chat
                converse(a, b);
                return;
            }
        }
    }

    private void converse(BotPlayer a, BotPlayer b) {
        int now = mgr.ticks();
        int cd = s().botConvoCooldownSeconds * 20;
        convoUntil.put(a.getName().getString(), now + cd);
        convoUntil.put(b.getName().getString(), now + cd);
        String an = a.getName().getString(), bn = b.getName().getString();

        boolean greet = rnd.nextBoolean();
        Category open = greet ? Category.GREET : Category.IDLE_CHAT;
        Category reply = greet ? Category.GREET : Category.ANSWER;
        a.brain.speak(open, bn, "", true);
        int t = 30 + rnd.nextInt(40);
        mgr.schedule(t, () -> b.brain.speak(reply, an, "", true));
        if (rnd.nextDouble() < 0.4) {                                     // sometimes it goes a third turn
            int t2 = t + 40 + rnd.nextInt(40);
            mgr.schedule(t2, () -> a.brain.speak(Category.IDLE_CHAT, bn, "", true));
        }
        if (rnd.nextDouble() < 0.2) mgr.schedule(t + 100, () -> b.brain.speak(Category.ANSWER, an, "", true));
    }
}
