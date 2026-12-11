package com.stablebots.gui;

import com.stablebots.StableBotsMod;
import com.stablebots.ai.FightStyle;
import com.stablebots.ai.SkillKnob;
import com.stablebots.ai.Trait;
import com.stablebots.data.BotProfile;
import com.stablebots.ai.SkillLevel;
import com.stablebots.ai.Technique;
import com.stablebots.bot.BotManager;
import com.stablebots.data.Settings;
import com.stablebots.team.KitDef;
import com.stablebots.team.Team;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.screen.SimpleNamedScreenHandlerFactory;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Style;
import net.minecraft.text.Text;

import java.lang.reflect.Field;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * Server-side chest GUI: /stablebots settings. Click items to change values.
 * Left click = +/toggle, right click = -. No client mod needed.
 */
public final class SettingsGui {
    private SettingsGui() {}
    private static BotManager mgr() { return StableBotsMod.BOTS; }

    public static void openMain(ServerPlayerEntity p) { open(p, SettingsGui::main); }
    public static void openTeam(ServerPlayerEntity p, Team t) { open(p, m -> teamPage(m, t)); }

    public static void openTraits(ServerPlayerEntity p, BotProfile prof) { open(p, m -> traitsPage(m, prof)); }

    static void traitsPage(Menu m, BotProfile p) {
        m.clear();
        m.set(4, icon(Items.PLAYER_HEAD, p.name, "Combat behavior settings", "Left +5, right -5"), null);
        int slot = 19;
        for (Trait t : Trait.values()) {
            int v = t.get(p);
            m.set(slot++, icon(traitIcon(t), t.label + " " + v + "%", t.description, "Left +5, right -5"), b -> {
                t.set(p, v + (b == 1 ? -5 : 5)); mgr().store.save(); traitsPage(m, p); });
        }
        m.set(37, icon(Items.NETHERITE_SWORD, "Style: " + p.fightStyle, "Click for next style"), b -> {
            FightStyle[] all = FightStyle.values(); p.fightStyle = all[(p.fightStyle.ordinal() + 1) % all.length]; mgr().store.save(); traitsPage(m, p); });
        m.set(39, icon(levelIcon(p.level), "Difficulty: " + (p.level == null ? "AUTO" : p.level), "Left = next, right = previous"), b -> {
            p.level = cycleLevel(p.level, b == 1 ? -1 : 1); mgr().store.save(); traitsPage(m, p); });
        m.set(41, icon(p.aggressive ? Items.RED_DYE : Items.LIME_DYE, p.aggressive ? "Aggressive: ON" : "Aggressive: OFF (only fights back)", "Click to toggle"), b -> {
            p.aggressive = !p.aggressive; mgr().store.save(); traitsPage(m, p); });
    }

    private static Item traitIcon(Trait t) {
        return switch (t) { case AGGRESSION -> Items.IRON_SWORD; case REACTION -> Items.CLOCK; case AIM -> Items.SPECTRAL_ARROW;
            case MOVEMENT -> Items.LEATHER_BOOTS; case DEFENSE -> Items.SHIELD; case AWARENESS -> Items.ENDER_EYE; };
    }

    private static void open(ServerPlayerEntity p, Consumer<Menu> first) {
        p.openHandledScreen(new SimpleNamedScreenHandlerFactory((id, inv, pl) -> {
            Menu m = new Menu(id, inv);
            first.accept(m);
            return m;
        }, Text.literal("StableBots Settings")));
    }

    // =========================================================== menu plumbing
    static final class Menu extends GenericContainerScreenHandler {
        final SimpleInventory inv;
        final Map<Integer, IntConsumer> actions = new HashMap<>();

        Menu(int id, PlayerInventory pi) { this(id, pi, new SimpleInventory(54)); }
        private Menu(int id, PlayerInventory pi, SimpleInventory inv) {
            super(ScreenHandlerType.GENERIC_9X6, id, pi, inv, 6);
            this.inv = inv;
        }

        void clear() { for (int i = 0; i < 54; i++) inv.setStack(i, ItemStack.EMPTY); actions.clear(); }

        void set(int slot, ItemStack s, IntConsumer click) { inv.setStack(slot, s); if (click != null) actions.put(slot, click); }

        @Override
        public void onSlotClick(int slot, int button, SlotActionType type, PlayerEntity player) {
            if (slot >= 0 && slot < 54) { var a = actions.get(slot); if (a != null) a.accept(button); }
            this.syncState();      // cancel everything else: nothing can be taken or placed
        }

