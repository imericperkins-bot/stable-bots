package com.stablebots.bot;

import com.stablebots.ai.*;
import com.stablebots.ai.CombatIQ.Action;
import com.stablebots.chat.PhraseBank.Category;
import com.stablebots.data.BotProfile;
import com.stablebots.data.OpponentRecord;
import com.stablebots.team.Team;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import com.stablebots.data.Settings;
import com.stablebots.ai.FightStyle;
import com.stablebots.ai.Trait;
import net.minecraft.server.network.ServerPlayerEntity;
import com.stablebots.trade.TradeAgent;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.vehicle.TntMinecartEntity;
import net.minecraft.util.math.BlockPos;

import java.util.*;

/** The mind of one bot. Ticked every game tick by BotPlayer. */
public class BotBrain {
    final BotPlayer bot;
    final BotManager mgr;
    public final BotProfile profile;
    public String teamId;
    public boolean commander;
    public String trainingPartner;
    public final TradeAgent trade;

    public LivingEntity target;
    public boolean engaged, waiting;
    public String followName;            // /stablebot follow|defend
    public boolean defendMode;
    private int lastAttackedAge = -9999, nearCount, nearAt = -99;
    private LivingEntity lastAttacker;

    private final Random rnd = new Random();
    private final ComboTracker combo = new ComboTracker();
    private final MistakeEngine mistakes = new MistakeEngine();

    private int age, strafeDir = 1, strafeUntil, repoUntil, anchorTicks, chargeTicks, critWait,
            blockUntil, eatingUntil, healCooldown, lastSwitch, lastTalk, lastHurt, lastSay = -999, spawnAge;
    private Vec3d repoGoal, anchor, lootGoal, prevTargetPos;
    private double dealt, taken;
    private int swings, hits;
    private boolean inFight;
    private WeaponClass lastWeapon = WeaponClass.SWORD;
    private float lastYawIdle;
    private int maceState, maceTimer, maceCooldown, webCooldown, cartCooldown, cartFleeUntil;
    private final Deque<String> recent = new ArrayDeque<>();   // last phrases used, never repeated back to back

    BotBrain(BotPlayer bot, BotManager mgr, BotProfile profile) { this.bot = bot; this.mgr = mgr; this.profile = profile; this.trade = new TradeAgent(bot, this, mgr); }

    private Team team() { return mgr.store.team(teamId); }
    public boolean allows(Technique t) { return tech(t); }
    private boolean tech(Technique t) { Team tm = team(); return tm == null || tm.allows(t); }
    private int knob(SkillKnob k) {
        Team tm = team();
        if (tm != null && tm.knobs.containsKey(k.name())) return tm.knobs.get(k.name());
        return mgr.store.settings.knob(k);
    }
    /** Trait as 0..1, including fighting-style bonus. */
    private double trait(Trait t) {
        return Math.max(0, Math.min(100, t.get(profile) + profile.fightStyle.bonus(t))) / 100.0;
    }
    private double tune(double skill, SkillKnob k) {
        double s = SkillKnob.apply(skill, knob(k));
        switch (k) {                                              // traits shift the matching skill by up to +/-0.4
            case REACTION -> s += (trait(Trait.REACTION) - 0.5) * 0.8;
            case AIM -> s += (trait(Trait.AIM) - 0.5) * 0.8;
            case WEB, CART, MACE -> { if (profile.fightStyle == FightStyle.TRICKSTER) s += 0.15; }
            default -> {}
        }
        return BotProfile.clamp(s);
    }
    private String name() { return bot.getName().getString(); }

    void onSpawn() { spawnAge = age; say(Category.SPAWN, "", "", true); }

    // ===================================================================== tick
    public void tick() {
        age++;
        bot.forwardSpeed = 0; bot.sidewaysSpeed = 0;
        if (critWait > 0) critWait--;
        trade.tick(age);
        if (age % Math.max(4, (int) (20 - 15 * trait(Trait.AWARENESS))) == 0) retarget();   // aware bots re-evaluate faster
        if (commander && tech(Technique.COORDINATE) && age % 100 == 0) mgr.commanderOrder(this);

        if (target == null || !target.isAlive()) {
            if (inFight) endFight(!target_alive());
            engaged = false; waiting = false; target = null;
            idle();
            return;
        }
        fight();
    }

    private boolean target_alive() { return target != null && target.isAlive(); }

