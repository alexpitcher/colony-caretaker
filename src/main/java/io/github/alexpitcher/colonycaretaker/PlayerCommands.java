package io.github.alexpitcher.colonycaretaker;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.permissions.Rank;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /caretaker ...}: colony care for a colony's own managers, without operator rights.
 *
 * <p>Who: operators, plus (per {@code playerAccess}) the colony owner or its owner and officers, plus
 * names in {@code extraPlayers}. Which colony: the one the player owns, otherwise the one they are
 * standing in and manage. Every use is logged with the player's name.
 */
public final class PlayerCommands {
    private static final Map<String, Long> lastStock = new ConcurrentHashMap<>();

    private PlayerCommands() {
    }

    public static void register(final RegisterCommandsEvent event) {
        final CommandDispatcher<CommandSourceStack> d = event.getDispatcher();
        d.register(Commands.literal("caretaker")
            .requires(source -> source.hasPermission(2) || source.getPlayer() != null)
            .executes(PlayerCommands::help)
            .then(Commands.literal("help").executes(PlayerCommands::help))
            .then(Commands.literal("status").executes(ctx -> run(ctx, "status", ColonyOps::status)))
            .then(Commands.literal("feed").executes(ctx -> run(ctx, "feed",
                c -> ColonyOps.feed(c, CaretakerConfig.FEED_TARGET.get(), CaretakerConfig.FEED_TARGET.get()))))
            .then(Commands.literal("cure").executes(ctx -> run(ctx, "cure", c -> ColonyOps.cure(c, false))))
            .then(Commands.literal("heal").executes(ctx -> run(ctx, "heal", c -> ColonyOps.cure(c, true))))
            .then(Commands.literal("buildings").executes(ctx -> run(ctx, "buildings", ColonyOps::buildings)))
            .then(Commands.literal("build").then(Commands.argument("pos", BlockPosArgument.blockPos())
                .executes(ctx -> run(ctx, "build", c -> ColonyOps.buildOrUpgrade(c, BlockPosArgument.getBlockPos(ctx, "pos"))))))
            .then(Commands.literal("upgrade").then(Commands.argument("pos", BlockPosArgument.blockPos())
                .executes(ctx -> run(ctx, "upgrade", c -> ColonyOps.buildOrUpgrade(c, BlockPosArgument.getBlockPos(ctx, "pos"))))))
            .then(Commands.literal("research")
                .executes(ctx -> run(ctx, "research list", ColonyOps::researchList))
                .then(Commands.literal("list").executes(ctx -> run(ctx, "research list", ColonyOps::researchList)))
                .then(Commands.literal("next").executes(ctx -> run(ctx, "research next",
                    c -> ColonyOps.researchNext(c, CaretakerConfig.MAX_RESEARCH.get()))))
                .then(Commands.literal("start").then(Commands.argument("research", StringArgumentType.greedyString())
                    .executes(ctx -> run(ctx, "research start",
                        c -> ColonyOps.researchStart(c, StringArgumentType.getString(ctx, "research")))))))
            .then(Commands.literal("menu")
                .executes(ctx -> run(ctx, "menu list", c -> ColonyOps.menu(c, false)))
                .then(Commands.literal("list").executes(ctx -> run(ctx, "menu list", c -> ColonyOps.menu(c, false))))
                .then(Commands.literal("best").executes(ctx -> run(ctx, "menu best", c -> ColonyOps.menu(c, true)))))
            .then(Commands.literal("field").then(Commands.argument("pos", BlockPosArgument.blockPos())
                .executes(ctx -> run(ctx, "field", c -> ColonyOps.field(c, BlockPosArgument.getBlockPos(ctx, "pos"), null, null, false)))
                .then(Commands.literal("seed").then(Commands.argument("seed", ItemArgument.item(event.getBuildContext()))
                    .executes(ctx -> run(ctx, "field seed", c -> ColonyOps.field(c, BlockPosArgument.getBlockPos(ctx, "pos"),
                        AdminCommands.seed(ctx), null, false)))
                    .then(Commands.literal("assign").then(Commands.argument("hut", BlockPosArgument.blockPos())
                        .executes(ctx -> run(ctx, "field seed assign", c -> ColonyOps.field(c, BlockPosArgument.getBlockPos(ctx, "pos"),
                            AdminCommands.seed(ctx), BlockPosArgument.getBlockPos(ctx, "hut"), false)))))))
                .then(Commands.literal("assign").then(Commands.argument("hut", BlockPosArgument.blockPos())
                    .executes(ctx -> run(ctx, "field assign", c -> ColonyOps.field(c, BlockPosArgument.getBlockPos(ctx, "pos"), null,
                        BlockPosArgument.getBlockPos(ctx, "hut"), false)))))
                .then(Commands.literal("unassign")
                    .executes(ctx -> run(ctx, "field unassign", c -> ColonyOps.field(c, BlockPosArgument.getBlockPos(ctx, "pos"), null, null, true))))))
            .then(Commands.literal("stock").executes(ctx -> run(ctx, "stock", c -> stock(ctx, c)))));
    }

