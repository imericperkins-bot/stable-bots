package com.stablebots.trade;

/** Something a bot is missing, computed from its real inventory. */
public record Need(String key, int qty, int tier, int prot, int sharp, int priority, boolean urgent) {
    public ItemRef ref() { return new ItemRef(key, qty, tier, prot, sharp); }
    public String memKey() { return key + ":" + tier + ":" + prot + ":" + sharp; }
    public String label() { return ref().label(); }
}