        @Override public ItemStack quickMove(PlayerEntity player, int slot) { return ItemStack.EMPTY; }
        @Override public boolean canUse(PlayerEntity player) { return true; }
    }

    static ItemStack icon(Item item, String name, String... lore) {
        ItemStack s = new ItemStack(item);
        s.set(DataComponentTypes.CUSTOM_NAME, Text.literal(name).setStyle(Style.EMPTY.withItalic(false)));
        List<Text> l = new ArrayList<>();
        for (String x : lore) l.add(Text.literal(x).setStyle(Style.EMPTY.withItalic(false).withColor(0xAAAAAA)));
        if (!l.isEmpty()) s.set(DataComponentTypes.LORE, new LoreComponent(l));
        return s;
    }

    private static void back(Menu m, Consumer<Menu> to) { m.set(49, icon(Items.ARROW, "Back"), b -> to.accept(m)); }

    // =========================================================== pages
    static void main(Menu m) {
        m.clear();
        m.set(11, icon(Items.WHITE_BANNER, "Team Settings", "Friendly fire, colour, name tag,", "skill level, kits, spawning"), b -> teamList(m));
        m.set(13, icon(Items.DIAMOND_SWORD, "Skill Sliders (global)", "Reaction, aim, web, IQ, clutch,", "chatty, mace, cart"), b -> sliders(m, null));
        m.set(15, icon(Items.WRITABLE_BOOK, "Chat & Behaviour", "Replies, silence breaker,", "bot conversations, fight talk"), b -> chat(m));
        m.set(22, icon(Items.EMERALD, "Trading & Requests", "Wanted loadout, request timing,", "sharing permissions"), b -> trading(m));
    }

    static void teamList(Menu m) {
        m.clear();
        List<String> ids = new ArrayList<>(mgr().store.teams.keySet());
        Collections.sort(ids);
        int i = 0;
        for (String id : ids) {
            if (i >= 45) break;
            Team t = mgr().store.teams.get(id);
            long n = mgr().all().stream().filter(b -> b.brain != null && id.equals(b.brain.teamId)).count();
            m.set(i++, icon(woolFor(t.color), "Team " + id, "Level: " + (t.level == null ? "auto" : t.level), n + " bots alive", "Click to edit"),
                    b -> teamPage(m, t));
        }
        if (ids.isEmpty()) m.set(22, icon(Items.BARRIER, "No teams yet", "Create one: /stablebots team <name> info"), null);
        back(m, SettingsGui::main);
    }

