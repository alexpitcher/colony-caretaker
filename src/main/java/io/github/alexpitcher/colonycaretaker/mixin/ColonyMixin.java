package io.github.alexpitcher.colonycaretaker.mixin;

import com.minecolonies.api.colony.ColonyState;
import com.minecolonies.core.colony.Colony;
import io.github.alexpitcher.colonycaretaker.KeepAlive;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Report ACTIVE for configured colonies so MineColonies keeps ticking them without players nearby.
 *
 * <p>{@code require = 0}: if a MineColonies update renames {@code updateState}, the injection is skipped
 * and the colony behaves as stock MineColonies; the server does not crash.
 */
@Mixin(value = Colony.class, remap = false)
public abstract class ColonyMixin {
    @Shadow(remap = false)
    private boolean isDirty;

    @Inject(method = "updateState", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void colonycaretaker$keepActive(final CallbackInfoReturnable<ColonyState> cir) {
        final Colony self = (Colony) (Object) this;
        if (self.getWorld() == null || !KeepAlive.wanted(self.getID())) {
            return;
        }
        // Keep MineColonies' own away-time bookkeeping, then stay ACTIVE.
        self.getPackageManager().updateAwayTime();
        isDirty = true;
        KeepAlive.announce(self.getID());
        cir.setReturnValue(ColonyState.ACTIVE);
    }
}