    // ===================================================================== targeting
    private void retarget() {
        Team tm = team();
        List<LivingEntity> enemies = mgr.enemiesOf(this, 12 + trait(Trait.AGGRESSION) * 44);      // aggressive bots hunt from further away
        if (trainingPartner == null) enemies = filterEnemies(enemies);
        if (enemies.isEmpty()) { target = null; return; }
        LivingEntity old = target;
        if (trainingPartner != null) {
            for (LivingEntity e : enemies) if (e.getName().getString().equals(trainingPartner)) { target = e; return; }
        }
        LivingEntity focus = mgr.focusOf(teamId);
        LivingEntity best = null; double bestScore = 1e9; int bestAttackers = 0;
        for (LivingEntity e : enemies) {
            int attackers = tech(Technique.COORDINATE) ? mgr.attackersOn(e, this) : 0;
            double score = bot.distanceTo(e) + attackers * 8 + (e.getHealth() / e.getMaxHealth()) * 2;
            OpponentRecord o = profile.peek(e.getName().getString());
            if (o != null && o.rival()) score -= 4;                  // bots go looking for rivals
            if (e == focus) score -= 6;
            if (e == old) score -= 3;                                // stickiness, avoids target flicker
            ServerPlayerEntity prot = followed();
            if (defendMode && prot != null && (prot.getAttacker() == e || e.getAttacking() == prot)) score -= 15;   // protect the player first
            if (tech(Technique.COORDINATE) && tm != null) {          // peel for hurt teammates
                for (BotPlayer ally : mgr.teammates(this)) {
                    if (ally.getHealth() / ally.getMaxHealth() < 0.35 && ally.getAttacker() == e) score -= 4 + 10 * trait(Trait.AWARENESS);
                }
            }
            if (score < bestScore) { bestScore = score; best = e; bestAttackers = attackers; }
        }
        target = best;
        // limit gang-ups: if enough teammates are already on this target, wait for a turn
        int cap = tm == null ? 99 : tm.maxFocus + (best == focus ? 1 : 0);
        waiting = tech(Technique.COORDINATE) && tm != null && bestAttackers >= cap;
        if (best != old && best != null) {
            prevTargetPos = null;
            if (!inFight) { inFight = true; dealt = taken = 0; swings = hits = 0; }
            OpponentRecord o = profile.peek(best.getName().getString());
            String bn = best.getName().getString();
            if (o != null && o.rival()) say(Category.RIVAL, bn, o.lastLossHow, false);
            else if (!waiting) {
                if (!mgr.teammates(this).isEmpty() && rnd.nextDouble() < 0.3) say(Category.TEAM_CALL, bn, "", false);
                else if (rnd.nextDouble() < mgr.store.settings.fightStartChance) say(Category.FIGHT_START, bn, "", false);
            }
        }
    }

    // ===================================================================== follow / defend / passive
    public ServerPlayerEntity followed() {
        return followName == null ? null : bot.getServer().getPlayerManager().getPlayer(followName);
    }

    /** Passive bots only fight back; followers/defenders don't chase far from their player. */
    private List<LivingEntity> filterEnemies(List<LivingEntity> in) {
        ServerPlayerEntity prot = followed();
        List<LivingEntity> out = new ArrayList<>();
        for (LivingEntity e : in) {
            boolean attackedMe = e == lastAttacker && age - lastAttackedAge < 300;
            boolean attackedProt = defendMode && prot != null && (prot.getAttacker() == e || e.getAttacking() == prot);
            if (!profile.aggressive && !attackedMe && !attackedProt) continue;
            if (prot != null && e.distanceTo(prot) > 25 && !attackedMe) continue;      // leash
            out.add(e);
        }
        return out;
    }

    // ===================================================================== fight
    private void fight() {
        engaged = !waiting;
        String tn = target.getName().getString();
        OpponentRecord opp = profile.opp(tn);
        opp.lastSeen = age;
        WeaponClass tw = target instanceof PlayerEntity pl ? WeaponClass.of(pl.getMainHandStack()) : WeaponClass.FIST;
        if (age % 2 == 0) SpectatorLearning.sample(opp, target, bot, tw);

        double dist = bot.distanceTo(target);
        if (prevTargetPos != null && dist > 5 && !waiting
                && target.getPos().distanceTo(bot.getPos()) > prevTargetPos.distanceTo(bot.getPos()) + 0.05
                && rnd.nextDouble() < mgr.store.settings.chaseChance * 0.02) say(Category.CHASE, tn, "", false);
        WeaponClass mine = chooseWeapon(dist, opp);
        lastWeapon = mine.ranged() ? lastWeapon : mine;
        double skill = SkillModel.effective(profile, mine, team());
        double iqS = tune(skill, SkillKnob.IQ);
        mistakes.tick(rnd, iqS, tech(Technique.MISTAKES));

        double myHp = bot.getHealth() / bot.getMaxHealth();
        double theirHp = target.getHealth() / target.getMaxHealth();
        boolean comboed = combo.comboed(age) && age - lastHurt >= SkillModel.reactionTicks(tune(skill, SkillKnob.REACTION)) / 2;
        if (comboed && rnd.nextDouble() < 0.02) say(Category.COMBO, tn, "", false);

        if (anchor == null || bot.getPos().squaredDistanceTo(anchor) > 6.25) { anchor = bot.getPos(); anchorTicks = 0; } else anchorTicks++;
        boolean stale = anchorTicks > 70;

        if (bot.isBlocking() && age > blockUntil) bot.stopUsingItem();

        PlayerEntity tp = target instanceof PlayerEntity p ? p : null;
        boolean targetReady = tp != null && tp.getAttackCooldownProgress(0.5f) > 0.85 && dist < 4;
        if (age - nearAt >= 5) { nearCount = mgr.enemiesOf(this, 4 + 8 * trait(Trait.AWARENESS)).size(); nearAt = age; }   // awareness = how far it notices others
        int near = nearCount;
        boolean hasShield = bot.getOffHandStack().isOf(Items.SHIELD);

        Action a = CombatIQ.decide(new CombatIQ.Ctx(myHp, theirHp, dist, comboed, hasShield, targetReady, near, stale,
                iqS, waiting, tech(Technique.SHIELD), tech(Technique.HIT_AND_RUN), tech(Technique.COMBO_BREAK),
                tech(Technique.ARENA), trait(Trait.AGGRESSION), trait(Trait.DEFENSE)), rnd);
        if (repoUntil > age && a == Action.ATTACK) a = Action.REPOSITION;      // finish a started reposition
        if (cartFleeUntil > age && a != Action.CLUTCH) a = Action.RETREAT;     // get clear of our own TNT minecart
        Vec3d dir0 = horizontal(target.getPos().subtract(bot.getPos()));
        if (a != Action.WAIT) {
            if (maceTactic(dir0, dist, skill)) { prevTargetPos = target.getPos(); return; }
            if (a != Action.RETREAT) webTactic(dist, skill, target.getPos());
            cartTactic(dist, skill);
        }

        Vec3d dir = horizontal(target.getPos().subtract(bot.getPos()));
        boolean incoming = tp != null && tp.isUsingItem() && WeaponClass.of(tp.getActiveItem()).ranged() && dist > 4;
        if (incoming && a == Action.ATTACK && rnd.nextDouble() < 0.05 + trait(Trait.DEFENSE) * 0.3) {   // recognises a drawn bow and dodges
            aim(aimPoint(skill), skill);
            if (age >= strafeUntil || rnd.nextDouble() < 0.2) { strafeDir = -strafeDir; strafeUntil = age + 6 + rnd.nextInt(6); }
            move(left(dir).multiply(strafeDir), false);
            if (bot.isOnGround() && rnd.nextDouble() < 0.3) bot.jump();
            prevTargetPos = target.getPos();
            return;
        }
        switch (a) {
            case ATTACK -> doAttack(dir, dist, skill, mine, opp, myHp, theirHp);
            case DEFEND -> doDefend(dir, dist, skill);
            case RETREAT -> doFlee(dir, dist, skill);
            case REPOSITION -> doReposition(dir, dist, skill, comboed);
            case CLUTCH -> doClutch(dir, dist, skill, mine, opp, myHp, theirHp);
            case WAIT -> doWait(dir, dist, skill, mine);
        }
        prevTargetPos = target.getPos();
    }

