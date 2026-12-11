package com.stablebots.trade;

import com.stablebots.bot.BotManager;
import com.stablebots.bot.BotPlayer;
import com.stablebots.data.Settings;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.*;
import java.util.function.Predicate;

/** Routes trade-related chat to the right bot, and lets allied bots answer each other's requests. */
public class TradeManager {
    private final BotManager mgr;
    private final Random rnd = new Random();
    private int lastAnnounce = -99999;

    public TradeManager(BotManager mgr) { this.mgr = mgr; }

    public boolean canAnnounce() { return mgr.ticks() - lastAnnounce >= mgr.store.settings.globalRequestGapSeconds * 20; }
    public void markAnnounce() { lastAnnounce = mgr.ticks(); }

    public List<BotPlayer> alliesOf(BotPlayer me) {
        List<BotPlayer> out = new ArrayList<>();
        for (BotPlayer b : mgr.all())
            if (b != me && b.isAlive() && b.brain != null && TradePermissions.ally(me, b) && b.getEntityWorld() == me.getEntityWorld()) out.add(b);
        return out;
    }

    // ------------------------------------------------------------------ a human spoke
    /** @return true if the message was trade talk (so normal small-talk replies are skipped) */
    public boolean onChat(ServerPlayerEntity sender, String text, boolean repeat) {
        Settings s = mgr.store.settings;
        if (!s.tradeEnabled || !s.chatEnabled) return false;
        if (TradePermissions.denied(mgr.store, sender)) return false;
        ItemVocab.Parsed p = ItemVocab.parse(text);
        if (p.intent() == ItemVocab.Intent.NONE) return false;
        if (repeat && rnd.nextDouble() < s.repeatIgnoreChance) return true;        // don't answer repeated spam

        List<BotPlayer> hearing = new ArrayList<>();
        for (BotPlayer b : mgr.all())
            if (b.isAlive() && b.brain != null && !b.brain.engaged && b.getEntityWorld() == sender.getEntityWorld()
                    && b.distanceTo(sender) <= s.hearRange) hearing.add(b);
        if (hearing.isEmpty()) return false;

        String low = text.toLowerCase();
        BotPlayer named = null;
        for (BotPlayer b : hearing) if (low.contains(b.getName().getString().toLowerCase())) named = b;

        Predicate<BotPlayer> fits = switch (p.intent()) {
            case OFFER -> b -> b.brain.trade.wantsAny(p.items());
            case REQUEST -> b -> b.brain.trade.canSpare(p.items());
            case TRADE_ASK -> b -> b.brain.trade.hasNeedsOrSurplus();
            default -> b -> true;
        };
        BotPlayer pick = choose(hearing, named, fits, sender);
        if (pick == null) {
            if (named != null) pick = named;
            else if ((p.intent() == ItemVocab.Intent.REQUEST || p.intent() == ItemVocab.Intent.OFFER) && rnd.nextDouble() < 0.4)
                pick = hearing.get(rnd.nextInt(hearing.size()));               // someone says "I'm out" / "I'm good"
        }
        if (pick == null) return true;

        final BotPlayer b = pick;
        final ItemVocab.Intent intent = p.intent();
        int delay = s.replyDelayMinTicks + rnd.nextInt(Math.max(1, s.replyDelayMaxTicks - s.replyDelayMinTicks));
        mgr.schedule(delay, () -> {
            if (!b.isAlive() || b.brain == null || sender.isRemoved()) return;
            TradeAgent a = b.brain.trade;
            switch (intent) {
                case OFFER -> a.onOffer(sender, p.items());
                case REQUEST -> a.onPlayerRequest(sender, p.items());
                case TRADE_ASK -> a.onTradeAsk(sender);
                case NEED_QUERY -> a.onNeedQuery(sender);
                default -> {}
            }
        });
        return true;
    }

    private BotPlayer choose(List<BotPlayer> hearing, BotPlayer named, Predicate<BotPlayer> fits, ServerPlayerEntity sender) {
        if (named != null && fits.test(named)) return named;
        BotPlayer best = null; double bd = 1e9;
        for (BotPlayer b : hearing) {
            if (!fits.test(b)) continue;
            double d = b.distanceTo(sender);
            if (d < bd) { bd = d; best = b; }
        }
        return best;
    }

    // ------------------------------------------------------------------ a bot asked: allied bots may answer
    public void onBotRequest(BotPlayer requester, Need need, String addressed) {
        Settings s = mgr.store.settings;
        if (!s.tradeEnabled) return;
        BotPlayer best = null; double bd = 1e9;
        for (BotPlayer a : alliesOf(requester)) {
            if (a.brain.engaged || a.distanceTo(requester) > s.hearRange) continue;
            if (!TradePermissions.canGive(mgr.store, a, requester)) continue;
            if (Surplus.find(a, s, need.ref()) == null) continue;
            double d = a.distanceTo(requester) - (a.getName().getString().equalsIgnoreCase(addressed) ? 100 : 0);
            if (d < bd) { bd = d; best = a; }
        }
        if (best == null || rnd.nextDouble() > 0.75) return;
        final BotPlayer giver = best;
        requester.brain.trade.expectFrom(giver.getName().getString(), need.key());
        mgr.schedule(30 + rnd.nextInt(60), () -> {
            if (!giver.isAlive() || !requester.isAlive() || giver.brain.engaged) return;
            Surplus.Give g = Surplus.find(giver, s, need.ref());                     // re-check: inventory may have changed
            if (g != null && TradePermissions.canGive(mgr.store, giver, requester)) giver.brain.trade.giveTo(requester, g);
        });
    }
}
