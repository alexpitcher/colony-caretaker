package io.github.alexpitcher.colonycaretaker;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import java.util.List;
import java.util.function.Function;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /colonycaretaker <subcommand> <colony id> ...}: operator commands (permission level 2) for any
 * colony, usable from the server console and RCON. Replies start with {@code colonycaretaker:} so
 * tooling can parse them.
 */
public final class AdminCommands {
    public static final String ROOT = "colonycaretaker";

    private AdminCommands() {
    }

    private static RequiredArgumentBuilder<CommandSourceStack, Integer> colonyArg() {
        return Commands.argument("colony", IntegerArgumentType.integer(1));
    }

    public static void register(final RegisterCommandsEvent event) {
        final CommandDispatcher<CommandSourceStack> d = event.getDispatcher();
        d.register(Commands.literal(ROOT)
            .requires(source -> source.hasPermission(2))
            .then(Commands.literal("status").then(colonyArg().executes(ctx -> run(ctx, ColonyOps::status))))
            .then(Commands.literal("feed").then(colonyArg()
                .executes(ctx -> run(ctx, c -> ColonyOps.feed(c, 10.0, CaretakerConfig.FEED_TARGET.get())))
                .then(Commands.argument("below", DoubleArgumentType.doubleArg(0.1, 60))
                    .then(Commands.argument("to", DoubleArgumentType.doubleArg(0.1, 60))
                        .executes(ctx -> run(ctx, c -> ColonyOps.feed(c, DoubleArgumentType.getDouble(ctx, "below"),
                            DoubleArgumentType.getDouble(ctx, "to"))))))))
            .then(Commands.literal("cure").then(colonyArg().executes(ctx -> run(ctx, c -> ColonyOps.cure(c, false)))))
            .then(Commands.literal("heal").then(colonyArg().executes(ctx -> run(ctx, c -> ColonyOps.cure(c, true)))))
            .then(Commands.literal("buildings").then(colonyArg().executes(ctx -> run(ctx, ColonyOps::buildings))))
            .then(Commands.literal("build").then(colonyArg().then(Commands.argument("pos", BlockPosArgument.blockPos())
                .executes(ctx -> run(ctx, c -> ColonyOps.buildOrUpgrade(c, BlockPosArgument.getBlockPos(ctx, "pos")))))))
            .then(Commands.literal("upgrade").then(colonyArg().then(Commands.argument("pos", BlockPosArgument.blockPos())
                .executes(ctx -> run(ctx, c -> ColonyOps.buildOrUpgrade(c, BlockPosArgument.getBlockPos(ctx, "pos")))))))
            .then(Commands.literal("research").then(colonyArg()
                .then(Commands.literal("list").executes(ctx -> run(ctx, ColonyOps::researchList)))
                .then(Commands.literal("next")
                    .executes(ctx -> run(ctx, c -> ColonyOps.researchNext(c, CaretakerConfig.MAX_RESEARCH.get())))
                    .then(Commands.argument("max", IntegerArgumentType.integer(1, 20))
                        .executes(ctx -> run(ctx, c -> ColonyOps.researchNext(c, IntegerArgumentType.getInteger(ctx, "max"))))))
                .then(Commands.literal("start").then(Commands.argument("research", StringArgumentType.greedyString())
                    .executes(ctx -> run(ctx, c -> ColonyOps.researchStart(c, StringArgumentType.getString(ctx, "research"))))))))
            .then(Commands.literal("newday").then(colonyArg().executes(ctx -> run(ctx, ColonyOps::newDay))))
            .then(Commands.literal("field").then(colonyArg().then(Commands.argument("pos", BlockPosArgument.blockPos())
                .executes(ctx -> run(ctx, c -> ColonyOps.field(c, BlockPosArgument.getBlockPos(ctx, "pos"), null, null, false)))
                .then(Commands.literal("seed").then(Commands.argument("seed", ItemArgument.item(event.getBuildContext()))
                    .executes(ctx -> run(ctx, c -> ColonyOps.field(c, BlockPosArgument.getBlockPos(ctx, "pos"),
                        AdminCommands.seed(ctx), null, false)))
                    .then(Commands.literal("assign").then(Commands.argument("hut", BlockPosArgument.blockPos())
                        .executes(ctx -> run(ctx, c -> ColonyOps.field(c, BlockPosArgument.getBlockPos(ctx, "pos"),
                            AdminCommands.seed(ctx), BlockPosArgument.getBlockPos(ctx, "hut"), false)))))))
                .then(Commands.literal("assign").then(Commands.argument("hut", BlockPosArgument.blockPos())
                    .executes(ctx -> run(ctx, c -> ColonyOps.field(c, BlockPosArgument.getBlockPos(ctx, "pos"), null,
                        BlockPosArgument.getBlockPos(ctx, "hut"), false)))))
                .then(Commands.literal("unassign")
                    .executes(ctx -> run(ctx, c -> ColonyOps.field(c, BlockPosArgument.getBlockPos(ctx, "pos"), null, null, true)))))))
            .then(Commands.literal("menu").then(colonyArg()
                .then(Commands.literal("list").executes(ctx -> run(ctx, c -> ColonyOps.menu(c, false))))
                .then(Commands.literal("best").executes(ctx -> run(ctx, c -> ColonyOps.menu(c, true)))))));
    }

    private static int run(final CommandContext<CommandSourceStack> ctx, final Function<IColony, List<String>> op) {
        final int id = IntegerArgumentType.getInteger(ctx, "colony");
        IColony colony = null;
        for (final IColony candidate : IColonyManager.getInstance().getAllColonies()) {
            if (candidate.getID() == id) {
                colony = candidate;
                break;
            }
        }
        if (colony == null) {
            reply(ctx, "No colony " + id + ".");
            return 0;
        }
        for (final String line : op.apply(colony)) {
            reply(ctx, line);
        }
        return 1;
    }

    /** The {@code seed} argument as a one-item stack; empty if it carries components the game rejects. */
    static net.minecraft.world.item.ItemStack seed(final CommandContext<CommandSourceStack> ctx) {
        try {
            return ItemArgument.getItem(ctx, "seed").createItemStack(1, false);
        } catch (final com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            return net.minecraft.world.item.ItemStack.EMPTY;
        }
    }

    private static void reply(final CommandContext<CommandSourceStack> ctx, final String text) {
        ctx.getSource().sendSuccess(() -> Component.literal(ROOT + ": " + text), false);
    }
}