    static void teamPage(Menu m, Team t) {
        m.clear();
        m.set(4, icon(woolFor(t.color), "Team " + t.id), null);

        m.set(10, icon(t.friendlyFire ? Items.TNT : Items.SHIELD, "Friendly fire: " + (t.friendlyFire ? "ON" : "OFF"), "Click to toggle"),
                b -> { t.friendlyFire = !t.friendlyFire; mgr().refreshTeam(t); teamPage(m, t); });

        m.set(11, icon(woolFor(t.color), "Colour: " + t.color, "Name tag / team colour", "Left = next, right = previous"),
                b -> { t.color = cycleColor(t.color, b == 1 ? -1 : 1); mgr().refreshTeam(t); teamPage(m, t); });

        m.set(12, icon(Items.NAME_TAG, "Name tag: " + (t.nameTag ? "visible" : "hidden"), "Click to toggle"),
                b -> { t.nameTag = !t.nameTag; mgr().refreshTeam(t); teamPage(m, t); });

        m.set(13, icon(levelIcon(t.level), "Skill level: " + (t.level == null ? "AUTO" : t.level),
                        "BEGINNER > DECENT > PRO > SWEATY > AUTO", "Left = next, right = previous"),
                b -> { t.level = cycleLevel(t.level, b == 1 ? -1 : 1); mgr().refreshTeam(t); teamPage(m, t); });

        m.set(14, icon(Items.BOOK, "Talk level: " + (int) (t.talk * 100) + "%", "Left +10, right -10"),
                b -> { t.talk = clamp(t.talk + (b == 1 ? -0.1 : 0.1), 0, 1); mgr().refreshTeam(t); teamPage(m, t); });

        m.set(15, icon(Items.IRON_SWORD, "Max bots per target: " + t.maxFocus, "Left +1, right -1"),
                b -> { t.maxFocus = Math.max(1, Math.min(10, t.maxFocus + (b == 1 ? -1 : 1))); mgr().refreshTeam(t); teamPage(m, t); });

        m.set(16, icon(Items.GOLDEN_HELMET, "Commander chance: " + (int) (t.commanderChance * 100) + "%", "Left +5, right -5"),
                b -> { t.commanderChance = clamp(t.commanderChance + (b == 1 ? -0.05 : 0.05), 0, 1); mgr().refreshTeam(t); teamPage(m, t); });

        m.set(19, icon(Items.CHEST, "Save team kit", "Copies YOUR inventory", "Current items: " + t.kit.slots.size()), b -> {
            ServerPlayerEntity p = viewer(m);
            if (p != null) { t.kit = KitDef.fromPlayer(p, mgr().server().getRegistryManager()); mgr().refreshTeam(t); }
            teamPage(m, t);
        });
        m.set(20, icon(Items.ENDER_CHEST, "Save commander kit", "Copies YOUR inventory", "Current items: " + t.commanderKit.slots.size()), b -> {
            ServerPlayerEntity p = viewer(m);
            if (p != null) { t.commanderKit = KitDef.fromPlayer(p, mgr().server().getRegistryManager()); mgr().refreshTeam(t); }
            teamPage(m, t);
        });
        m.set(21, icon(Items.DIAMOND_SWORD, "Team skill sliders", "Override the global sliders for this team"), b -> sliders(m, t));
        m.set(22, icon(Items.CRAFTING_TABLE, "Techniques", "Allow / forbid skills for this team"), b -> techniques(m, t));
        m.set(23, icon(Items.ZOMBIE_HEAD, "Spawn 6 bots here", "Uses this team's kit"), b -> {
            ServerPlayerEntity p = viewer(m);
            if (p != null) mgr().massSpawn((net.minecraft.server.world.ServerWorld) p.getEntityWorld(), p.getPos(), t.id, 6, 6);
        });
        back(m, SettingsGui::teamList);
    }

    static void techniques(Menu m, Team t) {
        m.clear();
        int i = 9;
        for (Technique x : Technique.values()) {
            boolean on = t.allows(x);
            m.set(i++, icon(on ? Items.LIME_DYE : Items.GRAY_DYE, x.name() + ": " + (on ? "ON" : "OFF"), "Click to toggle"), b -> {
                if (on) t.disabled.add(x); else t.disabled.remove(x);
                mgr().refreshTeam(t); techniques(m, t);
            });
        }
        back(m, mm -> teamPage(mm, t));
    }

    /** t == null edits the global sliders; otherwise per-team overrides. */
    static void sliders(Menu m, Team t) {
        m.clear();
        Settings st = mgr().store.settings;
        int slot = 19;
        for (SkillKnob k : SkillKnob.values()) {
            int cur = t != null && t.knobs.containsKey(k.name()) ? t.knobs.get(k.name()) : st.knob(k);
            String src = t == null ? "global" : (t.knobs.containsKey(k.name()) ? "team override" : "from global");
            m.set(slot++, icon(knobIcon(k), k + ": " + cur, src, "0-100, 50 = neutral", "Left +10, right -10"), b -> {
                int nv = Math.max(0, Math.min(100, cur + (b == 1 ? -10 : 10)));
                if (t != null) t.knobs.put(k.name(), nv); else setKnob(st, k, nv);
                mgr().store.save(); sliders(m, t);
            });
        }
        if (t != null) m.set(31, icon(Items.BARRIER, "Clear team overrides"), b -> { t.knobs.clear(); mgr().store.save(); sliders(m, t); });
        back(m, t == null ? SettingsGui::main : mm -> teamPage(mm, t));
    }

    static void chat(Menu m) { fieldPage(m, false); }
    static void trading(Menu m) { fieldPage(m, true); }

