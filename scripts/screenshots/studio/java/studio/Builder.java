package studio;

import com.ldtteam.structurize.api.RotationMirror;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.blueprints.v1.BlueprintTagUtils;
import com.ldtteam.structurize.management.Manager;
import com.ldtteam.structurize.operations.PlaceStructureOperation;
import com.ldtteam.structurize.placement.StructurePlacer;
import com.ldtteam.structurize.storage.StructurePacks;
import com.minecolonies.api.blocks.AbstractBlockHut;
import com.minecolonies.api.blocks.ModBlocks;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.tileentities.AbstractTileEntityColonyBuilding;
import com.minecolonies.api.util.CreativeBuildingStructureHandler;
import com.minecolonies.core.colony.buildingextensions.FarmField;
import com.mojang.logging.LogUtils;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * Builds the test colony when the player joins: MineColonies' own buildings, placed the way its creative
 * build tool places them, then real citizens who find their own jobs.
 */
final class Builder {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String PACK = "Medieval Oak";
    private static final int GROUND = 63;
    private static final int CITIZENS = 24;

    /** A building in a row beside the street. {@code edge} is the z of its side facing the street. */
    private record Plot(String path, int x, int edge, boolean north) {
    }

    private static final List<Plot> PLOTS = List.of(
        new Plot("fundamentals/residence3", -50, -5, true),
        new Plot("fundamentals/builder3", -32, -5, true),
        new Plot("fundamentals/tavern3", -17, -5, true),
        new Plot("fundamentals/cook3", 18, -5, true),
        new Plot("fundamentals/residence4", 46, -5, true),
        new Plot("craftsmanship/storage/warehouse3", -50, 5, false),
        new Plot("craftsmanship/storage/deliveryman3", -22, 5, false),
        new Plot("fundamentals/residence2", -6, 5, false),
        new Plot("agriculture/horticulture/farmer3", 12, 5, false),
        new Plot("fundamentals/lumberjack3", 37, 5, false),
        new Plot("military/guardtower3", 54, 5, false),
        new Plot("military/guardtower3", -40, -36, true),
        new Plot("fundamentals/residence3", -28, -36, true),
        new Plot("education/school3", -8, -36, true),
        new Plot("craftsmanship/metallurgy/blacksmith2", 17, -36, true),
        new Plot("fundamentals/residence4", 42, -36, true));

    private static final Deque<Runnable> STEPS = new ArrayDeque<>();
    private static int wait;
    private static ServerLevel level;
    private static ServerPlayer player;
    private static IColony colony;
    private static boolean starved;

    private Builder() {
    }

    static void start() {
        NeoForge.EVENT_BUS.addListener(Builder::onLogin);
        NeoForge.EVENT_BUS.addListener(Builder::onTick);
    }

    private static void onLogin(final PlayerEvent.PlayerLoggedInEvent event) {
        if (player != null || !(event.getEntity() instanceof ServerPlayer joined)) {
            return;
        }
        player = joined;
        level = joined.serverLevel();
        level.getServer().getPlayerList().op(joined.getGameProfile());
        joined.setGameMode(GameType.CREATIVE);
        joined.teleportTo(level, 0.5, GROUND + 40, 0.5, 0, 90);
        joined.getAbilities().flying = true;
        joined.onUpdateAbilities();
        wait = 100;
        STEPS.add(Builder::prepareLand);
        STEPS.add(Builder::foundColony);
        for (final Plot plot : PLOTS) {
            STEPS.add(() -> place(plot));
        }
        STEPS.add(() -> wait = 1200);
        STEPS.add(Builder::layStreets);
        STEPS.add(Builder::plantField);
        STEPS.add(Builder::moveIn);
        STEPS.add(() -> wait = 1200);
        STEPS.add(Builder::orderUpgrade);
        STEPS.add(() -> wait = 1800);
        STEPS.add(() -> {
            report();
            Studio.signal("colony-ready");
        });
    }

    private static void onTick(final ServerTickEvent.Post event) {
        if (Studio.signalled("stop")) {
            event.getServer().halt(false);
            return;
        }
        if (colony != null && !starved && Studio.signalled("make-hungry")) {
            starved = true;
            // Example data for the feed command: a few citizens who missed meals.
            double saturation = 2.5;
            for (final ICitizenData citizen : colony.getCitizenManager().getCitizens().stream().limit(5).toList()) {
                citizen.setSaturation(saturation);
                saturation += 1.3;
            }
            Studio.signal("hungry");
        }
        if (wait > 0) {
            wait--;
        } else if (!STEPS.isEmpty()) {
            wait = 10;
            STEPS.poll().run();
        }
    }

