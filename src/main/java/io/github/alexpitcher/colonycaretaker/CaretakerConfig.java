package io.github.alexpitcher.colonycaretaker;

import java.util.List;
import net.neoforged.neoforge.common.ModConfigSpec;

/** Server configuration: {@code <world>/serverconfig/colonycaretaker-server.toml}. Changes apply live. */
public final class CaretakerConfig {
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> KEEP_ACTIVE_COLONIES;
    public static final ModConfigSpec.BooleanValue FORCE_LOAD_CLAIMS;
    public static final ModConfigSpec.IntValue ADVANCE_DAY_MINUTES;
    public static final ModConfigSpec.EnumValue<PlayerAccess> PLAYER_ACCESS;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> EXTRA_PLAYERS;
    public static final ModConfigSpec.DoubleValue FEED_TARGET;
    public static final ModConfigSpec.IntValue MAX_RESEARCH;
    public static final ModConfigSpec.ConfigValue<String> STOCK_HOOK_FILE;

    /** Who may use the player-facing {@code /caretaker} commands besides operators. */
    public enum PlayerAccess { MANAGERS, OWNER, NONE }

    static {
        final ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("keepAlive");
        KEEP_ACTIVE_COLONIES = b
            .comment("Colony ids kept running (MineColonies ACTIVE state) while no player is online.",
                "MineColonies normally pauses a colony's citizens, requests, research and builders when",
                "nobody is near it.")
            .defineListAllowEmpty("keepActiveColonies", List.of(), () -> 1, o -> o instanceof Integer i && i > 0);
        FORCE_LOAD_CLAIMS = b
            .comment("Force-load the claimed chunks of kept-active colonies so citizens stay in the world.",
                "Chunks forced by this mod are released again when a colony is removed from the list.")
            .define("forceLoadClaims", true);
        ADVANCE_DAY_MINUTES = b
            .comment("When the doDaylightCycle gamerule is off, MineColonies never sees a new day, so 'once per day'",
                "work stalls (a farmer works each field once per colony day). Every this many real minutes, advance",
                "the day of kept-active colonies as a sunrise would. 0 disables. Has no effect while the daylight",
                "cycle runs. Default 20 (one normal Minecraft day).")
            .defineInRange("advanceDayMinutes", 20, 0, 1440);
        b.pop();

        b.push("commands");
        PLAYER_ACCESS = b
            .comment("Who may use /caretaker on their own colony: MANAGERS (owner and officers), OWNER, or NONE (default).",
                "Operators can always use /caretaker and /colonycaretaker.")
            .defineEnum("playerAccess", PlayerAccess.NONE);
        EXTRA_PLAYERS = b
            .comment("Extra player names always allowed to use /caretaker on the colony they own or are standing in.")
            .defineListAllowEmpty("extraPlayers", List.of(), () -> "", o -> o instanceof String s && s.matches("[A-Za-z0-9_]{3,16}"));
        FEED_TARGET = b
            .comment("Saturation /caretaker feed raises hungry citizens to (MineColonies saturation is 0-60).")
            .defineInRange("feedTarget", 30.0, 1.0, 60.0);
        MAX_RESEARCH = b
            .comment("Most researches 'research next' keeps in progress at once.")
            .defineInRange("maxResearchInProgress", 4, 1, 20);
        STOCK_HOOK_FILE = b
            .comment("Optional integration hook for external tooling. When set, '/caretaker stock' writes",
                "'<player> <colony id> <timestamp>' to this file (relative to the server directory) for an",
                "outside process to act on. Empty disables the command.")
            .define("stockHookFile", "");
        b.pop();
        SPEC = b.build();
    }

    private CaretakerConfig() {
    }
}