    private static int help(final CommandContext<CommandSourceStack> ctx) {
        say(ctx, "status | feed | cure | heal | buildings | build <x y z> | upgrade <x y z> | menu [list|best] | "
            + "research [list|next|start <id>] | field <x y z> [seed <item>] [assign <hut x y z>|unassign]" + (stockEnabled() ? " | stock" : ""));
        return 1;
    }

    /** The colony this source may act on, or null (with the reason already told to them). */
    static IColony colonyFor(final CommandContext<CommandSourceStack> ctx) {
        final CommandSourceStack source = ctx.getSource();
        final ServerPlayer player = source.getPlayer();
        if (player == null) {
            say(ctx, "Run /caretaker as a player; operators can use /colonycaretaker <command> <colony id>.");
            return null;
        }
        IColony colony = IColonyManager.getInstance().getIColonyByOwner(player.level(), player);
        if (colony == null) {
            colony = IColonyManager.getInstance().getColonyByPosFromWorld(player.level(), player.blockPosition());
        }
        if (colony == null) {
            say(ctx, "You don't own a colony and aren't standing in one.");
            return null;
        }
        if (source.hasPermission(2) || allowed(colony, player)) {
            return colony;
        }
        say(ctx, "You can't use /caretaker on " + colony.getName() + ".");
        return null;
    }

    private static boolean allowed(final IColony colony, final ServerPlayer player) {
        final boolean extra = CaretakerConfig.EXTRA_PLAYERS.get().stream()
            .anyMatch(n -> n.equalsIgnoreCase(player.getScoreboardName()));
        if (extra) {
            return true;
        }
        final boolean owner = player.getUUID().equals(colony.getPermissions().getOwner());
        final Rank rank = colony.getPermissions().getRank(player);
        return switch (CaretakerConfig.PLAYER_ACCESS.get()) {
            case MANAGERS -> owner || (rank != null && rank.isColonyManager());
            case OWNER -> owner;
            case NONE -> false;
        };
    }

    private static int run(final CommandContext<CommandSourceStack> ctx, final String what,
                           final Function<IColony, List<String>> op) {
        final IColony colony = colonyFor(ctx);
        if (colony == null) {
            return 0;
        }
        ColonyCaretaker.LOG.info("[{}] /caretaker {} by {} on colony {}", ColonyCaretaker.MOD_ID, what,
            ctx.getSource().getTextName(), colony.getID());
        for (final String line : op.apply(colony)) {
            say(ctx, line);
        }
        return 1;
    }

    static void say(final CommandContext<CommandSourceStack> ctx, final String text) {
        ctx.getSource().sendSuccess(() -> Component.literal("[Caretaker] ").withStyle(ChatFormatting.GOLD)
            .append(Component.literal(text).withStyle(ChatFormatting.WHITE)), false);
    }

    private static boolean stockEnabled() {
        return !CaretakerConfig.STOCK_HOOK_FILE.get().isBlank();
    }

    /** Hand a stock request to external tooling through the configured hook file. */
    private static List<String> stock(final CommandContext<CommandSourceStack> ctx, final IColony colony) {
        if (!stockEnabled()) {
            return List.of("Stocking isn't set up on this server (stockHookFile is empty).");
        }
        final String who = ctx.getSource().getTextName();
        final long now = System.currentTimeMillis();
        final Long previous = lastStock.get(who);
        if (previous != null && now - previous < 60_000L) {
            return List.of("Stocking was requested less than a minute ago; give it a moment.");
        }
        try {
            final Path path = Path.of(CaretakerConfig.STOCK_HOOK_FILE.get());
            if (path.getParent() != null) {
                Files.createDirectories(path.getParent());
            }
            Files.writeString(path, who + " " + colony.getID() + " " + Instant.now() + "\n", StandardCharsets.UTF_8);
            lastStock.put(who, now);
            return List.of("Asked for the warehouse to be stocked; you'll get a message when it's done.");
        } catch (final IOException e) {
            return List.of("Could not write the stock request: " + e.getMessage());
        }
    }
}
