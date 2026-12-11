package com.stablebots.bot;

import com.stablebots.ai.LootIntel;
import com.stablebots.ai.SpectatorLearning;
import com.stablebots.ai.Technique;
import com.stablebots.chat.ChatDirector;
import com.stablebots.trade.TradeManager;
import com.stablebots.chat.PhraseBank;
import com.stablebots.data.BotProfile;
import com.stablebots.data.Store;
import com.stablebots.team.Team;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.scoreboard.AbstractTeam;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Vec3d;

import java.util.*;

public class BotManager {
    public final Store store = new Store();
    public final ChatDirector chat = new ChatDirector(this);
    public final TradeManager trade = new TradeManager(this);
    private final List<Task> tasks = new ArrayList<>();
    private record Task(int at, Runnable run) {}
    public boolean training, autoRespawn;
    private MinecraftServer server;
    private final Random rnd = new Random();
    private final Map<String, BotPlayer> bots = new LinkedHashMap<>();
    private final Map<String, Integer> deathAt = new HashMap<>();
    private final Map<String, UUID> focus = new HashMap<>();
    private final List<Pending> pending = new ArrayList<>();
    private int ticks;

    private record Pending(String name, ServerWorld world, Vec3d pos, String team, boolean cmd, String partner, int at, String follow, boolean defend) {}

    private static final String[] NAMES = {"Kai","Rex","Nova","Blaze","Ghost","Viper","Echo","Zed","Raven","Storm","Hawk","Jinx",
            "Onyx","Rogue","Titan","Vex","Wolf","Ash","Cobra","Drift","Frost","Hunter","Ivy","Jett","Knox","Lynx","Mace","Nyx"};

    public void init(MinecraftServer s) {
        this.server = s; store.load();
        int n = store.kitStore.reimport(s.getRegistryManager());
        if (n > 0) System.out.println("[StableBots] imported " + n + " kit(s) from " + store.kitStore.resolveSource());
    }
    public MinecraftServer server() { return server; }
    public int ticks() { return ticks; }
    public void schedule(int delay, Runnable r) { tasks.add(new Task(ticks + Math.max(1, delay), r)); }
    public Collection<BotPlayer> all() { return bots.values(); }
    public BotPlayer get(String name) {
        BotPlayer b = bots.get(name);
        if (b != null) return b;
        for (var e : bots.entrySet()) if (e.getKey().equalsIgnoreCase(name)) return e.getValue();
        return null;
    }

    public static boolean validName(String n) { return n != null && n.matches("[A-Za-z0-9_]{1,16}"); }

    /** Drops bot profiles that never did anything (random names from mass spawns) so profiles.json doesn't grow forever. */
    private void pruneProfiles() {
        store.profiles.values().removeIf(p -> p.fights == 0 && p.wins == 0 && p.losses == 0 && p.achievements.isEmpty()
                && p.requests.isEmpty() && p.helpers.isEmpty() && !bots.containsKey(p.name));
    }

    // ------------------------------------------------------------------ spawning
    public String randomName() {
        for (int i = 0; i < 50; i++) {
            String n = NAMES[rnd.nextInt(NAMES.length)] + (rnd.nextInt(90) + 10);
            if (!bots.containsKey(n)) return n;
        }
        return "Bot" + rnd.nextInt(99999);
    }

    public BotPlayer spawn(ServerWorld w, String name, Vec3d pos, String teamId, boolean commander) {
        if (!validName(name)) throw new IllegalArgumentException("Bot names must be 1-16 letters, digits or underscores.");
        ServerPlayerEntity human = server.getPlayerManager().getPlayer(name);
        if (human != null && !(human instanceof BotPlayer)) throw new IllegalArgumentException("A real player is already called " + name + ".");
        BotPlayer old = get(name);
        if (old != null) remove(old.getName().getString());
        BotPlayer bot = BotPlayer.spawn(server, w, name, pos);
        BotBrain brain = new BotBrain(bot, this, store.profile(name, rnd));
        brain.teamId = teamId; brain.commander = commander;
        bot.brain = brain;
        bots.put(name, bot);
        applyKit(bot, teamId, commander);
        Team tt = store.team(teamId);
        if (tt != null) applyStyle(tt, bot);
        brain.onSpawn();
        return bot;
    }