    // ----------------------------------------------------------------- attack
    private void doAttack(Vec3d dir, double dist, double skill, WeaponClass mine, OpponentRecord opp, double myHp, double theirHp) {
        CounterPlan cp = counterPlan(opp);
        aim(aimPoint(skill), skill);
        if (mine.ranged()) { rangedAttack(mine, dist, skill); sidestep(dir, cp, skill, dist); return; }

        if (mistakes.is(MistakeEngine.Kind.FREEZE)) return;
        if (cp.zigzag && dist > 6) { strafeDir = (age / 8 % 2 == 0) ? 1 : -1; }
        if (dist > 3.2) {
            double lateral = (cp.zigzag || tech(Technique.STRAFE)) && dist < 9 ? 0.35 * strafeDir : 0;
            move(dir.add(left(dir).multiply(lateral)), true);
        } else if (tech(Technique.STRAFE)) {
            sidestep(dir, cp, skill, dist);
        } else if (dist > 2.4) move(dir, false);
        if (mistakes.is(MistakeEngine.Kind.RANDOM_JUMP) && bot.isOnGround()) bot.jump();
        tryAttack(skill, mine, dist);
    }

    private void sidestep(Vec3d dir, CounterPlan cp, double skill, double dist) {
        MovementStyle st = profile.style;
        if (age >= strafeUntil) {
            strafeDir = (cp.circleDir != 0 && rnd.nextDouble() < 0.7) ? cp.circleDir : (rnd.nextBoolean() ? 1 : -1);
            if (mistakes.is(MistakeEngine.Kind.WRONG_STRAFE)) strafeDir = -strafeDir;
            double ms0 = trait(Trait.MOVEMENT);
            strafeUntil = age + (int) ((st.minSwitch + rnd.nextInt(Math.max(1, st.maxSwitch - st.minSwitch))) * (1.4 - 0.7 * ms0));   // skilled = less predictable
        }
        double ms = trait(Trait.MOVEMENT);
        double fwd = (dist > 3.0 ? 0.6 : dist < 2.0 ? -0.6 : 0) * (0.5 + ms);
        fwd += (rnd.nextDouble() - 0.5) * (1 - ms) * 0.8;                      // sloppy spacing when movement skill is low
        if (rnd.nextDouble() < st.backpedal * 0.1 && dist < 2.6) fwd = -1;
        double side = st == MovementStyle.CIRCLER ? 1.0 : 0.8;
        move(dir.multiply(fwd).add(left(dir).multiply(strafeDir * side)), false);
        if (bot.isOnGround() && rnd.nextDouble() < st.jumpChance * (0.5 + ms)) bot.jump();
    }

    private void tryAttack(double skill, WeaponClass wc, double dist) {
        if (dist > 3.0 || bot.isBlocking()) return;
        float cd = bot.getAttackCooldownProgress(0.5f);
        double need = mistakes.is(MistakeEngine.Kind.EARLY_SWING) ? 0.5 : SkillModel.cooldownNeeded(skill);
        if (cd < need || yawError(aimPoint(skill)) > 25) return;
        boolean wantCrit = tech(Technique.CRITS) && skill > 0.45 && wc != WeaponClass.FIST && !bot.isTouchingWater();
        if (wantCrit) {
            if (bot.isOnGround() && critWait == 0) { bot.jump(); critWait = 12; return; }
            if (!bot.isOnGround() && bot.getVelocity().y > 0 && critWait > 0) return;   // wait until falling
        }
        bot.attack(target);
        bot.swingHand(Hand.MAIN_HAND);
        critWait = 0; swings++;
    }

