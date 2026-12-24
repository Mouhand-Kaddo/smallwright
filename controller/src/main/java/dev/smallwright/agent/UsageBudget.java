package dev.smallwright.agent;

public final class UsageBudget {
    public static final int MAX_COMPLETION_TOKENS = 4_000_000;

    public static final int MAX_PROMPT_TOKENS = 1_000_000;
    public static final int MAX_REPLY_TOKENS = MAX_PROMPT_TOKENS + MAX_COMPLETION_TOKENS;

    public static final int REPLY_ROOM_TOKENS = 16384;

    private UsageBudget() {}
}