    public void remove(String name) {
        BotPlayer found = get(name);
        if (found != null) name = found.getName().getString();
        BotPlayer b = bots.remove(name);
        if (b != null) {
            Scoreboard sb = server.getScoreboard();
            var st = sb.getScoreHolderTeam(b.getNameForScoreboard());
            if (st != null && st.getName().startsWith("sb_")) sb.removeScoreHolderFromTeam(b.getNameForScoreboard(), st);
            b.remove();
        }
        deathAt.remove(name);
    }

    public void removeAll() { new ArrayList<>(bots.keySet()).forEach(this::remove); pending.clear(); tasks.clear(); }

    public void applyKit(BotPlayer bot, String teamId, boolean commander) {
        Team t = store.team(teamId);
        var lookup = server.getRegistryManager();
        if (t != null && commander && !t.commanderKit.isEmpty()) t.commanderKit.applyTo(bot, lookup);
        else if (t != null && !t.kit.isEmpty()) t.kit.applyTo(bot, lookup);
        else defaultKit(bot);
        LootIntel.organise(bot);
        bot.setHealth(bot.getMaxHealth());
    }

    private void defaultKit(BotPlayer bot) {
        var inv = bot.getInventory();
        for (int i = 0; i <= 40; i++) inv.setStack(i, ItemStack.EMPTY);
        inv.setStack(0, new ItemStack(Items.IRON_SWORD));
        inv.setStack(1, new ItemStack(Items.IRON_AXE));
        inv.setStack(2, new ItemStack(Items.BOW));
        inv.setStack(3, new ItemStack(Items.GOLDEN_APPLE, 3));
        inv.setStack(9, new ItemStack(Items.ARROW, 32));
        inv.setStack(39, new ItemStack(Items.IRON_HELMET));
        inv.setStack(38, new ItemStack(Items.IRON_CHESTPLATE));
        inv.setStack(37, new ItemStack(Items.IRON_LEGGINGS));
        inv.setStack(36, new ItemStack(Items.IRON_BOOTS));
        inv.setStack(40, new ItemStack(Items.SHIELD));
    }

    /** /stablebots teammassspawn: spawns `count` bots with the team's kit; rolls the commander kit per team (max 1 alive). */
    public int massSpawn(ServerWorld w, Vec3d center, String teamId, int count, double radius) {
        Team t = store.teamOrCreate(teamId);
        boolean hasCommander = bots.values().stream().anyMatch(b -> b.isAlive() && b.brain != null && b.brain.commander && teamId.equalsIgnoreCase(b.brain.teamId));
        int n = 0;
        for (int i = 0; i < count; i++) {
            double a = rnd.nextDouble() * Math.PI * 2, r = rnd.nextDouble() * radius;
            Vec3d pos = new Vec3d(center.x + Math.cos(a) * r, center.y, center.z + Math.sin(a) * r);
            boolean cmd = !hasCommander && rnd.nextDouble() < t.commanderChance;
            if (cmd) hasCommander = true;
            spawn(w, randomName(), pos, t.id, cmd);
            n++;
        }
        return n;
    }


    // ------------------------------------------------------------------ team style (colour, name tag, friendly fire)
    private static String scoreName(Team t) { String n = "sb_" + t.id; return n.length() > 16 ? n.substring(0, 16) : n; }

    /** Applies colour / name tag / friendly-fire to the vanilla scoreboard team and (optionally) adds the bot to it. */
    public void applyStyle(Team t, BotPlayer b) {
        Scoreboard sb = server.getScoreboard();
        var st = sb.getTeam(scoreName(t));
        if (st == null) st = sb.addTeam(scoreName(t));
        Formatting f = Formatting.byName(t.color);
        st.setColor(f != null && f.isColor() ? f : Formatting.WHITE);
        st.setNameTagVisibilityRule(t.nameTag ? AbstractTeam.VisibilityRule.ALWAYS : AbstractTeam.VisibilityRule.NEVER);
        st.setFriendlyFireAllowed(t.friendlyFire);
        if (b != null) sb.addScoreHolderToTeam(b.getNameForScoreboard(), st);
    }