    private static void set(final int x, final int y, final int z, final BlockState state) {
        level.setBlock(new BlockPos(x, y, z), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    /** Clear the trees where the colony goes; the forest around it stays. */
    private static void prepareLand() {
        final GameRules rules = level.getGameRules();
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, level.getServer());
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, level.getServer());
        level.setDayTime(1000);
        final BlockState air = Blocks.AIR.defaultBlockState();
        final BlockState grass = Blocks.GRASS_BLOCK.defaultBlockState();
        for (int x = -68; x <= 72; x++) {
            for (int z = -72; z <= 58; z++) {
                for (int y = GROUND + 40; y > GROUND; y--) {
                    if (!level.getBlockState(new BlockPos(x, y, z)).isAir()) {
                        set(x, y, z, air);
                    }
                }
                set(x, GROUND, z, grass);
            }
        }
        LOG.info("[studio] land prepared");
    }

    private static Blueprint load(final String path, final RotationMirror rotation) {
        final Blueprint blueprint = StructurePacks.getBlueprint(PACK, path + ".blueprint", level.registryAccess());
        if (blueprint == null) {
            throw new IllegalStateException("No blueprint " + path);
        }
        blueprint.setRotationMirror(rotation, level);
        return blueprint;
    }

    /**
     * How many of a blueprint's bottom layers belong underground, so foundations are buried as a player would do it.
     * Not every blueprint is tagged with it, but builders fill the buried layers with the solid placeholder block.
     */
    private static int buriedLayers(final Blueprint blueprint) {
        final int area = blueprint.getSizeX() * blueprint.getSizeZ();
        int buried = 1;
        for (int y = 0; y < Math.min(10, blueprint.getSizeY()); y++) {
            int solid = 0;
            for (int x = 0; x < blueprint.getSizeX(); x++) {
                for (int z = 0; z < blueprint.getSizeZ(); z++) {
                    final BlockState state = blueprint.getBlockState(new BlockPos(x, y, z));
                    solid += BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().equals("blocksolidsubstitution") ? 1 : 0;
                }
            }
            if (solid * 20 >= area) {
                buried = y + 1;
            }
        }
        return BlueprintTagUtils.getNumberOfGroundLevels(blueprint, buried);
    }

    private static BlockPos anchor(final Blueprint blueprint, final int minX, final int minZ) {
        final BlockPos offset = blueprint.getPrimaryBlockOffset();
        final int bottom = GROUND + 1 - buriedLayers(blueprint);
        return new BlockPos(minX + offset.getX(), bottom + offset.getY(), minZ + offset.getZ());
    }

    private static void paste(final Blueprint blueprint, final BlockPos pos, final RotationMirror rotation) {
        final var handler = new CreativeBuildingStructureHandler(level, pos, blueprint, rotation, true);
        Manager.addToQueue(new PlaceStructureOperation(new StructurePlacer(handler), player));
    }

    private static void foundColony() {
        final String path = "fundamentals/townhall3";
        final RotationMirror rotation = RotationMirror.NONE;
        final Blueprint blueprint = load(path, rotation);
        final BlockPos pos = anchor(blueprint, 0, -5 - blueprint.getSizeZ() + 1);
        final BlockState hut = blueprint.getBlockState(blueprint.getPrimaryBlockOffset());
        ((AbstractBlockHut<?>) hut.getBlock()).setup(player, level, pos, blueprint, rotation, true, PACK, path + ".blueprint");
        colony = IColonyManager.getInstance().createColony(level, pos, player, "Oakhaven", PACK);
        final IBuilding hall = colony.getServerBuildingManager()
            .addNewBuilding((AbstractTileEntityColonyBuilding) level.getBlockEntity(pos), level);
        hall.setStructurePack(PACK);
        hall.setBlueprintPath(path + ".blueprint");
        hall.setBuildingLevel(3);
        hall.setRotationMirror(rotation);
        hall.onUpgradeComplete(blueprint, 3);
        paste(blueprint, pos, rotation);
        LOG.info("[studio] colony {} founded at {}", colony.getID(), pos);
    }

