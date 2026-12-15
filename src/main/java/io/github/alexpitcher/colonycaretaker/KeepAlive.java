package io.github.alexpitcher.colonycaretaker;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.claim.ChunkClaimData;
import io.github.alexpitcher.colonycaretaker.mixin.ColonyAccessor;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Keeps configured colonies ACTIVE and their claimed chunks force-loaded.
 *
 * <p>The ACTIVE override itself lives in {@link io.github.alexpitcher.colonycaretaker.mixin.ColonyMixin};
 * this class owns the config lookup and the chunk tickets. Chunks are forced with the vanilla
 * mechanism ({@code ServerLevel#setChunkForced}, the same as {@code /forceload}), so they persist across
 * restarts; the set this mod forced is tracked per level and released when a colony leaves the list.
 */
public final class KeepAlive {
    private static final int PERIOD_TICKS = 20 * 30;
    private static final Set<Integer> announced = new HashSet<>();
    private static int tick = 0;
    private static final Map<Integer, Long> lastAdvance = new HashMap<>();

    private KeepAlive() {
    }

    /** True if the colony id is configured to stay active. Safe before the config has loaded. */
    public static boolean wanted(final int colonyId) {
        try {
            return CaretakerConfig.KEEP_ACTIVE_COLONIES.get().contains(colonyId);
        } catch (final IllegalStateException notLoadedYet) {
            return false;
        }
    }

    /** Log once per colony the first time the ACTIVE override takes effect. */
    public static void announce(final int colonyId) {
        synchronized (announced) {
            if (announced.add(colonyId)) {
                ColonyCaretaker.LOG.info("[{}] colony {} kept ACTIVE without players", ColonyCaretaker.MOD_ID, colonyId);
            }
        }
    }

    public static void onServerTick(final ServerTickEvent.Post event) {
        if (++tick % PERIOD_TICKS != 0) {
            return;
        }
        boolean forceLoad;
        try {
            forceLoad = CaretakerConfig.FORCE_LOAD_CLAIMS.get();
        } catch (final IllegalStateException notLoadedYet) {
            return;
        }
        final Map<ServerLevel, Map<Integer, LongSet>> desired = new HashMap<>();
        for (final IColony colony : IColonyManager.getInstance().getAllColonies()) {
            if (forceLoad && wanted(colony.getID()) && colony.getWorld() instanceof ServerLevel level) {
                desired.computeIfAbsent(level, l -> new HashMap<>()).put(colony.getID(), claimedChunks(colony));
            }
        }
        for (final ServerLevel level : event.getServer().getAllLevels()) {
            sync(level, desired.getOrDefault(level, Map.of()));
        }
        advanceDays(event.getServer().overworld());
    }

    /** True when this add-on is advancing colony days itself (daylight cycle off, feature enabled). */
    public static boolean advancingDays(final ServerLevel overworld) {
        return CaretakerConfig.ADVANCE_DAY_MINUTES.get() > 0
            && !overworld.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT);
    }

    private static void advanceDays(final ServerLevel overworld) {
        if (!advancingDays(overworld)) {
            return;
        }
        final long now = System.currentTimeMillis();
        final long period = CaretakerConfig.ADVANCE_DAY_MINUTES.get() * 60_000L;
        for (final IColony colony : IColonyManager.getInstance().getAllColonies()) {
            if (!wanted(colony.getID())) {
                continue;
            }
            final Long last = lastAdvance.putIfAbsent(colony.getID(), now);
            if (last != null && now - last >= period) {
                lastAdvance.put(colony.getID(), now);
                newDay(colony);
            }
        }
    }

    /** What MineColonies does at sunrise (Colony#checkDayTime): count a day and wake the citizens. */
    public static int newDay(final IColony colony) {
        if (!(colony instanceof ColonyAccessor accessor)) {
            return colony.getDay();
        }
        accessor.colonycaretaker$setDay(colony.getDay() + 1);
        colony.getCitizenManager().onWakeUp();
        colony.markDirty();
        ColonyCaretaker.LOG.info("[{}] colony {} advanced to day {}", ColonyCaretaker.MOD_ID, colony.getID(), colony.getDay());
        return colony.getDay();
    }

    /** Chunks owned by (or statically claimed for) the colony. */
    public static LongSet claimedChunks(final IColony colony) {
        final LongSet out = new LongOpenHashSet();
        if (!(colony instanceof ColonyAccessor accessor)) {
            return out;
        }
        for (final var entry : accessor.colonycaretaker$getClaimData().long2ObjectEntrySet()) {
            final ChunkClaimData data = entry.getValue();
            if (data.getOwningColony() == colony.getID() || data.getStaticClaimColonies().contains(colony.getID())) {
                out.add(entry.getLongKey());
            }
        }
        return out;
    }

    /** Number of a colony's claimed chunks currently force-loaded (by anyone). */
    public static int forcedCount(final IColony colony) {
        if (!(colony.getWorld() instanceof ServerLevel level)) {
            return 0;
        }
        final LongSet forced = level.getForcedChunks();
        int n = 0;
        for (final long chunk : claimedChunks(colony)) {
            n += forced.contains(chunk) ? 1 : 0;
        }
        return n;
    }

    private static void sync(final ServerLevel level, final Map<Integer, LongSet> want) {
        final Tickets tickets = level.getDataStorage().computeIfAbsent(Tickets.FACTORY, Tickets.NAME);
        // Vanilla force-loads are a shared boolean, not reference-counted tickets.
        // Track only chunks we acquired, and retain them while ANY selected colony needs them.
        final LongSet owned = new LongOpenHashSet();
        tickets.byColony.values().forEach(owned::addAll);
        final LongSet desired = new LongOpenHashSet();
        final Map<Integer, LongSet> next = new HashMap<>();
        for (final Map.Entry<Integer, LongSet> entry : want.entrySet()) {
            for (final long chunk : entry.getValue()) {
                if (!desired.add(chunk)) {
                    continue;
                }
                final ChunkPos pos = new ChunkPos(chunk);
                final boolean alreadyForced = level.getForcedChunks().contains(chunk);
                if (owned.contains(chunk) || !alreadyForced) {
                    if (!alreadyForced) {
                        level.setChunkForced(pos.x, pos.z, true);
                    }
                    next.computeIfAbsent(entry.getKey(), k -> new LongOpenHashSet()).add(chunk);
                }
            }
        }
        for (final long chunk : owned) {
            if (!desired.contains(chunk)) {
                final ChunkPos pos = new ChunkPos(chunk);
                level.setChunkForced(pos.x, pos.z, false);
            }
        }
        if (!tickets.byColony.equals(next)) {
            tickets.byColony.clear();
            tickets.byColony.putAll(next);
            tickets.setDirty();
        }
    }

    /** The chunks this mod forced, per colony, so it never releases tickets it did not create. */
    static final class Tickets extends SavedData {
        static final String NAME = ColonyCaretaker.MOD_ID + "_forced_chunks";
        static final SavedData.Factory<Tickets> FACTORY = new SavedData.Factory<>(Tickets::new, Tickets::load, null);
        final Map<Integer, LongSet> byColony = new HashMap<>();

        static Tickets load(final CompoundTag tag, final HolderLookup.Provider provider) {
            final Tickets tickets = new Tickets();
            for (final String key : tag.getAllKeys()) {
                if (tag.contains(key, Tag.TAG_LONG_ARRAY)) {
                    tickets.byColony.put(Integer.parseInt(key), new LongOpenHashSet(tag.getLongArray(key)));
                }
            }
            return tickets;
        }

        @Override
        public CompoundTag save(final CompoundTag tag, final HolderLookup.Provider provider) {
            byColony.forEach((id, chunks) -> tag.put(String.valueOf(id), new LongArrayTag(chunks.toLongArray())));
            return tag;
        }
    }
}