    /** Call after changing a team's settings so existing bots update immediately. */
    public void refreshTeam(Team t) {
        for (BotPlayer b : bots.values()) if (b.brain != null && t.id.equals(b.brain.teamId)) applyStyle(t, b);
        store.save();
    }

    public static boolean isColor(String name) { Formatting f = Formatting.byName(name); return f != null && f.isColor(); }

    /** Friendly fire switch for bot-vs-bot damage on the same team. */
    public boolean allowDamage(LivingEntity victim, DamageSource src) {
        if (victim instanceof BotPlayer v && src.getAttacker() instanceof BotPlayer a && v != a
                && v.brain != null && a.brain != null && v.brain.teamId != null && v.brain.teamId.equals(a.brain.teamId)) {
            Team t = store.team(v.brain.teamId);
            if (t != null && !t.friendlyFire) return false;
        }
        return true;
    }

    /**
     * Two-sided fight: spawns teams a and b facing each other (yawDeg = the spawner's yaw), `dist` blocks apart,
     * each side spread over `radius` blocks, each with its own saved kit.
     */
    public int fight(ServerWorld w, Vec3d center, float yawDeg, String a, String b, int count, double dist, double radius) {
        double yaw = Math.toRadians(yawDeg);
        Vec3d left = new Vec3d(Math.cos(yaw), 0, Math.sin(yaw));
        int n = massSpawn(w, center.subtract(left.multiply(dist / 2)), a, count, radius);
        n += massSpawn(w, center.add(left.multiply(dist / 2)), b, count, radius);
        return n;
    }

    // ------------------------------------------------------------------ training
    public void startTraining(ServerWorld w, Vec3d center, int pairs, double radius) {
        training = true; autoRespawn = true;
        store.teamOrCreate("train_a"); store.teamOrCreate("train_b");
        for (int i = 0; i < pairs; i++) {
            String a = "TrainA" + (i + 1), b = "TrainB" + (i + 1);
            Vec3d pa = center.add(rnd.nextDouble() * radius - radius / 2, 0, rnd.nextDouble() * radius - radius / 2);
            Vec3d pb = center.add(rnd.nextDouble() * radius - radius / 2, 0, rnd.nextDouble() * radius - radius / 2);
            spawn(w, a, pa, "train_a", false).brain.trainingPartner = b;
            spawn(w, b, pb, "train_b", false).brain.trainingPartner = a;
        }
    }

    public void stopTraining() {
        training = false;
        for (BotPlayer b : bots.values()) if (b.brain != null) b.brain.trainingPartner = null;
        pending.clear();
        for (String n : new ArrayList<>(bots.keySet())) if (n.startsWith("TrainA") || n.startsWith("TrainB") || n.startsWith("Spar_")) remove(n);
        store.save();
    }

    /** /stablebot train <bot>: spawns a sparring partner of similar skill next to the bot. */
    public boolean trainBot(String name) {
        BotPlayer b = get(name);
        if (b == null || b.brain == null) return false;
        name = b.getName().getString();
        training = true; autoRespawn = true;
        String pn = ("Spar_" + name); if (pn.length() > 16) pn = pn.substring(0, 16);
        String pteam = "spar_" + name.toLowerCase();
        store.teamOrCreate(pteam);
        BotPlayer p = spawn(b.world(), pn, b.getPos().add(10, 0, 0), pteam, false);
        p.brain.trainingPartner = name; b.brain.trainingPartner = pn;
        p.brain.profile.skill = b.brain.profile.skill;
        p.brain.profile.level = b.brain.profile.level;
        return true;
    }