    // ----------------------------------------------------------------- ranged
    private void rangedAttack(WeaponClass wc, double dist, double skill) {
        ItemStack held = bot.getMainHandStack();
        if (!bot.isUsingItem()) {
            if (dist > 5 && dist < 40 && rnd.nextDouble() < 0.4 + 0.5 * skill) {
                bot.interactionManager.interactItem(bot, bot.world(), held, Hand.MAIN_HAND);
                chargeTicks = 0;
            }
        } else if (bot.getActiveItem() == held || bot.getActiveItem().isOf(held.getItem())) {
            chargeTicks++;
            if (chargeTicks >= wc.chargeTicks() + SkillModel.reactionTicks(tune(skill, SkillKnob.REACTION)) && yawError(aimPoint(skill)) < 8) {
                bot.stopUsingItem(); chargeTicks = 0;
            }
        }
    }

    // ----------------------------------------------------------------- defend / flee / reposition / clutch / wait
    private void doDefend(Vec3d dir, double dist, double skill) {
        aim(aimPoint(skill), skill);
        if (!bot.isUsingItem()) {
            bot.interactionManager.interactItem(bot, bot.world(), bot.getOffHandStack(), Hand.OFF_HAND);
            blockUntil = age + 8 + rnd.nextInt(8);
        }
        move(dir.multiply(-0.4).add(left(dir).multiply(strafeDir * 0.5)), false);
    }

    private void doFlee(Vec3d dir, double dist, double skill) {
        refreshGoal(ArenaScanner.Mode.COVER);
        Vec3d away = horizontal(bot.getPos().subtract(target.getPos()));
        Vec3d go = repoGoal != null ? horizontal(repoGoal.subtract(bot.getPos())).normalize().add(away.normalize().multiply(0.5)) : away;
        aim(dist > 4 && repoGoal != null ? repoGoal.add(0, 1.6, 0) : aimPoint(skill), skill);
        webTactic(dist, skill, bot.getPos().add(horizontal(target.getPos().subtract(bot.getPos())).normalize().multiply(1.6)));
        move(go, true);
    }

    private void doReposition(Vec3d dir, double dist, double skill, boolean comboed) {
        if (repoUntil <= age) {
            refreshGoal(rnd.nextDouble() < 0.4 ? ArenaScanner.Mode.HIGH_GROUND : rnd.nextDouble() < 0.7 ? ArenaScanner.Mode.FLANK : ArenaScanner.Mode.COVER);
            repoUntil = age + 25 + rnd.nextInt(20);
            anchor = null; anchorTicks = 0;
            if (comboed) { strafeDir = -strafeDir; combo.clear(); }
        }
        aim(aimPoint(skill), skill);
        if (repoGoal != null) move(horizontal(repoGoal.subtract(bot.getPos())), true);
        if (bot.isOnGround() && (comboed || rnd.nextDouble() < 0.08)) bot.jump();    // jump-reset out of combos
        if (repoGoal == null || bot.getPos().distanceTo(repoGoal) < 1.2) repoUntil = 0;
        tryAttack(skill, lastWeapon, dist);                                           // still hit if they follow
    }

    private void doClutch(Vec3d dir, double dist, double skill, WeaponClass mine, OpponentRecord opp, double myHp, double theirHp) {
        say(Category.LOW_HP, target.getName().getString(), "", false);
        double cs = tune(skill, SkillKnob.CLUTCH);                     // 0 = panics, 1 = ice cold
        boolean canHeal = tech(Technique.HEAL) && findHeal() >= 0;
        if (canHeal) {
            if (age < eatingUntil) { aim(aimPoint(skill), skill); move(left(dir).multiply(strafeDir * 0.3), false); return; }
            if (dist > 4.5) {
                if (rnd.nextDouble() < 0.3 + 0.7 * cs) eat();
                else move(left(dir).multiply(strafeDir), false);       // panic: wastes the window
                return;
            }
            doFlee(dir, dist, skill);
            return;
        }
        if (theirHp <= myHp + 0.05 + 0.2 * cs || (dist < 2.5 && rnd.nextDouble() < 0.2 + 0.4 * cs)) {   // commit when it's winnable
            doAttack(dir, dist, skill, mine, opp, myHp, theirHp);
        } else doFlee(dir, dist, skill);
    }

    private void doWait(Vec3d dir, double dist, double skill, WeaponClass mine) {
        aim(aimPoint(skill), skill);
        if (mine.ranged()) rangedAttack(mine, dist, skill);
        double fwd = dist < 6.5 ? -0.8 : dist > 9.5 ? 0.8 : 0;
        if (age >= strafeUntil) { strafeDir = rnd.nextBoolean() ? 1 : -1; strafeUntil = age + 30 + rnd.nextInt(30); }
        move(dir.multiply(fwd).add(left(dir).multiply(strafeDir * 0.6)), false);
    }

