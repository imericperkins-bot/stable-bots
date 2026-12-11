package com.stablebots.team;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.RegistryWrapper;

import java.util.*;

/** A saved loadout. Slots 0-35 inventory, 36-39 armor (feet..head), 40 offhand. Items keep enchants/components. */
public class KitDef {
    public Map<Integer, String> slots = new TreeMap<>();

    public boolean isEmpty() { return slots.isEmpty(); }

    public static KitDef fromPlayer(PlayerEntity p, RegistryWrapper.WrapperLookup lookup) {
        KitDef k = new KitDef();
        var ops = lookup.getOps(JsonOps.INSTANCE);
        for (int i = 0; i <= 40; i++) {
            ItemStack s = p.getInventory().getStack(i);
            if (s.isEmpty()) continue;
            int slot = i;
            ItemStack.CODEC.encodeStart(ops, s).result().ifPresent(j -> k.slots.put(slot, j.toString()));
        }
        return k;
    }

    public static KitDef fromStacks(Map<Integer, ItemStack> stacks, RegistryWrapper.WrapperLookup lookup) {
        KitDef k = new KitDef();
        var ops = lookup.getOps(JsonOps.INSTANCE);
        stacks.forEach((slot, st) -> ItemStack.CODEC.encodeStart(ops, st).result().ifPresent(j -> k.slots.put(slot, j.toString())));
        return k;
    }

    public void applyTo(PlayerEntity p, RegistryWrapper.WrapperLookup lookup) {
        var ops = lookup.getOps(JsonOps.INSTANCE);
        for (int i = 0; i <= 40; i++) p.getInventory().setStack(i, ItemStack.EMPTY);
        slots.forEach((slot, json) -> ItemStack.OPTIONAL_CODEC.parse(ops, JsonParser.parseString(json)).result()
                .ifPresent(st -> p.getInventory().setStack(slot, st)));
    }
}
