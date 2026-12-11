package com.stablebots.trade;

import com.stablebots.ai.Technique;
import com.stablebots.bot.BotBrain;
import com.stablebots.bot.BotManager;
import com.stablebots.bot.BotPlayer;
import com.stablebots.chat.PhraseBank.Category;
import com.stablebots.data.RequestMemory;
import com.stablebots.data.Settings;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;

import java.util.*;

/**
 * Per-bot trading brain: works out needs from its OWN inventory, asks naturally, judges offers,
 * verifies receipts from real inventory changes, thanks, remembers, and hands out surplus to authorised recipients.
 * It never reads anyone else's inventory.
 */
public class TradeAgent {
    private final BotPlayer bot;
    private final BotBrain brain;
    private final BotManager mgr;
    private final Random rnd = new Random();

    private record Open(Need need, int before, int askedAge) {}
    private record Pending(String player, Need need, ItemRef giveBack, int until) {}
    private record Expect(String from, String key, int until) {}
    private record Offer(ItemRef ref, int until) {}

    private final Map<String, Open> open = new HashMap<>();
    private final Map<String, Integer> lastGive = new HashMap<>();
    private Map<String, Integer> snap;
    private Pending pending;
    private Expect expect;
    private Offer tradeOffer;
    private int age = -1, initAge = -1, lastReq, lastThanks = -999;

    public TradeAgent(BotPlayer bot, BotBrain brain, BotManager mgr) { this.bot = bot; this.brain = brain; this.mgr = mgr; }

    private Settings st() { return mgr.store.settings; }

    // ================================================================== tick
    public void tick(int now) {
        age = now;
        if (!st().tradeEnabled || !brain.allows(Technique.TRADE)) return;
        if (initAge < 0) { initAge = now; snap = Inv.summary(bot); lastReq = now + 100 + rnd.nextInt(400); return; }
        if (now % 5 == 0) verify();
        if (pending != null && now > pending.until()) pending = null;
        if (expect != null && now > expect.until()) expect = null;
        if (tradeOffer != null && now > tradeOffer.until()) tradeOffer = null;
        if (now % 20 == 0) maybeRequest();
    }

    /** Where to walk to collect an accepted/expected hand-over, or null. */
    public Vec3d goal() {
        String who = pending != null ? pending.player() : expect != null ? expect.from() : null;
        if (who == null) return null;
        ServerPlayerEntity p = bot.getServer().getPlayerManager().getPlayer(who);
        if (p == null || !p.isAlive() || p.getEntityWorld() != bot.getEntityWorld() || bot.distanceTo(p) > 30) return null;
        return p.getPos();
    }

    public void expectFrom(String giver, String key) { expect = new Expect(giver, key, age + 400); }

    // ================================================================== verify receipts (inventory is the only source of truth)
    private void verify() {
        Map<String, Integer> now = Inv.summary(bot);
        for (var e : now.entrySet()) {
            int delta = e.getValue() - snap.getOrDefault(e.getKey(), 0);
            if (delta > 0) onGained(e.getKey(), delta);
        }
        snap = now;
    }

    private void onGained(String key, int delta) {
        Open o = open.get(key);
        boolean expected = o != null || (pending != null && pending.need().key().equals(key)) || (expect != null && expect.key().equals(key));
        if (!expected) return;                                     // incidental pickup: stay quiet
        Entity giver = giverNear();
        if (giver == null) { if (!NeedCalculator.stillNeeded(bot, st(), key)) open.remove(key); return; }   // loot, nobody to thank
        if (!TradePermissions.canAccept(mgr.store, bot, giver) && !TradePermissions.canTrade(mgr.store, giver)) return;

        String gname = giver.getName().getString();
        Need n = o != null ? o.need() : pending != null ? pending.need() : null;
        boolean done = !NeedCalculator.stillNeeded(bot, st(), key);
        String item = (n != null && done) ? n.label() : new ItemRef(key, 1, -1, 0, 0).label();   // only claim the spec we verified
        if (age - lastThanks > 60) {
            lastThanks = age;
            Map<String, String> v = new HashMap<>(); v.put("player", gname); v.put("item", item);
            brain.speakWith(Category.THANKS, v);
        }
        brain.profile.helpers.merge(gname, 1, Integer::sum);
        if (n != null) {
            RequestMemory m = brain.profile.requests.computeIfAbsent(n.memKey(), k -> new RequestMemory());
            m.fulfilledMs = System.currentTimeMillis(); m.fulfilledBy = gname; m.unanswered = false;
            if (done) open.remove(key); else { m.asks = 0; m.lastAskMs = System.currentTimeMillis(); }
        }
        if (pending != null && pending.giveBack() != null && pending.player().equalsIgnoreCase(gname) && TradePermissions.canTrade(mgr.store, giver)) {
            final ItemRef back = pending.giveBack();
            final String who = gname;
            mgr.schedule(30, () -> giveBack(who, back));
        }
        pending = null; expect = null;
    }

