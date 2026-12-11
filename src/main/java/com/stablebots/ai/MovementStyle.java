package com.stablebots.ai;

/** Every bot is assigned one on creation (stable per name). */
public enum MovementStyle {
    //            minSwitch maxSwitch jumpChance backpedal circle
    STRAFER      (6, 14, 0.02, 0.15, 0.2),
    JUMPER       (8, 18, 0.12, 0.10, 0.1),
    CIRCLER      (25, 50, 0.03, 0.05, 0.9),
    BACKPEDALER  (8, 20, 0.02, 0.50, 0.1),
    AGGRESSIVE   (10, 20, 0.04, 0.00, 0.1);

    public final int minSwitch, maxSwitch;
    public final double jumpChance, backpedal, circle;

    MovementStyle(int a, int b, double j, double bp, double c) {
        minSwitch = a; maxSwitch = b; jumpChance = j; backpedal = bp; circle = c;
    }

    public static MovementStyle forName(String name) {
        MovementStyle[] v = values();
        return v[Math.floorMod(name.hashCode(), v.length)];
    }
}
