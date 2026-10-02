package io.github.alexpitcher.colonycaretaker;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;

/** Colony Caretaker: a server-side MineColonies add-on. */
@Mod(ColonyCaretaker.MOD_ID)
public final class ColonyCaretaker {
    public static final String MOD_ID = "colonycaretaker";
    public static final Logger LOG = LogUtils.getLogger();

    public ColonyCaretaker(final IEventBus modBus, final ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, CaretakerConfig.SPEC);
        NeoForge.EVENT_BUS.addListener(AdminCommands::register);
        NeoForge.EVENT_BUS.addListener(PlayerCommands::register);
        NeoForge.EVENT_BUS.addListener(KeepAlive::onServerTick);
        LOG.info("[{}] loaded", MOD_ID);
    }
}
