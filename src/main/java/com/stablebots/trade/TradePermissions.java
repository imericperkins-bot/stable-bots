package com.stablebots.trade;

import com.stablebots.bot.BotPlayer;
import com.stablebots.data.Settings;
import com.stablebots.data.Store;
import net.minecraft.entity.Entity;

import java.util.Objects;

/** One place that decides who may receive from / give to a bot. Everything inventory-related goes through here. */
public final class TradePermissions {
    private TradePermissions() {}

    private static String n(Entity e) { return e.getName().getString().toLowerCase(); }

    public static boolean ally(BotPlayer a, Entity o) {
        return o instanceof BotPlayer b && a.brain != null && b.brain != null && Objects.equals(a.brain.teamId, b.brain.teamId);
    }

    public static boolean denied(Store st, Entity o) { return st.lists.deny.contains(n(o)); }
    public static boolean allowed(Store st, Entity o) { return st.lists.allow.contains(n(o)); }

    /** May this bot hand items to `to` as a gift? */
    public static boolean canGive(Store st, BotPlayer giver, Entity to) {
        Settings s = st.settings;
        if (!s.tradeEnabled || denied(st, to)) return false;
        if (ally(giver, to)) return s.giveToTeammates;
        if (to instanceof BotPlayer) return false;                 // never feed enemy bots
        return s.giveToPlayers || allowed(st, to);
    }

    /** Will this bot accept items/offers from `from`? */
    public static boolean canAccept(Store st, BotPlayer receiver, Entity from) {
        Settings s = st.settings;
        if (!s.tradeEnabled || denied(st, from)) return false;
        if (ally(receiver, from)) return s.acceptFromTeammates;
        if (from instanceof BotPlayer) return false;
        return s.acceptFromPlayers || allowed(st, from);
    }

    /** May this bot complete an agreed swap with `with`? (it receives first, then gives) */
    public static boolean canTrade(Store st, Entity with) {
        return st.settings.tradeEnabled && st.settings.allowTrades && !denied(st, with) && !(with instanceof BotPlayer);
    }
}
