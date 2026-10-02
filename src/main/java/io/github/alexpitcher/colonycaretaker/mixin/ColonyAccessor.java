package io.github.alexpitcher.colonycaretaker.mixin;

import com.minecolonies.api.colony.claim.ChunkClaimData;
import com.minecolonies.core.colony.Colony;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Read-only access to a colony's chunk claims (MineColonies keeps them private). */
@Mixin(value = Colony.class, remap = false)
public interface ColonyAccessor {
    @Accessor(value = "claimData", remap = false)
    Long2ObjectMap<ChunkClaimData> colonycaretaker$getClaimData();
}
