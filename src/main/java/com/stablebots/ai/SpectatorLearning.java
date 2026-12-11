package com.stablebots.ai;

import com.stablebots.bot.BotPlayer;
import com.stablebots.data.BotProfile;
import com.stablebots.data.OpponentRecord;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Vec3d;

/** Idle bots watch nearby fights and learn habits + small skill gains from what they see. */
public final class SpectatorLearning {
    private SpectatorLearning() {}

    public static void tick(BotPlayer bot, BotProfile me) {
        for (PlayerEntity p : bot.world().getPlayers()) {
            if (p == bot || p.squaredDistanceTo(bot) > 24 * 24) continue;
            LivingEntity victim = p.getAttacking();
            if (victim == null || p.age - p.getLastAttackTime() > 30) continue;   // not actively fighting
            if (!bot.canSee(p)) continue;                                           // must actually see it
            OpponentRecord rec = me.opp(p.getName().getString());
            WeaponClass w = WeaponClass.of(p.getMainHandStack());
            sample(rec, p, victim, w);
            boolean crit = !p.isOnGround() && p.fallDistance > 0 && vel(p).y < 0;
            SkillModel.observe(me, w, crit);
            me.observedFights++;
        }
    }

    /** Position delta per tick; server-side getVelocity() is not updated for human players. */
    public static Vec3d vel(net.minecraft.entity.Entity e) {
        return new Vec3d(e.getX() - e.prevX, e.getY() - e.prevY, e.getZ() - e.prevZ);
    }

    /** Shared by live fights and spectating: record strafe side, shield use, weapon, retreat. */
    public static void sample(OpponentRecord rec, LivingEntity who, LivingEntity vs, WeaponClass w) {
        rec.samples++;
        rec.sampleWeapon(w);
        if (w.ranged()) rec.rangedSamples++;
        if (who.isBlocking()) rec.shieldSamples++;
        Vec3d v = vel(who);
        Vec3d toEnemy = vs.getPos().subtract(who.getPos());
        double horiz = Math.hypot(v.x, v.z);
        if (horiz > 0.05 && toEnemy.horizontalLength() > 0.1) {
            double cross = toEnemy.x * v.z - toEnemy.z * v.x;      // sign = which side they move to
            if (Math.abs(cross) > 0.04 * toEnemy.horizontalLength()) { if (cross > 0) rec.strafeRight++; else rec.strafeLeft++; }
            double away = -(v.x * toEnemy.x + v.z * toEnemy.z) / toEnemy.horizontalLength();
            if (away > 0.1) rec.retreatSamples++;
        }
    }
}
