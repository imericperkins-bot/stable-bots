package com.stablebots.data;

import java.util.HashSet;
import java.util.Set;

/** Lower-case player names. deny beats everything; allow gets full trading rights (and is not attacked if allowlistIsFriendly). */
public class TradeLists {
    public Set<String> allow = new HashSet<>();
    public Set<String> deny = new HashSet<>();
}
