package studio;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;

/** Development only: the server half builds a test colony, the client half takes the pictures. */
@Mod("studio")
public final class Studio {
    private static final Path SIGNALS = Path.of(System.getProperty("studio.signals"));

    public Studio() {
        if (FMLEnvironment.dist == Dist.CLIENT) {
            Photographer.start();
        } else {
            Builder.start();
        }
    }

    /** Client and server run on one machine and tell each other things with empty files. */
    static void signal(final String name) {
        try {
            Files.createDirectories(SIGNALS);
            Files.writeString(SIGNALS.resolve(name), "");
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static boolean signalled(final String name) {
        return Files.exists(SIGNALS.resolve(name));
    }
}