    private void refreshGoal(ArenaScanner.Mode m) {
        if (repoGoal == null || age % 20 == 0 || bot.getPos().distanceTo(repoGoal) < 1.2) {
            repoGoal = ArenaScanner.pick(bot.world(), bot.getPos(), target.getPos(), m, rnd);
        }
    }

    // ----------------------------------------------------------------- idle: loot, spectate, regroup
    private void idle() {
        Vec3d tg = trade.goal();
        if (tg != null) {                                                   // collecting an item someone is handing over
            aim(tg.add(0, 1.4, 0), 0.5);
            if (bot.getPos().distanceTo(tg) > 1.6) move(horizontal(tg.subtract(bot.getPos())), false);
            return;
        }
        if (tech(Technique.LOOT)) {
            if (age % 40 == 0) LootIntel.organise(bot);
            if (age % 10 == 0) lootGoal = LootIntel.findLoot(bot, 10);
        } else lootGoal = null;
        if (tech(Technique.SPECTATE) && age % 10 == 0) SpectatorLearning.tick(bot, profile);

        ServerPlayerEntity fp = followed();
        if (fp != null && fp.isAlive() && fp.getEntityWorld() == bot.getEntityWorld()) {
            double d = bot.distanceTo(fp);
            if (d > (defendMode ? 5 : 4)) {
                aim(fp.getPos().add(0, 1.4, 0), 0.6);
                move(horizontal(fp.getPos().subtract(bot.getPos())), d > 10);
                return;
            }
        }
        if (lootGoal != null && bot.getPos().distanceTo(lootGoal) > 0.8) {
            aim(lootGoal.add(0, 0.5, 0), 0.5);
            move(horizontal(lootGoal.subtract(bot.getPos())), false);
            return;
        }
        Team tm = team();
        if (tm != null && tech(Technique.COORDINATE)) {                              // regroup
            BotPlayer far = null; double best = 10;
            for (BotPlayer a : mgr.teammates(this)) { double d = bot.distanceTo(a); if (d > best) { best = d; far = a; } }
            if (far != null) { move(horizontal(far.getPos().subtract(bot.getPos())), false); return; }
        }
        if (age % 80 == 0) lastYawIdle = (rnd.nextFloat() - 0.5f) * 80f;            // look around naturally
        bot.setYaw(bot.getYaw() + lastYawIdle * 0.05f); bot.setHeadYaw(bot.getYaw());
    }

    // ===================================================================== tactics: mace, webs, carts
    // NOTE: these use direct world/entity calls (version-sensitive: setBlockState, EntityType.spawn, onActivatorRail).

    private int findItem(net.minecraft.item.Item item) {
        PlayerInventory inv = bot.getInventory();
        for (int i = 0; i < 36; i++) if (inv.getStack(i).isOf(item)) return i;
        return -1;
    }

    private int toHotbar(int slot, int into) {
        if (slot < 9) return slot;
        PlayerInventory inv = bot.getInventory();
        ItemStack a = inv.getStack(into); inv.setStack(into, inv.getStack(slot)); inv.setStack(slot, a);
        return into;
    }

    /** Wind-charge launch, then mace smash while falling. @return true if the tactic owns this tick. */
    private boolean maceTactic(Vec3d dir, double dist, double skill) {
        if (!tech(Technique.MACE_SMASH)) return false;
        PlayerInventory inv = bot.getInventory();
        double ms = tune(skill, SkillKnob.MACE);
        if (maceState == 0) {
            int mace = findItem(Items.MACE), wind = findItem(Items.WIND_CHARGE);
            if (mace < 0 || wind < 0 || age < maceCooldown || dist > 8 || dist < 2.5 || !bot.isOnGround()) return false;
            if (rnd.nextDouble() > 0.02 + 0.06 * ms) return false;
            int ws = toHotbar(wind, 5);
            if (bot.isUsingItem()) bot.stopUsingItem();
            inv.setSelectedSlot(ws);
            bot.setPitch(90f);                                                   // throw at our own feet
            bot.interactionManager.interactItem(bot, bot.world(), inv.getStack(ws), Hand.MAIN_HAND);
            maceState = 1; maceTimer = 0; maceCooldown = age + 160; lastSwitch = age;
            return true;
        }
        maceTimer++;
        if (maceState == 1) {
            if (maceTimer >= 3) { int mace = findItem(Items.MACE); if (mace < 0) { maceState = 0; return false; } inv.setSelectedSlot(toHotbar(mace, 6)); maceState = 2; }
            return true;
        }
        aim(aimPoint(skill), skill);
        move(dir, false);                                                        // air-steer toward the target
        if (bot.getVelocity().y < 0 && dist <= 3.2 && bot.fallDistance > 1.5 && yawError(aimPoint(skill)) < 20) {
            bot.attack(target); bot.swingHand(Hand.MAIN_HAND); maceState = 0; return true;
        }
        if (maceTimer > 70 || (bot.isOnGround() && maceTimer > 10)) maceState = 0;
        return true;
    }