    /** Generic editor for Settings fields. trade=true shows the trading fields, false shows the chat fields. */
    private static void fieldPage(Menu m, boolean trade) {
        m.clear();
        Settings st = mgr().store.settings;
        int i = 9;
        for (Field f : Settings.class.getFields()) {
            String n = f.getName();
            if (n.startsWith("skill") || Settings.isTradeKey(n) != trade || i >= 45) continue;
            try {
                Class<?> ty = f.getType(); Object v = f.get(st);
                if (ty == boolean.class) {
                    boolean on = (boolean) v;
                    m.set(i++, icon(on ? Items.LIME_DYE : Items.RED_DYE, n + ": " + on, "Click to toggle"), b -> {
                        try { f.setBoolean(st, !on); } catch (Exception ignored) {}
                        mgr().store.save(); fieldPage(m, trade);
                    });
                } else if (ty == int.class || ty == double.class) {
                    m.set(i++, icon(Items.PAPER, n + ": " + v, "Left +, right -"), b -> {
                        try {
                            if (ty == int.class) { int cur = f.getInt(st); int step = cur < 20 ? 1 : 10; f.setInt(st, Settings.clampField(n, cur + (b == 1 ? -step : step))); }
                            else f.setDouble(st, Math.round(clamp(f.getDouble(st) + (b == 1 ? -0.05 : 0.05), 0, 1) * 100) / 100.0);
                        } catch (Exception ignored) {}
                        mgr().store.save(); fieldPage(m, trade);
                    });
                }
            } catch (Exception ignored) {}
        }
        back(m, SettingsGui::main);
    }

    // =========================================================== helpers
    private static ServerPlayerEntity viewer(Menu m) {
        // the player's own inventory is the second part of the handler: find who owns it
        for (var s : m.slots) if (s.inventory instanceof PlayerInventory pi && pi.player instanceof ServerPlayerEntity sp) return sp;
        return null;
    }

    private static void setKnob(Settings st, SkillKnob k, int v) {
        switch (k) {
            case REACTION -> st.skillReaction = v; case AIM -> st.skillAim = v; case WEB -> st.skillWebPlacement = v;
            case IQ -> st.skillIQ = v; case CLUTCH -> st.skillClutch = v; case CHATTY -> st.skillChatty = v;
            case MACE -> st.skillMace = v; case CART -> st.skillCart = v;
        }
    }

    private static Item knobIcon(SkillKnob k) {
        return switch (k) { case REACTION -> Items.CLOCK; case AIM -> Items.SPECTRAL_ARROW; case WEB -> Items.COBWEB; case IQ -> Items.ENCHANTED_BOOK;
            case CLUTCH -> Items.GOLDEN_APPLE; case CHATTY -> Items.PAPER; case MACE -> Items.MACE; case CART -> Items.TNT_MINECART; };
    }

    private static Item levelIcon(SkillLevel l) {
        if (l == null) return Items.COMPASS;
        return switch (l) { case BEGINNER -> Items.WOODEN_SWORD; case DECENT -> Items.IRON_SWORD; case PRO -> Items.DIAMOND_SWORD; case SWEATY -> Items.NETHERITE_SWORD; };
    }

    private static SkillLevel cycleLevel(SkillLevel cur, int dir) {
        List<SkillLevel> order = new ArrayList<>(Arrays.asList(SkillLevel.values())); order.add(null);   // null = auto
        int i = order.indexOf(cur);
        return order.get(Math.floorMod(i + dir, order.size()));
    }

    private static final String[] COLORS = {"white", "gray", "dark_gray", "black", "red", "dark_red", "gold", "yellow", "green", "dark_green",
            "aqua", "dark_aqua", "blue", "dark_blue", "light_purple", "dark_purple"};

    public static String cycleColor(String cur, int dir) {
        int i = Arrays.asList(COLORS).indexOf(cur);
        return COLORS[Math.floorMod((i < 0 ? 0 : i) + dir, COLORS.length)];
    }

    private static Item woolFor(String c) {
        return switch (c) {
            case "red" -> Items.RED_WOOL; case "dark_red" -> Items.RED_CONCRETE; case "gold" -> Items.ORANGE_WOOL; case "yellow" -> Items.YELLOW_WOOL;
            case "green" -> Items.LIME_WOOL; case "dark_green" -> Items.GREEN_WOOL; case "aqua" -> Items.LIGHT_BLUE_WOOL; case "dark_aqua" -> Items.CYAN_WOOL;
            case "blue" -> Items.BLUE_WOOL; case "dark_blue" -> Items.BLUE_CONCRETE; case "light_purple" -> Items.PINK_WOOL; case "dark_purple" -> Items.PURPLE_WOOL;
            case "gray" -> Items.LIGHT_GRAY_WOOL; case "dark_gray" -> Items.GRAY_WOOL; case "black" -> Items.BLACK_WOOL; default -> Items.WHITE_WOOL;
        };
    }

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
}
