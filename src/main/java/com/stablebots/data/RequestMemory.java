package com.stablebots.data;

/** A bot's memory of one request: how often it asked, whether anyone answered, who helped. Saved with the profile. */
public class RequestMemory {
    public int asks;
    public long lastAskMs;
    public long fulfilledMs;
    public String fulfilledBy = "";
    public boolean unanswered;
    public boolean gaveUp;
}
