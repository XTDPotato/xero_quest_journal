package xtdpotato.xero_quest_journal.core.runtime;

public final class AdventureProgress {
    private static final int[] XP = {
            0, 375, 875, 1500, 2225, 3075, 4025, 5100, 6300, 7600,
            9025, 10550, 12200, 13975, 15850, 17850, 20225, 22725, 25350, 28125,
            30950, 34375, 38100, 42100, 46400, 50975, 55850, 61000, 66450, 72175,
            78200, 84500, 91100, 98000, 105175, 112650, 120400, 128450, 136775, 145400,
            155950, 167475, 179950, 193400, 207800, 223150, 239475, 256750, 275000, 294200,
            320600, 349400, 380600, 414200, 450200, 682500, 941500, 1227250, 1540075, 1880200
    };
    private static final int[] GATES = {10, 25, 30, 35, 40, 45, 50, 55, 58};
    public static final int MAX_RANK = XP.length;
    public static final int MAX_XP = XP[MAX_RANK - 1];
    public static final int MAX_STAGE = GATES.length;
    public static final long WORLD_COOLDOWN = 86_400_000L;

    private AdventureProgress() {}

    public static int threshold(int rank) { return XP[Math.clamp(rank, 1, MAX_RANK) - 1]; }
    public static int gate(int stage) { return GATES[stage - 1]; }
    public static int flag(int stage) { return 1 << (stage - 1); }

    public static int rank(long xp, int cleared) {
        int cap = MAX_RANK;
        for (int stage = 1; stage < MAX_STAGE; stage++) {
            if ((cleared & flag(stage)) == 0) {
                cap = gate(stage);
                break;
            }
        }
        while (cap > 1 && xp < threshold(cap)) cap--;
        return cap;
    }

    public static int worldLevel(int rank, int cleared) {
        int world = 0;
        while (world < MAX_STAGE && rank >= gate(world + 1) && (cleared & flag(world + 1)) != 0) world++;
        return world;
    }

    public static long addNonnegative(long a, long b) {
        return a > Long.MAX_VALUE - b ? Long.MAX_VALUE : a + b;
    }

    public static long overflowUnits(long excess) {
        return excess > Long.MAX_VALUE / 10 ? Long.MAX_VALUE : excess * 10;
    }
}
