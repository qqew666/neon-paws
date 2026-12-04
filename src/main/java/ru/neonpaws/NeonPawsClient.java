package ru.neonpaws;

import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

public final class NeonPawsClient implements ClientModInitializer {
    private static final Logger LOGGER = LoggerFactory.getLogger("Neon Paws");
    private static final Identifier INTRO = texture("intro");
    private static final Identifier MASCOTS = texture("mascots");
    private static final int FRAME_WIDTH = 384;
    private static final int FRAME_HEIGHT = 168;
    private static final int INTRO_LENGTH = 3_120;
    private static final int[] MASCOT_COLORS = {0xffff6ea9, 0xff74ffd4};

    private final Path config = FabricLoader.getInstance().getConfigDir().resolve("neon-paws-hud.txt");
    private Mascot mascot = Mascot.PINK;
    private long introStarted = -1;
    private boolean introFinished;

    private enum Mascot {
        PINK, MINT, OFF;

        String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    @Override
    public void onInitializeClient() {
        readConfig();
        KeyBinding toggle = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.neonpaws.mascot", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_F8, "key.categories.neonpaws"));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (toggle.wasPressed()) {
                if (client.player != null && client.currentScreen == null) {
                    Mascot[] choices = Mascot.values();
                    mascot = choices[(mascot.ordinal() + 1) % choices.length];
                    saveConfig();
                    client.player.sendMessage(Text.translatable("neonpaws.mascot." + mascot.key()), true);
                }
            }
        });
        HudRenderCallback.EVENT.register((context, ticks) -> renderMascot(context));
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof TitleScreen) || introFinished) {
                return;
            }
            ScreenEvents.afterRender(screen).register((current, context, x, y, tickDelta) ->
                    renderIntro(client, context, current.width, current.height));
            ScreenMouseEvents.allowMouseClick(screen).register((current, x, y, button) -> {
                if (introVisible() && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
                    introFinished = true;
                    return false;
                }
                return true;
            });
            ScreenKeyboardEvents.allowKeyPress(screen).register((current, key, scancode, modifiers) -> {
                if (!introVisible()) {
                    return true;
                }
                if (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_ENTER) {
                    introFinished = true;
                }
                return false;
            });
        });
    }

    private void renderIntro(MinecraftClient client, DrawContext context, int width, int height) {
        if (introFinished || client.getOverlay() != null) {
            return;
        }
        long now = millis();
        if (introStarted < 0) {
            introStarted = now;
        }
        long elapsed = now - introStarted;
        if (elapsed >= INTRO_LENGTH) {
            introFinished = true;
            return;
        }
        int frame = Math.min(31, (int) (elapsed / 80));
        float opacity = Math.min(1, (INTRO_LENGTH - elapsed) / 380f);
        int artWidth = Math.min(520, Math.min(width - 24, height * 3 / 2));
        if (artWidth <= 0) {
            return;
        }
        int artHeight = artWidth * FRAME_HEIGHT / FRAME_WIDTH;
        int left = (width - artWidth) / 2;
        int top = (height - artHeight) / 2 - 9;
        int alpha = Math.round(255 * opacity) << 24;
        context.fillGradient(0, 0, width, height, alpha | 0x100b20, alpha | 0x080612);
        for (int line = top; line < top + artHeight; line += 4) {
            context.fill(left, line, left + artWidth, line + 1, (Math.round(15 * opacity) << 24) | 0xcf83f6);
        }
        drawTexture(context, INTRO, left, top, artWidth, artHeight, frame % 4 * FRAME_WIDTH,
                frame / 4 * FRAME_HEIGHT, FRAME_WIDTH, FRAME_HEIGHT, FRAME_WIDTH * 4, FRAME_HEIGHT * 8, opacity);
        if (opacity > .12f) {
            context.drawCenteredTextWithShadow(client.textRenderer, "N E O N   P A W S", width / 2, top + artHeight + 4,
                    alpha | 0xffd5ec);
        }
    }

    private void renderMascot(DrawContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (mascot == Mascot.OFF || client.player == null || client.currentScreen != null || client.options.hudHidden
                || client.getDebugHud().shouldShowDebugHud()) {
            return;
        }
        long now = millis();
        int palette = mascot.ordinal();
        int accent = MASCOT_COLORS[palette];
        int x = 10;
        int y = 10;
        context.fillGradient(x, y, x + 47, y + 44, 0xcf231533, 0x9820142f);
        context.fill(x, y, x + 12, y + 1, accent);
        context.fill(x, y, x + 1, y + 8, accent);
        context.fill(x + 34, y + 43, x + 47, y + 44, accent);
        context.fill(x + 46, y + 36, x + 47, y + 44, accent);
        long beat = now % 6_000;
        int expression = beat < 160 ? 1 : beat >= 4_600 && beat < 5_200 ? 2 : 0;
        int bounce = (int) Math.round(Math.sin(now % 3_600 / 3_600.0 * Math.TAU) * 1.4);
        drawTexture(context, MASCOTS, x + 6, y + 3 + bounce, 34, 34,
                expression * 48, palette * 48, 48, 48, 192, 96, 1);
        for (int i = 0; i < 3; i++) {
            int phase = (int) ((now + 670L * i) % 2_010);
            int spread = (i * 13 + 28) % 42;
            int drift = phase / 175;
            int strength = 40 + (int) (160 * Math.sin(Math.PI * phase / 2_010.0));
            int color = (strength << 24) | (accent & 0x00ff_ffff);
            int sx = x + 6 + spread;
            int sy = y + 18 - drift;
            context.fill(sx - 1, sy, sx + 2, sy + 1, color);
            context.fill(sx, sy - 1, sx + 1, sy + 2, color);
        }
    }

    private static void drawTexture(DrawContext context, Identifier texture, int x, int y, int width, int height,
                                    int u, int v, int regionWidth, int regionHeight, int textureWidth, int textureHeight,
                                    float opacity) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1, 1, 1, opacity);
        try {
            context.drawTexture(texture, x, y, width, height, (float) u, (float) v, regionWidth, regionHeight,
                    textureWidth, textureHeight);
        } finally {
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.disableBlend();
        }
    }

    private boolean introVisible() {
        return !introFinished && introStarted >= 0 && millis() - introStarted < INTRO_LENGTH;
    }

    private void readConfig() {
        if (Files.notExists(config)) {
            return;
        }
        try {
            mascot = Mascot.valueOf(Files.readString(config).strip().toUpperCase(Locale.ROOT));
        } catch (IOException | IllegalArgumentException e) {
            LOGGER.warn("Could not read the mascot setting", e);
        }
    }

    private void saveConfig() {
        try {
            Files.createDirectories(config.getParent());
            Files.writeString(config, mascot.key() + "\n");
        } catch (IOException e) {
            LOGGER.warn("Could not save the mascot setting", e);
        }
    }

    private static Identifier texture(String name) {
        return Identifier.of("neonpaws", "textures/" + name + ".png");
    }

    private static long millis() {
        return System.nanoTime() / 1_000_000L;
    }
}