    public void heal(BotPlayer b) {
        b.setHealth(b.getMaxHealth());
        b.getHungerManager().setFoodLevel(20);
        b.getHungerManager().setSaturationLevel(5f);
        b.extinguish();
    }

    /** @return bots named `name`, or all bots for "all"; empty if none */
    public List<BotPlayer> select(String name) {
        if (name.equalsIgnoreCase("all")) return new ArrayList<>(bots.values());
        BotPlayer b = get(name);
        return b == null ? List.of() : List.of(b);
    }

    public boolean equip(BotPlayer b, String kitName) {
        var k = store.kitStore.get(kitName);
        if (k == null) return false;
        k.applyTo(b, server.getRegistryManager());
        LootIntel.organise(b);
        return true;
    }

    // ------------------------------------------------------------------ queries used by brains
    public List<LivingEntity> enemiesOf(BotBrain me, double range) {
        List<LivingEntity> out = new ArrayList<>();
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            if (p == me.bot || !p.isAlive() || p.isSpectator() || p.isCreative()) continue;
            if (me.followName != null && me.followName.equalsIgnoreCase(p.getName().getString())) continue;   // never attack who we follow/defend
            if (!(p instanceof BotPlayer) && store.settings.allowlistIsFriendly
                    && store.lists.allow.contains(p.getName().getString().toLowerCase())) continue;   // allow-listed players are friends
            if (p.getEntityWorld() != me.bot.getEntityWorld() || me.bot.distanceTo(p) > range) continue;
            if (p instanceof BotPlayer ob && ob.brain != null) {
                if (Objects.equals(me.teamId, ob.brain.teamId)) continue;      // allies (or both teamless)
            } else if (me.trainingPartner != null) continue;                    // trainees ignore humans
            out.add(p);
        }
        return out;
    }

    public List<BotPlayer> teammates(BotBrain me) {
        List<BotPlayer> out = new ArrayList<>();
        if (me.teamId == null) return out;
        for (BotPlayer b : bots.values())
            if (b != me.bot && b.isAlive() && b.brain != null && me.teamId.equals(b.brain.teamId)
                    && b.getEntityWorld() == me.bot.getEntityWorld()) out.add(b);
        return out;
    }

    /** How many teammates of `self` are actively fighting `e`. */
    public int attackersOn(LivingEntity e, BotBrain self) {
        int n = 0;
        for (BotPlayer b : teammates(self)) {
            if (b.brain.target == e && b.brain.engaged && b.distanceTo(e) < 12) n++;
        }
        return n;
    }

    public LivingEntity focusOf(String teamId) {
        UUID id = teamId == null ? null : focus.get(teamId);
        if (id == null) return null;
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) if (p.getUuid().equals(id) && p.isAlive()) return p;
        return null;
    }

    /** Commander picks the weakest enemy in range as the team's focus and calls it out. */
    public void commanderOrder(BotBrain cmd) {
        LivingEntity weakest = null;
        for (LivingEntity e : enemiesOf(cmd, 40)) if (weakest == null || e.getHealth() < weakest.getHealth()) weakest = e;
        if (weakest == null) { focus.remove(cmd.teamId); return; }
        focus.put(cmd.teamId, weakest.getUuid());
        cmd.sayTeam(PhraseBank.Category.TEAM_CALL, weakest.getName().getString());
    }


    // ------------------------------------------------------------------ free for all
    private final Set<String> ffaAlive = new LinkedHashSet<>(), ffaAll = new HashSet<>();

    public boolean ffaActive() { return !ffaAlive.isEmpty(); }
    public Set<String> ffaAlive() { return ffaAlive; }

    private void announce(String msg) { server.getPlayerManager().broadcast(Text.literal("[FFA] " + msg), false); }

    /**
     * Every bot gets its own one-man "team" id, so everyone is everyone's enemy (and nobody trades or chats as allies).
     * Eliminated bots are not respawned. Last bot standing wins. Real players in range are targets too.
     */
    public int startFfa(ServerWorld w, Vec3d center, int count, String kitName) {
        stopFfa();
        double radius = Math.max(10, Math.min(24, 6 + count * 1.2));
        for (int i = 0; i < count; i++) {
            double a = (Math.PI * 2 * i / count) + rnd.nextDouble() * 0.3;
            Vec3d pos = new Vec3d(center.x + Math.cos(a) * radius, center.y, center.z + Math.sin(a) * radius);
            String n = randomName();
            BotPlayer b = spawn(w, n, pos, "ffa_" + n.toLowerCase(), false);
            if (kitName != null) equip(b, kitName);
            b.brain.profile.aggressive = true;
            ffaAlive.add(n); ffaAll.add(n);
        }
        announce(count + " bots, free for all. Last one standing wins!");
        return count;
    }

    public void stopFfa() {
        for (String n : new ArrayList<>(ffaAll)) remove(n);
        ffaAll.clear(); ffaAlive.clear();
    }

    private void ffaDeath(LivingEntity victim, DamageSource src) {
        if (!(victim instanceof BotPlayer v)) return;
        String n = v.getName().getString();
        if (!ffaAlive.remove(n)) return;
        Entity k = src.getAttacker();
        announce(n + " was eliminated" + (k != null && k != victim ? " by " + k.getName().getString() : "") + " (" + ffaAlive.size() + " left)");
        if (ffaAlive.size() == 1) announce(ffaAlive.iterator().next() + " wins the free for all!");
        else if (ffaAlive.isEmpty()) announce("Nobody survived.");
    }

    // ------------------------------------------------------------------ events from Fabric
    public void onDamage(LivingEntity victim, DamageSource src, float amount) {
        if (src.getAttacker() instanceof BotPlayer b && b.brain != null && b != victim) b.brain.onDealt(victim, amount);
        if (victim instanceof BotPlayer v && v.brain != null) v.brain.onTaken(src, amount);
    }

    public void onDeath(LivingEntity victim, DamageSource src) {
        if (victim instanceof BotPlayer v && v.brain != null) v.brain.onDeath(src);
        ffaDeath(victim, src);
        Entity killer = src.getAttacker();
        if (killer instanceof BotPlayer k && k.brain != null && killer != victim) k.brain.onKill(victim);
        // spectators learn who won
        if (killer instanceof LivingEntity) {
            for (BotPlayer b : bots.values()) {
                if (b == killer || b == victim || !b.isAlive() || b.brain == null || b.brain.engaged) continue;
                if (b.squaredDistanceTo(victim) < 24 * 24 && b.canSee(killer)) b.brain.profile.opp(killer.getName().getString()).observedKills++;
            }
        }
    }

    // ------------------------------------------------------------------ server tick
    public void tick() {
        ticks++;
        for (BotPlayer b : new ArrayList<>(bots.values())) {
            String n = b.getName().getString();
            if (!b.dead) continue;
            int at = deathAt.computeIfAbsent(n, k -> ticks);
            if (ticks - at < 40) continue;                                   // leave time for the loot to be picked up
            BotBrain br = b.brain;
            Pending p = new Pending(n, b.world(), b.getPos(), br.teamId, br.commander, br.trainingPartner, ticks + 40, br.followName, br.defendMode);
            remove(n);
            if (autoRespawn && !ffaAll.contains(n)) pending.add(p);                  // FFA eliminations are final
        }
        Iterator<Pending> it = pending.iterator();
        while (it.hasNext()) {
            Pending p = it.next();
            if (ticks < p.at()) continue;
            it.remove();
            BotPlayer nb = spawn(p.world(), p.name(), p.pos(), p.team(), p.cmd());
            nb.brain.trainingPartner = p.partner();
            nb.brain.followName = p.follow(); nb.brain.defendMode = p.defend();
        }
        for (Task t : new ArrayList<>(tasks)) if (ticks >= t.at()) { tasks.remove(t); try { t.run().run(); } catch (Throwable e) { e.printStackTrace(); } }
        chat.tick();
        if (ticks % 6000 == 0) { pruneProfiles(); store.save(); }
    }

    public void shutdown() { pruneProfiles(); store.save(); removeAll(); }
}
