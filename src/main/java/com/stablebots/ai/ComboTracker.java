package com.stablebots.ai;

import java.util.ArrayDeque;
import java.util.Deque;

/** Detects when the bot is being chain-hit and should break its movement pattern. */
public class ComboTracker {
    private final Deque<Integer> hits = new ArrayDeque<>();

    public void hit(int now) { hits.addLast(now); trim(now); }
    private void trim(int now) { while (!hits.isEmpty() && now - hits.peekFirst() > 40) hits.pollFirst(); }

    public int count(int now) { trim(now); return hits.size(); }
    public boolean comboed(int now) { return count(now) >= 3; }
    public void clear() { hits.clear(); }
}