    private void giveBack(String who, ItemRef ref) {
        ServerPlayerEntity p = bot.getServer().getPlayerManager().getPlayer(who);
        Surplus.Give g = Surplus.find(bot, st(), ref);
        if (p == null || g == null || !bot.isAlive() || bot.distanceTo(p) > st().shareRange * 2) return;
        giveTo(p, g);
    }

    private Entity giverNear() {
        String pref = pending != null ? pending.player() : expect != null ? expect.from() : null;
        Entity best = null; double bd = st().shareRange;
        for (ServerPlayerEntity p : bot.getServer().getPlayerManager().getPlayerList()) {
            if (p == bot || !p.isAlive() || p.getEntityWorld() != bot.getEntityWorld()) continue;
            if (p instanceof BotPlayer o && !TradePermissions.ally(bot, o)) continue;
            double d = bot.distanceTo(p);
            if (pref != null && p.getName().getString().equalsIgnoreCase(pref)) return p;
            if (d <= bd) { bd = d; best = p; }
        }
        return best;
    }

    // ================================================================== asking
    private void maybeRequest() {
        Settings s = st();
        if (!s.chatEnabled || brain.target != null || brain.engaged || pending != null || expect != null) return;
        if (age - lastReq < s.requestIntervalSeconds * 20) return;
        if (!mgr.trade.canAnnounce()) return;
        if (!mgr.enemiesOf(brain, 14).isEmpty()) return;               // never beg mid-danger

        long nowMs = System.currentTimeMillis();
        Need pick = null; RequestMemory pm = null;
        for (Need n : NeedCalculator.calc(bot, s)) {
            RequestMemory m = brain.profile.requests.get(n.memKey());
            if (m != null) {
                if (nowMs - m.fulfilledMs < s.receivedCooldownSeconds * 1000L) continue;          // just got it: don't re-ask
                if (m.gaveUp && nowMs - m.lastAskMs >= s.giveUpMinutes * 60_000L) { m.asks = 0; m.gaveUp = false; }
                if (m.gaveUp) continue;
                if (nowMs - m.lastAskMs < s.requestRepeatSeconds * 1000L * Math.max(1, m.asks)) continue;
            }
            pick = n; pm = m; break;
        }
        if (pick == null) return;

        RequestMemory mem = pm != null ? pm : brain.profile.requests.computeIfAbsent(pick.memKey(), k -> new RequestMemory());
        boolean reminder = mem.asks > 0;
        Entity to = pickAddressee();
        Category c;
        if (pick.urgent()) c = Category.REQUEST_URGENT;
        else if (reminder) c = Category.REQUEST_REMIND;
        else if (to != null) c = Category.REQUEST_TARGETED;
        else if (pick.ref().gear()) c = (pick.prot() > 0 || pick.sharp() > 0) ? Category.REQUEST_ENCHANT : Category.REQUEST_GEAR;
        else c = Category.REQUEST_STACK;

        Map<String, String> v = new HashMap<>();
        v.put("item", pick.label()); v.put("qty", String.valueOf(pick.qty()));
        if (to != null) v.put("player", to.getName().getString());
        brain.speakWith(c, v);

        mem.asks++; mem.lastAskMs = nowMs; mem.unanswered = true; mem.gaveUp = mem.asks >= s.maxAsksPerNeed;
        open.put(pick.key(), new Open(pick, Inv.count(bot, pick.key()), age));
        lastReq = age;
        mgr.trade.markAnnounce();
        mgr.trade.onBotRequest(bot, pick, to == null ? null : to.getName().getString());
    }