    /** Places a cobweb at `spot` (target's feet when attacking, in their path when fleeing). Accuracy scales with the web slider. */
    private void webTactic(double dist, double skill, Vec3d spot) {
        if (!tech(Technique.WEBS) || age < webCooldown || dist < 2.5 || dist > 7) return;
        int ws = findItem(Items.COBWEB);
        if (ws < 0) return;
        double s = tune(skill, SkillKnob.WEB);
        if (rnd.nextDouble() > 0.004 + 0.012 * s) return;
        BlockPos tp = BlockPos.ofFloored(spot);
        if (rnd.nextDouble() > 0.35 + 0.6 * s) tp = tp.add(rnd.nextInt(3) - 1, 0, rnd.nextInt(3) - 1);   // sloppy placement
        var w = bot.world();
        if (!w.getBlockState(tp).isAir()) return;
        w.setBlockState(tp, Blocks.COBWEB.getDefaultState());
        bot.swingHand(Hand.MAIN_HAND);
        bot.getInventory().getStack(ws).decrement(1);
        webCooldown = age + 100;
        final BlockPos at = tp;
        mgr.schedule(160, () -> { if (w.getBlockState(at).isOf(Blocks.COBWEB)) w.setBlockState(at, Blocks.AIR.getDefaultState()); });
    }

    /** Drops a primed TNT minecart near (or ahead of) the target, then backs off. */
    private void cartTactic(double dist, double skill) {
        if (!tech(Technique.CARTS) || age < cartCooldown || dist < 5 || dist > 14) return;
        int cs = findItem(Items.TNT_MINECART);
        if (cs < 0) return;
        double c = tune(skill, SkillKnob.CART);
        if (rnd.nextDouble() > 0.002 + 0.008 * c) return;
        Vec3d spot = target.getPos().add(SpectatorLearning.vel(target).multiply(8 * c));       // lead a moving target
        double sloppy = (1 - c) * 3;
        spot = spot.add((rnd.nextDouble() - 0.5) * 2 * sloppy, 0, (rnd.nextDouble() - 0.5) * 2 * sloppy);
        var w = bot.world();
        TntMinecartEntity cart = EntityType.TNT_MINECART.spawn(w, BlockPos.ofFloored(spot), SpawnReason.TRIGGERED);
        if (cart == null) return;
        cart.onActivatorRail(cart.getBlockX(), cart.getBlockY(), cart.getBlockZ(), true);     // primes the fuse
        bot.swingHand(Hand.MAIN_HAND);
        bot.getInventory().getStack(cs).decrement(1);
        cartCooldown = age + 400; cartFleeUntil = age + 60;
    }

    // ===================================================================== helpers
    private CounterPlan counterPlan(OpponentRecord o) {
        CounterPlan c = new CounterPlan();
        if (!tech(Technique.COUNTER) || o.samples < 20) return c;
        if (o.leftRatio() > 0.62) c.circleDir = 1; else if (o.leftRatio() < 0.38) c.circleDir = -1;
        c.zigzag = o.rangedRatio() > 0.3 || o.lastLossWeapon == WeaponClass.BOW;
        c.chase = o.retreatRatio() > 0.35;
        return c;
    }
    private static class CounterPlan { int circleDir; boolean zigzag, chase; }

    private WeaponClass chooseWeapon(double dist, OpponentRecord opp) {
        PlayerInventory inv = bot.getInventory();
        WeaponClass cur = WeaponClass.of(bot.getMainHandStack());
        if (age < eatingUntil || bot.isBlocking()) return cur;
        int bestSlot = -1; double best = -1; WeaponClass bestC = cur;
        for (int i = 0; i < 9; i++) {
            ItemStack s = inv.getStack(i);
            WeaponClass c = WeaponClass.of(s);
            if (c == WeaponClass.FIST) continue;
            double sc;
            if (c.ranged()) {
                if (!tech(Technique.RANGED) || dist < 7 || (c == WeaponClass.BOW && !hasArrows())) continue;
                sc = 1.0 + profile.mastery(c) + (dist > 12 ? 1 : 0) + (profile.fightStyle == FightStyle.KITER ? 0.6 : 0);
            } else {
                if (dist > 8) sc = 0.2;
                else sc = profile.mastery(c) + 0.1 * WeaponClass.tier(net.minecraft.registry.Registries.ITEM.getId(s.getItem()).getPath())
                        + (c == WeaponClass.AXE && opp.shieldRatio() > 0.4 ? 0.6 : 0) + (c == WeaponClass.MACE ? 0.15 : 0);
            }
            if (sc > best) { best = sc; bestSlot = i; bestC = c; }
        }
        if (bestSlot >= 0 && bestSlot != inv.getSelectedSlot() && age - lastSwitch > 20) {
            if (bot.isUsingItem()) bot.stopUsingItem();
            inv.setSelectedSlot(bestSlot); lastSwitch = age; return bestC;   // switching resets cooldown, so it's rate-limited
        }
        return cur;
    }

    private boolean hasArrows() {
        PlayerInventory inv = bot.getInventory();
        for (int i = 0; i < 36; i++) if (inv.getStack(i).isOf(Items.ARROW)) return true;
        return false;
    }

    private int findHeal() {
        PlayerInventory inv = bot.getInventory();
        for (int i = 0; i < 36; i++) {
            ItemStack s = inv.getStack(i);
            if (s.isOf(Items.ENCHANTED_GOLDEN_APPLE) || s.isOf(Items.GOLDEN_APPLE)) return i;
        }
        return -1;
    }