    private static void place(final Plot plot) {
        final RotationMirror rotation = plot.north ? RotationMirror.NONE : RotationMirror.R180;
        final Blueprint blueprint = load(plot.path, rotation);
        final int minZ = plot.north ? plot.edge - blueprint.getSizeZ() + 1 : plot.edge;
        final BlockPos pos = anchor(blueprint, plot.x, minZ);
        final BlockState hut = blueprint.getBlockState(blueprint.getPrimaryBlockOffset());
        final boolean placed = hut.getBlock() instanceof AbstractBlockHut<?> block
            && block.setup(player, level, pos, blueprint, rotation, true, PACK, plot.path + ".blueprint");
        if (placed) {
            paste(blueprint, pos, rotation);
        }
        LOG.info("[studio] {} {} at {} size {}x{}", placed ? "placed" : "REFUSED", plot.path, pos,
            blueprint.getSizeX(), blueprint.getSizeZ());
    }

    private static void layStreets() {
        for (int x = -60; x <= 64; x++) {
            for (int z = -3; z <= 3; z++) {
                street(x, z);
            }
        }
        for (int z = -66; z <= 46; z++) {
            for (int x = -4; x <= -2; x++) {
                street(x, z);
            }
        }
        for (int x = -44; x <= 60; x++) {
            for (int z = -34; z <= -32; z++) {
                street(x, z);
            }
        }
    }

    private static void street(final int x, final int z) {
        if (level.getBlockState(new BlockPos(x, GROUND, z)).is(Blocks.GRASS_BLOCK)
            && level.getBlockState(new BlockPos(x, GROUND + 1, z)).isAir()) {
            final int pick = (int) Math.floorMod(new BlockPos(x, 0, z).asLong() * 0x9E3779B97F4A7C15L >> 33, 9L);
            set(x, GROUND, z, (pick < 1 ? Blocks.GRAVEL : pick < 2 ? Blocks.COARSE_DIRT : Blocks.DIRT_PATH).defaultBlockState());
        }
    }

    /** Two wheat fields with MineColonies' field scarecrow, as a player lays them out. */
    private static void plantField() {
        for (final int centre : new int[] {8, 26}) {
            final int cz = 42;
            for (int x = centre - 6; x <= centre + 6; x++) {
                for (int z = cz - 6; z <= cz + 6; z++) {
                    final boolean edge = Math.abs(x - centre) == 6 || Math.abs(z - cz) == 6;
                    if (edge) {
                        set(x, GROUND, z, Blocks.WATER.defaultBlockState());
                    } else if (x != centre || z != cz) {
                        set(x, GROUND, z, Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7));
                        set(x, GROUND + 1, z, Blocks.WHEAT.defaultBlockState()
                            .setValue(CropBlock.AGE, 4 + Math.floorMod(x * 7 + z * 3, 4)));
                    }
                }
            }
            final BlockPos pos = new BlockPos(centre, GROUND + 1, cz);
            final BlockState scarecrow = ModBlocks.blockScarecrow.defaultBlockState();
            level.setBlockAndUpdate(pos, scarecrow);
            scarecrow.getBlock().setPlacedBy(level, pos, scarecrow, player, ItemStack.EMPTY);
            colony.getServerBuildingManager().getMatchingBuildingExtension(e -> e.getPosition().equals(pos))
                .ifPresent(field -> ((FarmField) field).setSeed(new ItemStack(Items.WHEAT_SEEDS)));
        }
    }

    private static void moveIn() {
        final List<BlockPos> street = new ArrayList<>();
        for (int i = 0; colony.getCitizenManager().getCitizens().size() < CITIZENS && i < CITIZENS; i++) {
            street.clear();
            street.add(new BlockPos(-40 + i * 4, GROUND + 1, 0));
            colony.getCitizenManager().spawnOrCreateCivilian(null, level, street, true);
        }
    }

    /** Give the builder something to do: the level 2 buildings go to level 3. */
    private static void orderUpgrade() {
        for (final IBuilding building : colony.getServerBuildingManager().getBuildings().values()) {
            if (building.getBuildingLevel() == 2) {
                building.requestUpgrade(player, BlockPos.ZERO);
            }
        }
    }

    private static void report() {
        LOG.info("[studio] work orders: {}", colony.getWorkManager().getWorkOrders().size());
        for (final ICitizenData citizen : colony.getCitizenManager().getCitizens()) {
            LOG.info("[studio] citizen job={} at={}", citizen.getJob() == null ? "none" : citizen.getJob().getClass().getSimpleName(),
                citizen.getEntity().map(e -> e.blockPosition().toShortString()).orElse("not in world"));
        }
    }
}