    private Entity pickAddressee() {
        List<Entity> near = new ArrayList<>();
        for (BotPlayer a : mgr.trade.alliesOf(bot)) if (a.isAlive() && bot.distanceTo(a) <= st().hearRange) near.add(a);
        for (ServerPlayerEntity p : bot.getServer().getPlayerManager().getPlayerList()) {
            if (p instanceof BotPlayer || !p.isAlive() || p.getEntityWorld() != bot.getEntityWorld() || bot.distanceTo(p) > st().hearRange) continue;
            if (TradePermissions.allowed(mgr.store, p) || brain.profile.helpers.getOrDefault(p.getName().getString(), 0) > 0) near.add(p);
        }
        if (near.isEmpty() || rnd.nextDouble() > 0.6) return null;
        Entity best = null; int bc = 0;
        for (Entity e : near) { int c = brain.profile.helpers.getOrDefault(e.getName().getString(), 0); if (c > bc) { bc = c; best = e; } }
        return best != null ? best : near.get(rnd.nextInt(near.size()));
    }

    // ================================================================== predicates used by TradeManager
    public boolean wantsAny(List<ItemRef> refs) {
        List<Need> needs = NeedCalculator.calc(bot, st());
        for (ItemRef r : refs) if (match(needs, r) != null) return true;
        return false;
    }
    public boolean canSpare(List<ItemRef> refs) {
        for (ItemRef r : refs) if (Surplus.find(bot, st(), r) != null) return true;
        return false;
    }
    public boolean hasNeedsOrSurplus() { return !NeedCalculator.calc(bot, st()).isEmpty() || Surplus.any(bot, st()) != null; }

    private static Need match(List<Need> needs, ItemRef r) {
        for (Need n : needs) if (n.key().equals(r.key()) || (r.key().equals("armor") && Arrays.asList(ItemRef.ARMOR).contains(n.key()))) return n;
        return null;
    }

    // ================================================================== reacting to chat
    /** Someone offers something. Accept, reject, or negotiate. */
    public void onOffer(ServerPlayerEntity from, List<ItemRef> refs) {
        String who = from.getName().getString();
        if (!TradePermissions.canAccept(mgr.store, bot, from) && !TradePermissions.canTrade(mgr.store, from)) return;   // unauthorised: ignore
        List<Need> needs = NeedCalculator.calc(bot, st());
        for (ItemRef r : refs) {
            Need n = match(needs, r);
            if (n == null) continue;
            Map<String, String> v = new HashMap<>(); v.put("player", who); v.put("item", n.label());
            boolean tierLow = n.tier() > 0 && r.gear() && r.tier() < n.tier();
            boolean tierUnknown = n.tier() >= 3 && r.gear() && r.tier() < 0;
            boolean protLow = n.prot() > 0 && r.gear() && r.prot() < n.prot();
            if (tierLow || tierUnknown || protLow) {                  // not good enough (or unclear): negotiate
                brain.speakWith(Category.OFFER_NEGOTIATE, v);
                Surplus.Give any = Surplus.any(bot, st());
                if (any != null && rnd.nextDouble() < 0.5) { Map<String, String> c = new HashMap<>(v); c.put("give", any.label()); brain.speakWith(Category.TRADE_COUNTER, c); }
                return;
            }
            ItemRef back = (tradeOffer != null && TradePermissions.canTrade(mgr.store, from)) ? tradeOffer.ref() : null;
            pending = new Pending(who, n, back, age + st().offerWindowSeconds * 20);
            brain.speakWith(Category.OFFER_ACCEPT, v);
            return;
        }
        if (!refs.isEmpty()) {
            Map<String, String> v = new HashMap<>(); v.put("player", who); v.put("item", refs.get(0).label());
            brain.speakWith(Category.OFFER_REJECT, v);
        }
    }