    private void eat() {
        if (age < healCooldown) return;
        int slot = findHeal();
        if (slot < 0) return;
        PlayerInventory inv = bot.getInventory();
        if (slot >= 9) { ItemStack a = inv.getStack(3); inv.setStack(3, inv.getStack(slot)); inv.setStack(slot, a); slot = 3; }
        if (bot.isUsingItem()) bot.stopUsingItem();
        inv.setSelectedSlot(slot);
        bot.interactionManager.interactItem(bot, bot.world(), inv.getStack(slot), Hand.MAIN_HAND);
        eatingUntil = age + 34; healCooldown = age + 60; lastSwitch = age - 100;
    }

    private Vec3d aimPoint(double skill) {
        Vec3d p = target.getPos().add(0, target.getHeight() * 0.6, 0);
        Vec3d v = prevTargetPos == null ? Vec3d.ZERO : target.getPos().subtract(prevTargetPos);
        double dist = bot.distanceTo(target);
        WeaponClass wc = WeaponClass.of(bot.getMainHandStack());
        if (wc.ranged()) {
            p = p.add(v.multiply(dist / 2.5 * (0.5 + skill * 0.5)));                 // lead the shot
            p = p.add(0, 0.005 * dist * dist, 0);                                     // arrow drop
        } else p = p.add(v.multiply(skill > 0.5 ? 1.0 : 0));
        return p;
    }

