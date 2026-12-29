package studio;

import com.mojang.logging.LogUtils;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.BooleanSupplier;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

/** Drives the player like a person would (chat commands only) and saves pictures with the game's own F2 screenshot. */
final class Photographer {
    private static final Logger LOG = LogUtils.getLogger();
    private static final Minecraft MC = Minecraft.getInstance();
    private static final Deque<BooleanSupplier> STEPS = new ArrayDeque<>();
    private static long until;

    private Photographer() {
    }

    static void start() {
        waitFor("colony-ready");
        run(() -> MC.options.hideGui = true);
        command("time set 3000");
        command("gamemode spectator");
        view("colony", 30, 78, 60, 160, 18);

        run(() -> MC.options.hideGui = false);
        command("gamemode creative");
        command("tp @s -14 64 0 -70 -4");
        pause(8000);
        chat("status", "colonycaretaker status 1");

        command("deop Rowan");
        run(() -> Studio.signal("make-hungry"));
        waitFor("hungry");
        chat("feed", "caretaker feed");

        run(() -> {
            Studio.signal("stop");
            MC.stop();
        });
        NeoForge.EVENT_BUS.addListener(Photographer::onTick);
    }

    private static void onTick(final ClientTickEvent.Post event) {
        if (MC.screen instanceof DisconnectedScreen) {
            throw new IllegalStateException("Lost the server");
        }
        while (MC.player != null && Util.getMillis() >= until && !STEPS.isEmpty() && STEPS.peek().getAsBoolean()) {
            STEPS.poll();
        }
    }

    private static void run(final Runnable action) {
        STEPS.add(() -> {
            action.run();
            return true;
        });
    }

    private static void pause(final long millis) {
        run(() -> until = Util.getMillis() + millis);
    }

    private static void waitFor(final String signal) {
        STEPS.add(() -> Studio.signalled(signal));
    }

    private static void command(final String command) {
        run(() -> MC.player.connection.sendCommand(command));
        pause(1000);
    }

    private static void view(final String name, final int x, final int y, final int z, final int yaw, final int pitch) {
        command("tp @s " + x + " " + y + " " + z + " " + yaw + " " + pitch);
        pause(12000);
        shoot(name);
    }

    /** Send one command and photograph its answer, with earlier chat cleared. */
    private static void chat(final String name, final String command) {
        pause(1500);
        run(() -> {
            MC.gui.getChat().clearMessages(true);
            MC.getToasts().clear();
        });
        command(command);
        pause(500);
        shoot(name);
    }

    private static void shoot(final String name) {
        run(() -> Screenshot.grab(MC.gameDirectory, name + ".png", MC.getMainRenderTarget(),
            message -> LOG.info("[studio] {}", message.getString())));
        pause(1500);
    }
}
