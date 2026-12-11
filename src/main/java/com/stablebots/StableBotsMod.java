package com.stablebots;

import com.stablebots.bot.BotManager;
import com.stablebots.command.BotCommands;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

public class StableBotsMod implements ModInitializer {
    public static final BotManager BOTS = new BotManager();

    @Override
    public void onInitialize() {
        ServerLifecycleEvents.SERVER_STARTED.register(BOTS::init);
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> BOTS.shutdown());
        ServerTickEvents.END_SERVER_TICK.register(s -> BOTS.tick());
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> BOTS.onDamage(entity, source, taken));
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> BOTS.allowDamage(entity, source));
        ServerLivingEntityEvents.AFTER_DEATH.register(BOTS::onDeath);
        ServerMessageEvents.CHAT_MESSAGE.register((message, sender, params) -> BOTS.chat.onPlayerChat(sender, message.getSignedContent()));
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, env) -> BotCommands.register(dispatcher));
    }
}