    private void aim(Vec3d point, double skill) {
        Vec3d eye = bot.getEyePos();
        double dx = point.x - eye.x, dy = point.y - eye.y, dz = point.z - eye.z, h = Math.hypot(dx, dz);
        float ty = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90f), tp = (float) -Math.toDegrees(Math.atan2(dy, h));
        if (mistakes.is(MistakeEngine.Kind.MISAIM)) { ty += (float) mistakes.yawOff; tp += (float) mistakes.pitchOff; }
        double err = SkillModel.aimErrorDeg(tune(skill, SkillKnob.AIM));
        ty += (float) (rnd.nextGaussian() * err * 0.5); tp += (float) (rnd.nextGaussian() * err * 0.3);
        float max = (float) SkillModel.turnSpeed(tune(skill, SkillKnob.REACTION));
        float dyaw = MathHelper.clamp(MathHelper.wrapDegrees(ty - bot.getYaw()), -max, max);
        float dp = MathHelper.clamp(tp - bot.getPitch(), -max * 0.6f, max * 0.6f);
        bot.setYaw(bot.getYaw() + dyaw);
        bot.setPitch(MathHelper.clamp(bot.getPitch() + dp, -89f, 89f));
        bot.setHeadYaw(bot.getYaw());
        bot.setBodyYaw(bot.getYaw());
    }

    private double yawError(Vec3d point) {
        Vec3d eye = bot.getEyePos();
        float ty = (float) (Math.toDegrees(Math.atan2(point.z - eye.z, point.x - eye.x)) - 90f);
        return Math.abs(MathHelper.wrapDegrees(ty - bot.getYaw()));
    }

    /** Convert a world-space direction into forward/sideways input, with edge & lava safety. */
    private void move(Vec3d worldDir, boolean sprint) {
        Vec3d d = horizontal(worldDir);
        if (d.lengthSquared() < 1e-6) return;
        if (!ArenaScanner.safeStep(bot.world(), bot.getPos(), d)) return;
        Vec3d n = d.normalize();
        double yaw = Math.toRadians(bot.getYaw());
        double fx = -Math.sin(yaw), fz = Math.cos(yaw), lx = Math.cos(yaw), lz = Math.sin(yaw);
        double mag = Math.min(1.0, d.length());
        bot.forwardSpeed = (float) ((n.x * fx + n.z * fz) * mag);
        bot.sidewaysSpeed = (float) ((n.x * lx + n.z * lz) * mag);
        bot.setSprinting(sprint && bot.forwardSpeed > 0.3 && !bot.isUsingItem());
        if (bot.horizontalCollision && bot.isOnGround()) bot.jump();
    }

    private static Vec3d horizontal(Vec3d v) { return new Vec3d(v.x, 0, v.z); }
    private static Vec3d left(Vec3d dir) { Vec3d n = dir.lengthSquared() < 1e-6 ? new Vec3d(0, 0, 1) : dir.normalize(); return new Vec3d(n.z, 0, -n.x); }

    // ===================================================================== events (called by BotManager)
    public void onDealt(LivingEntity victim, float amt) { dealt += amt; hits++; }

    public void onTaken(DamageSource src, float amt) {
        taken += amt; combo.hit(age); lastHurt = age;
        if (src.getAttacker() instanceof LivingEntity al && al != bot) { lastAttacker = al; lastAttackedAge = age; }
        Entity a = src.getAttacker();
        if (a instanceof LivingEntity le && a != bot && (target == null || !target.isAlive())) { target = le; if (!inFight) { inFight = true; dealt = taken = 0; } }
    }

    public void onKill(LivingEntity victim) {
        String vn = victim.getName().getString();
        OpponentRecord o = profile.opp(vn);
        boolean revenge = o.botLosses > 0 && o.botLosses > o.botWins;
        profile.kills++; profile.wins++; profile.streak++; profile.bestStreak = Math.max(profile.bestStreak, profile.streak);
        o.botWins++;
        double myHp = bot.getHealth() / bot.getMaxHealth();
        if (profile.kills == 1) profile.award("First Blood");
        if (profile.wins >= 10) profile.award("Veteran (10 wins)");
        if (profile.wins >= 100) profile.award("Centurion (100 wins)");
        if (profile.streak >= 3) profile.award("Hat Trick");
        if (profile.streak >= 10) profile.award("Unstoppable");
        if (myHp < 0.2) profile.award("Clutch King");
        if (taken == 0) profile.award("Untouchable");
        if (revenge) profile.award("Revenge");
        if (o.rival() && o.botWins >= 3) profile.award("Rival Slayer: " + vn);
        say(revenge ? Category.REVENGE : Category.WIN, vn, o.lastLossHow, true);
        if (profile.streak >= 3 && profile.streak % 3 == 0) say(Category.STREAK, vn, "", false);
        endFight(true);
        mgr.store.save();
    }

    public void onDeath(DamageSource src) {
        profile.deaths++; profile.losses++; profile.streak = 0;
        Entity k = src.getAttacker();
        String kn = k instanceof LivingEntity ? k.getName().getString() : "";
        String how = describe(src, combo.comboed(age));
        if (k instanceof LivingEntity le && k != bot) {
            OpponentRecord o = profile.opp(kn);
            o.botLosses++; o.lastLossHow = how;
            o.lastLossWeapon = le instanceof PlayerEntity p ? WeaponClass.of(p.getMainHandStack()) : WeaponClass.FIST;
            if (o.rival()) profile.award("Has a Rival: " + kn);
        }
        endFight(false);
        say(rnd.nextBoolean() ? Category.LOSE : Category.DEATH, kn, how, true);
        mgr.store.save();
    }

    private void endFight(boolean won) {
        if (!inFight) return;
        inFight = false;
        SkillModel.endFight(profile, lastWeapon, won, dealt, taken, mgr.training ? 2.0 : 1.0);
        profile.fights++;
        dealt = taken = 0; combo.clear();
    }

    private String describe(DamageSource src, boolean comboed) {
        if (src.getSource() instanceof ProjectileEntity) return "shooting me from range";
        Entity a = src.getAttacker();
        WeaponClass w = a instanceof LivingEntity le ? WeaponClass.of(le.getMainHandStack()) : WeaponClass.FIST;
        String base = switch (w) { case SWORD -> "a sword"; case AXE -> "an axe"; case MACE -> "a mace";
            case TRIDENT -> "a trident"; case BOW -> "a bow"; case FIST -> "bare hands"; };
        return (comboed ? "comboing me with " : "hitting me with ") + base;
    }

    // ===================================================================== chat
    /** Event lines (fight start, win, chase...). Gated by team talk level, cooldown and settings. */
    private void say(Category c, String player, String how, boolean important) {
        Settings st = mgr.store.settings;
        boolean teamCat = c == Category.TEAM_CALL || c == Category.TEAM_HELP;
        if (!st.chatEnabled || (!st.fightTalk && !teamCat)) return;
        if (!tech(teamCat ? Technique.COORDINATE : Technique.TRASH_TALK)) return;
        Team tm = team();
        double talk = Math.min(1.0, (tm == null ? 0.5 : tm.talk) * knob(SkillKnob.CHATTY) / 50.0);
        if (talk <= 0 || rnd.nextDouble() > talk) return;
        if (!important && age - lastSay < (int) (100 / Math.max(0.1, talk))) return;
        emit(c, player, how, teamCat);
    }

    /** Conversation lines (greetings, answers, small talk). Used by ChatDirector; only needs chat on and talk > 0. */
    public void speak(Category c, String player, String how, boolean force) {
        if (!mgr.store.settings.chatEnabled || !tech(Technique.TRASH_TALK)) return;
        Team tm = team();
        if (tm != null && tm.talk <= 0) return;
        double ch = knob(SkillKnob.CHATTY) / 50.0;
        if (ch <= 0 || (ch < 1 && rnd.nextDouble() > ch)) return;
        if (!force && age - lastSay < 100) return;
        emit(c, player, how, false);
    }

    /** Chat line with extra placeholders ({item}, {give}, {qty}...). Used by trading. Respects chat switch and team talk > 0. */
    public void speakWith(Category c, Map<String, String> extra) {
        if (!mgr.store.settings.chatEnabled || !tech(Technique.TRASH_TALK)) return;
        Team tm = team();
        if (tm != null && tm.talk <= 0) return;
        emit(c, extra.getOrDefault("player", ""), "", false, extra);
    }

    private void emit(Category c, String player, String how, boolean teamCat) { emit(c, player, how, teamCat, Map.of()); }

    private void emit(Category c, String player, String how, boolean teamCat, Map<String, String> extra) {
        Map<String, String> vars = new HashMap<>();
        vars.put("player", player == null ? "" : player); vars.put("bot", name()); vars.put("how", how == null ? "" : how);
        OpponentRecord o = player == null ? null : profile.peek(player);
        vars.put("record", o == null ? "0-0" : o.botWins + "-" + o.botLosses);
        vars.put("weapon", o == null ? "" : o.favoriteWeapon().name().toLowerCase());
        vars.putAll(extra);
        String msg = mgr.store.phrases.pick(c, rnd, vars, recent);
        if (msg == null) return;
        lastSay = age;
        if (teamCat && teamId != null) msg = "[" + teamId + "] " + msg;
        bot.getServer().getPlayerManager().broadcast(Text.literal("<" + name() + "> " + msg), false);
    }

    void sayTeam(Category c, String player) { say(c, player, "", false); }
}
