package com.stablebots.bot;

import com.mojang.authlib.GameProfile;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.network.DisconnectionInfo;
import net.minecraft.text.Text;
import net.minecraft.network.packet.c2s.common.SyncedClientOptions;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * A fake ServerPlayerEntity driven by BotBrain.
 * NOTE: every version-sensitive Minecraft call lives in this class (world(), spawn(), tick())
 * so porting to another 1.21.x only means touching this file.
 */
public class BotPlayer extends ServerPlayerEntity {
    public BotBrain brain;
    public boolean dead;

    private BotPlayer(MinecraftServer server, ServerWorld world, GameProfile profile) {
        super(server, world, profile, SyncedClientOptions.createDefault());
    }

    /** Version-sensitive: 1.21.9+ uses getEntityWorld(); older versions use getServerWorld()/getWorld(). */
    public ServerWorld world() { return (ServerWorld) this.getEntityWorld(); }

    public static BotPlayer spawn(MinecraftServer server, ServerWorld world, String name, Vec3d pos) {
        UUID id = UUID.nameUUIDFromBytes(("StableBot:" + name).getBytes(StandardCharsets.UTF_8));
        GameProfile profile = new GameProfile(id, name);
        BotPlayer bot = new BotPlayer(server, world, profile);
        server.getPlayerManager().onPlayerConnect(new FakeConnection(), bot,
                new ConnectedClientData(profile, 0, bot.getClientOptions(), false));
        // The saved player file for this UUID may hold an old inventory, health, effects or another dimension: wipe it.
        bot.getInventory().clear();
        bot.clearStatusEffects();
        bot.getHungerManager().setFoodLevel(20);
        bot.extinguish();
        bot.fallDistance = 0;
        if (bot.getEntityWorld() != world) bot.teleport(world, pos.x, pos.y, pos.z, java.util.Set.of(), 0f, 0f, false);   // version-sensitive
        else bot.refreshPositionAndAngles(pos.x, pos.y, pos.z, 0f, 0f);
        bot.interactionManager.changeGameMode(GameMode.SURVIVAL);
        bot.setHealth(bot.getMaxHealth());
        return bot;
    }

    public void remove() {
        try { networkHandler.onDisconnected(new DisconnectionInfo(Text.literal("Bot removed"))); }   // proper leave path (saves data, clears scoreboard)
        catch (Throwable t) { getServer().getPlayerManager().remove(this); }
        discard();
    }

    @Override
    public void tick() {
        if (brain != null && isAlive()) {
            try { brain.tick(); } catch (Throwable t) { t.printStackTrace(); }
        }
        super.tick();
        this.playerTick(); // fake connections are not ticked by the server, so do it here
    }

    @Override
    public void onDeath(DamageSource source) {
        super.onDeath(source);
        dead = true;
    }
}