    /** Someone asks for items. Give if authorised and spare; otherwise decline or propose a trade. */
    public void onPlayerRequest(ServerPlayerEntity from, List<ItemRef> refs) {
        Settings s = st();
        String who = from.getName().getString();
        if (TradePermissions.denied(mgr.store, from)) return;
        ItemRef r = refs.get(0);
        Map<String, String> v = new HashMap<>(); v.put("player", who); v.put("item", r.label());
        Surplus.Give g = Surplus.find(bot, s, r);
        if (g == null) { brain.speakWith(Category.DECLINE_NONE, v); return; }
        if (TradePermissions.canGive(mgr.store, bot, from)) {
            if (age - lastGive.getOrDefault(who.toLowerCase(), -99999) < s.giveCooldownSeconds * 20) return;
            giveTo(from, g);
            return;
        }
        brain.speakWith(Category.DECLINE_PERM, v);                    // not authorised for gifts: offer a swap instead
        if (TradePermissions.canTrade(mgr.store, from)) tradeOffer = new Offer(r, age + 600);
    }

    public void onTradeAsk(ServerPlayerEntity from) {
        List<Need> needs = NeedCalculator.calc(bot, st());
        Surplus.Give any = Surplus.any(bot, st());
        Map<String, String> v = new HashMap<>(); v.put("player", from.getName().getString());
        if (any != null && TradePermissions.canTrade(mgr.store, from)) {
            v.put("give", any.label());
            tradeOffer = new Offer(new ItemRef(any.key(), any.count(), -1, 0, 0), age + 600);
            brain.speakWith(Category.TRADE_OFFER, v);
        } else if (!needs.isEmpty()) { v.put("item", needs.get(0).label()); brain.speakWith(Category.NEED_REPLY, v); }
        else brain.speakWith(Category.NEED_NONE, v);
    }

    public void onNeedQuery(ServerPlayerEntity from) {
        List<Need> needs = NeedCalculator.calc(bot, st());
        Map<String, String> v = new HashMap<>(); v.put("player", from.getName().getString());
        if (needs.isEmpty()) brain.speakWith(Category.NEED_NONE, v);
        else { v.put("item", needs.get(0).label()); brain.speakWith(Category.NEED_REPLY, v); }
    }

    // ================================================================== giving
    /** Removes the stack from this bot's inventory and throws it toward the recipient. Caller must have checked permissions. */
    public void giveTo(Entity to, Surplus.Give g) {
        ItemStack src = bot.getInventory().getStack(g.slot());
        if (src.isEmpty() || !Inv.matches(src, g.key())) return;                        // changed since we looked
        ItemStack taken = src.split(Math.min(g.count(), src.getCount()));
        var w = bot.world();
        Vec3d from = bot.getEyePos().subtract(0, 0.3, 0);
        Vec3d dir = to.getEyePos().subtract(from).normalize().multiply(0.3);
        ItemEntity e = new ItemEntity(w, from.x, from.y, from.z, taken, dir.x, dir.y + 0.1, dir.z);
        e.setPickupDelay(10);
        w.spawnEntity(e);
        bot.swingHand(Hand.MAIN_HAND);
        Map<String, String> v = new HashMap<>(); v.put("give", g.label()); v.put("item", g.label()); v.put("player", to.getName().getString());
        brain.speakWith(Category.GIVE, v);
        lastGive.put(to.getName().getString().toLowerCase(), age);
        brain.profile.given += taken.getCount();
        if (to instanceof BotPlayer r && r.brain != null) r.brain.trade.expectFrom(bot.getName().getString(), g.key());
    }

    // ================================================================== debug / commands
    public List<String> describeNeeds() {
        List<String> out = new ArrayList<>();
        for (Need n : NeedCalculator.calc(bot, st())) out.add(n.label() + (n.ref().gear() ? "" : " (need " + n.qty() + ")") + " [priority " + n.priority() + "]");
        return out;
    }
}
