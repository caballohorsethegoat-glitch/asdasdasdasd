package com.dronmod.client;

import com.dronmod.DronMod;
import com.dronmod.ModEffects;
import com.dronmod.ModParticles;
import com.dronmod.entity.PetDroneEntity;
import com.dronmod.network.HealFlashPayload;
import com.dronmod.network.PetRequestPayload;
import com.dronmod.network.PetSyncPayload;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.particle.v1.ParticleFactoryRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.particle.FlameParticle;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactories;
import net.minecraft.client.util.InputUtil;
import net.minecraft.sound.SoundCategory;
import org.lwjgl.glfw.GLFW;
import com.dronmod.entity.DroneEntity;
import com.dronmod.network.EscapePayload;
import com.dronmod.network.LockPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.Entity;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

public class DronClient implements ClientModInitializer {
    private static final float PRESS_GAIN = 0.07f;   // cuanto sube la barra por cada ESPACIO
    private static final float DECAY = 0.004f;       // cuanto baja sola por tick

    // chispas que salen de la tecla al pulsar: {x, y, vx, vy, nacimientoMs}
    private static final List<float[]> sparks = new ArrayList<>();
    private static long lastSparkPress = 0;
    private static KeyBinding petsKey;

    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(DronMod.DRON, DroneRenderer::new);
        EntityRendererRegistry.register(DronMod.PET_DRONE, PetDroneRenderer::new);
        BlockEntityRendererFactories.register(com.dronmod.ModBlocks.DRONE_BE, DroneBlockRenderer::new);
        ParticleFactoryRegistry.getInstance().register(ModParticles.PURPLE_FLAME, FlameParticle.Factory::new);
        ParticleFactoryRegistry.getInstance().register(ModParticles.NONE, (parameters, world, x, y, z, vx, vy, vz) -> null);
        DroneBlockRenderer.registerItems();

        petsKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.dronmod.pets",
                InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_M, "key.categories.dronmod"));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (petsKey.wasPressed()) {
                if (client.player != null && client.currentScreen == null) {
                    ClientPlayNetworking.send(new PetRequestPayload(""));
                }
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(PetSyncPayload.ID, (payload, context) ->
                context.client().execute(() -> {
                    MinecraftClient mc = MinecraftClient.getInstance();
                    if (mc.currentScreen instanceof PetScreen ps) ps.update(payload);
                    else mc.setScreen(new PetScreen(payload));
                }));
        ClientPlayNetworking.registerGlobalReceiver(HealFlashPayload.ID, (payload, context) ->
                context.client().execute(() -> HealFlash.startMs = System.currentTimeMillis()));
        PetDroneEntity.clientTickHook = pet -> {
            if (!pet.soundStarted && pet.getKind() == 0 && pet.age > 1) {
                pet.soundStarted = true;
                MinecraftClient.getInstance().getSoundManager().play(new RotorSoundInstance(pet, 0.45f, SoundCategory.NEUTRAL));
            }
        };

        DroneEntity.clientTickHook = drone -> {
            if (!drone.soundStarted) {
                drone.soundStarted = true;
                MinecraftClient.getInstance().getSoundManager().play(new RotorSoundInstance(drone, 1.2f, SoundCategory.HOSTILE));
            }
        };
        // el cliente le dice a los callbacks de ataque/uso si estas agarrado (cancela al instante)
        DroneEntity.clientLockedHook = () -> DroneClientState.active;

        ClientPlayNetworking.registerGlobalReceiver(LockPayload.ID, (payload, context) ->
                context.client().execute(() -> {
                    if (payload.active()) {
                        boolean was = DroneClientState.active;
                        DroneClientState.start(payload.droneId());
                        if (!was) MinecraftClient.getInstance().getSoundManager().play(new StaticSoundInstance());
                    } else {
                        DroneClientState.stop();
                    }
                }));

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> DroneClientState.stop());
        ClientTickEvents.END_CLIENT_TICK.register(DronClient::tickLock);
        HudRenderCallback.EVENT.register(DronClient::renderLockHud);
    }

    private static void tickLock(MinecraftClient client) {
        if (!DroneClientState.active || client.player == null || client.world == null) return;

        Entity drone = client.world.getEntityById(DroneClientState.droneId);
        if (drone == null || !drone.isAlive()) {
            if (++DroneClientState.missingTicks > 40) DroneClientState.stop();
            return;
        }
        DroneClientState.missingTicks = 0;

        // Obliga a mirar al dron
        Vec3d from = client.player.getEyePos();
        Vec3d to = drone.getPos().add(0, drone.getHeight() * 0.5, 0);
        double dx = to.x - from.x, dy = to.y - from.y, dz = to.z - from.z;
        float targetYaw = (float) (-MathHelper.atan2(dx, dz) * 180.0 / Math.PI);
        float targetPitch = (float) (-MathHelper.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * 180.0 / Math.PI);
        client.player.setYaw(client.player.getYaw() + MathHelper.wrapDegrees(targetYaw - client.player.getYaw()) * 0.4f);
        client.player.setPitch(MathHelper.clamp(client.player.getPitch()
                + (targetPitch - client.player.getPitch()) * 0.4f, -90.0f, 90.0f));

        // Cada pulsacion de ESPACIO llena la barra
        while (client.options.jumpKey.wasPressed()) {
            DroneClientState.progress += PRESS_GAIN;
            DroneClientState.lastPressMs = System.currentTimeMillis();
        }
        DroneClientState.progress = Math.max(0f, DroneClientState.progress - DECAY);

        if (DroneClientState.progress >= 1.0f) {
            ClientPlayNetworking.send(new EscapePayload());
            DroneClientState.stop();
        }
    }

    /** Rojo -> amarillo -> verde segun el progreso. */
    private static int barColor(float f) {
        int r, g;
        if (f < 0.5f) {
            r = 255;
            g = (int) (255 * (f / 0.5f));
        } else {
            r = (int) (255 * (1.0f - (f - 0.5f) / 0.5f));
            g = 255;
        }
        return 0xFF000000 | (r << 16) | (g << 8) | 0x30;
    }

    private static void edgeGlow(DrawContext ctx, int w, int h, int rgb, float strength, float size) {
        int n = (int) (Math.min(w, h) * size);
        for (int i = 0; i < n; i++) {
            float f = 1.0f - i / (float) n;
            int a = Math.max(0, Math.min(255, (int) (f * f * 200 * strength)));
            int col = (a << 24) | rgb;
            ctx.fill(0, i, w, i + 1, col);
            ctx.fill(0, h - 1 - i, w, h - i, col);
            ctx.fill(i, 0, i + 1, h, col);
            ctx.fill(w - 1 - i, 0, w - i, h, col);
        }
    }

    private static void renderLockHud(DrawContext ctx, net.minecraft.client.render.RenderTickCounter tickCounter) {
        MinecraftClient mc0 = MinecraftClient.getInstance();
        int w0 = mc0.getWindow().getScaledWidth();
        int h0 = mc0.getWindow().getScaledHeight();
        // curacion de la mascota: bordes verdes difuminados
        long sinceHeal = System.currentTimeMillis() - HealFlash.startMs;
        if (sinceHeal >= 0 && sinceHeal < 1400) {
            edgeGlow(ctx, w0, h0, 0x20D050, 1.0f - sinceHeal / 1400.0f, 0.2f);
        }
        // fuego morado: brillo morado abajo
        if (mc0.player != null && mc0.player.hasStatusEffect(ModEffects.PURPLE_BURN)) {
            float pulse = 0.6f + 0.4f * (float) Math.sin(System.currentTimeMillis() / 120.0);
            int n = h0 / 4;
            for (int i = 0; i < n; i++) {
                float f = 1.0f - i / (float) n;
                int a = (int) (f * f * 150 * pulse);
                ctx.fill(0, h0 - 1 - i, w0, h0 - i, (a << 24) | 0x8A2BE2);
            }
        }
        if (!DroneClientState.active) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        int w = mc.getWindow().getScaledWidth();
        int h = mc.getWindow().getScaledHeight();
        int cx = w / 2;

        long now = System.currentTimeMillis();
        float p = Math.max(0f, Math.min(1f, DroneClientState.progress));
        float danger = 1.0f - p;
        long sincePress = now - DroneClientState.lastPressMs;
        float flash = sincePress < 180 ? 1.0f - sincePress / 180.0f : 0.0f;

        // ---- combo (pulsaciones seguidas)
        if (DroneClientState.lastPressMs != seenPress) {
            seenPress = DroneClientState.lastPressMs;
            combo = (now - lastComboMs < 400) ? combo + 1 : 1;
            lastComboMs = now;
        }
        if (now - lastComboMs > 800) combo = 0;

        // ---- vineta roja que late (mas fuerte con peligro) + velo oscuro
        float pulse = 0.7f + 0.3f * (float) Math.sin(now / (150.0 + 200.0 * p));
        edgeGlow(ctx, w, h, 0xC80000, (0.55f + 0.45f * danger) * pulse * (1.0f - 0.35f * flash), 0.26f + 0.12f * danger);
        ctx.fill(0, 0, w, h, 0x26180008);
        // lineas de escaneo (aspecto de señal hackeada)
        for (int yy = (int) ((now / 60) % 4); yy < h; yy += 4) ctx.fill(0, yy, w, yy + 1, 0x16000000);
        // fallos de señal aleatorios
        Random g = new Random(now / 90);
        if (danger > 0.25f) {
            for (int i = 0; i < 2; i++) {
                int gy = g.nextInt(h), gh = 1 + g.nextInt(4), gx = g.nextInt(w / 2), gw = w / 4 + g.nextInt(w / 3);
                ctx.fill(gx, gy, gx + gw, gy + gh, 0x40FF2020);
            }
        }

        // ---- temblor de la interfaz
        Random rnd = new Random(now / 40);
        float amp = danger * 2.2f + flash * 2.0f;
        ctx.getMatrices().push();
        ctx.getMatrices().translate((rnd.nextFloat() * 2 - 1) * amp, (rnd.nextFloat() * 2 - 1) * amp, 0);

        // ---- titulo arriba
        int titleCol = ((now / 220) % 2 == 0) ? 0xFF4040 : 0xFF8080;
        ctx.getMatrices().push();
        ctx.getMatrices().translate(cx, h / 5.0f, 0);
        float ts = 1.8f + 0.08f * (float) Math.sin(now / 140.0);
        ctx.getMatrices().scale(ts, ts, 1.0f);
        ctx.drawCenteredTextWithShadow(mc.textRenderer, Text.literal("¡EL DRON TE ATRAPÓ!").formatted(net.minecraft.util.Formatting.BOLD), 0, 0, titleCol);
        ctx.getMatrices().pop();
        String msg = p < 0.3f ? "Machaca ESPACIO lo más rápido que puedas" : (p < 0.7f ? "¡No pares, vas bien!" : "¡Casi libre, sigue!");
        ctx.drawCenteredTextWithShadow(mc.textRenderer, Text.literal(msg), cx, h / 5 + 20, p < 0.7f ? 0xFFD0D0 : 0x90FF90);

        // ---- tecla ESPACIO grande
        int keyW = 120, keyH = 24;
        int x = cx - keyW / 2;
        int y = h / 2 + 22;
        long period = (long) (230 + 280 * p);
        boolean down = sincePress < 140 || (now / period) % 2 == 0;
        int off = down ? 3 : 0;

        // brillo detras de la tecla
        for (int i = 0; i < 8; i++) {
            int a = (int) ((0.06f + 0.10f * flash) * (8 - i) * 255 / 8f);
            ctx.fill(x - i * 2, y - i * 2, x + keyW + i * 2, y + keyH + 3 + i * 2, (a << 24) | 0xFFFFFF);
        }
        // onda al pulsar
        if (sincePress < 320) {
            float tt = sincePress / 320.0f;
            int grow = (int) (tt * 30);
            int rc = ((int) ((1.0f - tt) * 220) << 24) | 0xFFFFFF;
            int x1 = x - grow, y1 = y - grow, x2 = x + keyW + grow, y2 = y + keyH + grow;
            ctx.fill(x1, y1, x2, y1 + 2, rc);
            ctx.fill(x1, y2 - 2, x2, y2, rc);
            ctx.fill(x1, y1, x1 + 2, y2, rc);
            ctx.fill(x2 - 2, y1, x2, y2, rc);
        }
        ctx.fill(x - 1, y + 3, x + keyW + 1, y + keyH + 4, 0xFF111111);
        ctx.fill(x, y + off, x + keyW, y + off + keyH, down ? 0xFFB0B0B0 : 0xFFEFEFEF);
        ctx.fill(x, y + off, x + keyW, y + off + 1, 0xFFFFFFFF);
        ctx.fill(x, y + off + keyH - 2, x + keyW, y + off + keyH, 0xFF858585);
        Text label = Text.literal("ESPACIO");
        ctx.drawText(mc.textRenderer, label, cx - mc.textRenderer.getWidth(label) / 2, y + off + 8, 0xFF202020, false);
        // flechas que indican "machaca"
        boolean blink = (now / 180) % 2 == 0;
        int ac = blink ? 0xFFFFFF : 0xAAAAAA;
        ctx.drawTextWithShadow(mc.textRenderer, Text.literal("»»"), x - 22 - (blink ? 2 : 0), y + 8, ac);
        ctx.drawTextWithShadow(mc.textRenderer, Text.literal("««"), x + keyW + 8 + (blink ? 2 : 0), y + 8, ac);

        // combo
        if (combo >= 3) {
            float cs = 1.1f + 0.04f * Math.min(combo, 20) + 0.35f * flash;
            ctx.getMatrices().push();
            ctx.getMatrices().translate(cx, y + keyH + 12, 0);
            ctx.getMatrices().scale(cs, cs, 1.0f);
            ctx.drawCenteredTextWithShadow(mc.textRenderer, Text.literal("¡x" + combo + "!"), 0, 0, combo >= 10 ? 0xFFAA00 : 0xFFE066);
            ctx.getMatrices().pop();
        }

        // chispas al pulsar
        if (DroneClientState.lastPressMs != lastSparkPress) {
            lastSparkPress = DroneClientState.lastPressMs;
            for (int i = 0; i < 14; i++) {
                double ang = rnd.nextDouble() * Math.PI * 2;
                float sp = 40 + rnd.nextFloat() * 100;
                sparks.add(new float[]{cx + (rnd.nextFloat() - 0.5f) * keyW, y + keyH / 2.0f,
                        (float) Math.cos(ang) * sp, (float) Math.sin(ang) * sp - 40, now});
            }
        }
        for (Iterator<float[]> it = sparks.iterator(); it.hasNext(); ) {
            float[] sp = it.next();
            float age = (now - sp[4]);
            if (age > 650) {
                it.remove();
                continue;
            }
            float sec = age / 1000.0f;
            int sx = (int) (sp[0] + sp[2] * sec);
            int sy = (int) (sp[1] + sp[3] * sec + 140 * sec * sec);
            int a = (int) ((1.0f - age / 650.0f) * 255);
            int size = age < 300 ? 3 : 2;
            ctx.fill(sx, sy, sx + size, sy + size, (a << 24) | 0xFFD040);
        }

        // ---- barra segmentada con brillo y mini-dron que avanza hacia LIBRE
        int segs = 20, segW = 10, gap = 1;
        int bw = segs * (segW + gap) - gap, bh = 12;
        int bx = cx - bw / 2;
        int by = y + keyH + 40;
        ctx.fill(bx - 2, by - 2, bx + bw + 2, by + bh + 2, flash > 0.3f ? 0xFFFFFF88 : 0xFFFFFFFF);
        ctx.fill(bx - 1, by - 1, bx + bw + 1, by + bh + 1, 0xFF000000);
        float filled = p * segs;
        for (int i = 0; i < segs; i++) {
            int sx = bx + i * (segW + gap);
            float f = Math.max(0f, Math.min(1f, filled - i));
            ctx.fill(sx, by, sx + segW, by + bh, 0xFF1C1C1C);
            if (f > 0f) {
                int fw = Math.max(1, (int) (segW * f));
                ctx.fill(sx, by, sx + fw, by + bh, barColor(i / (float) segs));
                ctx.fill(sx, by, sx + fw, by + 3, 0x55FFFFFF);
            }
        }
        if (flash > 0) ctx.fill(bx, by, bx + bw, by + bh, ((int) (flash * 90) << 24) | 0xFFFFFF);
        // mini dron (marcador)
        int mx = bx + (int) (bw * p);
        int my = by - 9 + (int) (Math.sin(now / 90.0) * 1.5);
        ctx.fill(mx - 5, my + 3, mx + 6, my + 6, 0xFF222222);
        ctx.fill(mx - 2, my + 1, mx + 3, my + 4, 0xFF166089);
        ctx.fill(mx - 7, my, mx - 3, my + 1, (now / 60) % 2 == 0 ? 0xFFDDDDDD : 0xFF777777);
        ctx.fill(mx + 4, my, mx + 8, my + 1, (now / 60) % 2 == 0 ? 0xFF777777 : 0xFFDDDDDD);
        ctx.drawTextWithShadow(mc.textRenderer, Text.literal("ATRAPADO"), bx, by + bh + 5, 0xFF7070);
        Text libre = Text.literal("LIBRE");
        ctx.drawTextWithShadow(mc.textRenderer, libre, bx + bw - mc.textRenderer.getWidth(libre), by + bh + 5, 0x70FF70);
        ctx.drawCenteredTextWithShadow(mc.textRenderer, Text.literal((int) (p * 100) + "%"), cx, by + bh + 5, 0xFFFFFF);

        ctx.getMatrices().pop();
    }

    private static int combo = 0;
    private static long lastComboMs = 0;
    private static long seenPress = 0;
}
