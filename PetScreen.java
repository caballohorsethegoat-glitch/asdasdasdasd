package com.dronmod.client;

import com.dronmod.network.PetActionPayload;
import com.dronmod.network.PetRequestPayload;
import com.dronmod.network.PetSyncPayload;
import com.dronmod.pets.PetRecord;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;

/** Menu COMPAÑEROS (morado): lista a la izquierda, vista 3D y ajustes a la derecha. */
public class PetScreen extends Screen {
    private static final Gson GSON = new Gson();
    private static final int[] COLORS = {
            0x166089, 0x42A5F5, 0x3F51B5, 0xAB47BC, 0xEC407A, 0xEF5350, 0xFF7043, 0xFFCA28,
            0x9CCC65, 0x66BB6A, 0x26A69A, 0xFFFFFF, 0xBDBDBD, 0x616161, 0x8D6E63, 0x212121};
    private static final int PW = 330, PH = 216;

    // paleta morada
    private static final int BG = 0xF21A0B2E, BORDER = 0xFFA66BFF, TITLE = 0xFF5B2A9E, ROW = 0xFF2A1248,
            ROW_HOVER = 0xFF3D1D6B, ROW_SEL = 0xFF5B2A9E, BTN = 0xFF6A32B8, BTN_HOVER = 0xFF8A4DE0, BTN_OFF = 0xFF3A2A55,
            BOX = 0xFF120824;

    private static final class Btn {
        int x, y, w, h;
        String label;
        Runnable action;
        boolean enabled = true;

        boolean hit(double mx, double my) {
            return enabled && mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private String target = "";
    private String targetName = "";
    private boolean admin = false;
    private List<PetRecord> pets = new ArrayList<>();
    private final List<String[]> players = new ArrayList<>();
    private String selectedId = null;
    private TextFieldWidget nameField;
    private String keepName = null;
    private final List<Btn> buttons = new ArrayList<>();
    private final long openMs = System.currentTimeMillis();
    private static final float SIZE = 0.62f;   // tamaño del menu
    private float curScale = SIZE;

    public PetScreen(PetSyncPayload data) {
        super(Text.literal("Compañeros"));
        load(data);
    }

    private void load(PetSyncPayload d) {
        target = d.target();
        targetName = d.targetName();
        admin = d.admin();
        try {
            List<PetRecord> l = GSON.fromJson(d.petsJson(), new TypeToken<List<PetRecord>>() {
            }.getType());
            pets = l == null ? new ArrayList<>() : l;
        } catch (Exception e) {
            pets = new ArrayList<>();
        }
        players.clear();
        for (String line : d.players().split("\n")) {
            String[] parts = line.split("\t");
            if (parts.length == 2) players.add(parts);
        }
        boolean found = false;
        for (PetRecord r : pets) if (r.id.equals(selectedId)) found = true;
        if (!found) selectedId = pets.isEmpty() ? null : pets.get(0).id;
    }

    public void update(PetSyncPayload d) {
        load(d);
        keepName = null;
        clearAndInit();
    }

    private PetRecord selected() {
        for (PetRecord r : pets) if (r.id.equals(selectedId)) return r;
        return null;
    }

    private int left() {
        return (width - PW) / 2;
    }

    private int top() {
        return (height - PH) / 2;
    }

    private void act(String action, String petId, String arg, int num) {
        ClientPlayNetworking.send(new PetActionPayload(action, target, petId, arg, num));
    }

    private void addBtn(int x, int y, int w, int h, String label, boolean enabled, Runnable r) {
        Btn b = new Btn();
        b.x = x;
        b.y = y;
        b.w = w;
        b.h = h;
        b.label = label;
        b.enabled = enabled;
        b.action = r;
        buttons.add(b);
    }

    @Override
    protected void init() {
        buttons.clear();
        int x = left(), y = top();
        PetRecord sel = selected();

        if (admin) {
            addBtn(x + 10, y + 34, 128, 16, "Jugador: " + targetName + " >", true, () -> {
                if (players.isEmpty()) return;
                int idx = 0;
                for (int i = 0; i < players.size(); i++) if (players.get(i)[0].equals(target)) idx = i;
                ClientPlayNetworking.send(new PetRequestPayload(players.get((idx + 1) % players.size())[0]));
            });
            addBtn(x + 10, y + PH - 40, 62, 16, "+ Dron", true, () -> act("add", "", "dron", 0));
            addBtn(x + 76, y + PH - 40, 62, 16, "+ Caldito", true, () -> act("add", "", "caldito", 0));
            addBtn(x + 10, y + PH - 20, 128, 16, "Quitar seleccionado", sel != null, () -> {
                if (selectedId != null) act("remove", selectedId, "", 0);
            });
        }

        if (sel != null) {
            nameField = new TextFieldWidget(textRenderer, x + 160, y + 138, 106, 16, Text.literal("Nombre"));
            nameField.setMaxLength(24);
            nameField.setText(keepName != null ? keepName : sel.name);
            addDrawableChild(nameField);
            addBtn(x + 270, y + 138, 50, 16, "Guardar", true, () -> {
                String n = nameField.getText().trim();
                if (!n.isEmpty()) act("rename", selectedId, n, 0);
            });
            addBtn(x + 160, y + PH - 22, 160, 16, sel.active ? "Desactivar" : "Activar", true,
                    () -> act("toggle", selectedId, "", 0));
        } else {
            nameField = null;
        }
    }

    private int listTop() {
        return top() + (admin ? 56 : 38);
    }

    private int swatchX(int i) {
        return left() + 160 + (i % 8) * 20;
    }

    private int swatchY(int i) {
        return top() + 172 + (i / 8) * 16;
    }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        // el fondo se dibuja en render() para poder animar el panel
    }

    private void drawPreview(DrawContext ctx, PetRecord sel, int cx, int cy, float grow) {
        MatrixStack m = ctx.getMatrices();
        m.push();
        m.translate(cx, cy, 300);
        boolean caldito = "caldito".equals(sel.type);
        float s = (caldito ? 78f : 56f) * grow;
        m.scale(s, -s, s);
        m.multiply(new Quaternionf().rotationX(0.35f));
        m.multiply(new Quaternionf().rotationY((float) Math.toRadians((System.currentTimeMillis() / 18.0) % 360.0)));
        m.translate(0.0f, caldito ? -0.5f : -0.35f, caldito ? 0.0f : -0.1f);
        Identifier tex = caldito ? PetTextures.CALDITO : PetTextures.get(sel.color);
        RenderSystem.enableDepthTest();
        VertexConsumerProvider.Immediate vcp = ctx.getVertexConsumers();
        VertexConsumer vc = vcp.getBuffer(RenderLayer.getEntityCutoutNoCull(tex));
        BakedDroneModel.renderStatic(caldito ? 1 : 0, m, vc, 0xF000F0, OverlayTexture.DEFAULT_UV, 0xFFFFFFFF);
        ctx.draw();
        m.pop();
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        float t = Math.min(1.0f, (System.currentTimeMillis() - openMs) / 320.0f);
        float ease = 1.0f - (1.0f - t) * (1.0f - t) * (1.0f - t);

        // fondo oscuro morado (sin desenfoque)
        ctx.fill(0, 0, width, height, ((int) (ease * 170) << 24) | 0x0A0414);

        int x = left(), y = top();
        // el raton se convierte al espacio del panel (que esta escalado)
        mouseX = (int) ((mouseX - width / 2.0) / curScale + width / 2.0);
        mouseY = (int) ((mouseY - height / 2.0) / curScale + height / 2.0);
        MatrixStack ms = ctx.getMatrices();
        ms.push();
        // animacion de acercamiento: el panel crece desde el centro
        float sc = (0.78f + 0.22f * ease) * SIZE;
        curScale = sc;
        ms.translate(width / 2.0f, height / 2.0f, 0);
        ms.scale(sc, sc, 1.0f);
        ms.translate(-width / 2.0f, -height / 2.0f, 0);

        // panel
        ctx.fill(x - 2, y - 2, x + PW + 2, y + PH + 2, BORDER);
        ctx.fill(x, y, x + PW, y + PH, BG);
        ctx.fill(x, y, x + PW, y + 24, TITLE);
        ctx.fill(x, y + 24, x + PW, y + 25, BORDER);
        ms.push();
        ms.translate(width / 2.0f, y + 6, 0);
        ms.scale(1.4f, 1.4f, 1.0f);
        ctx.drawCenteredTextWithShadow(textRenderer, Text.literal("COMPAÑEROS").formatted(Formatting.BOLD), 0, 0, 0xFFFFFF);
        ms.pop();

        // ---- lista (izquierda)
        ctx.fill(x + 8, y + 30, x + 142, y + PH - 6, BOX);
        if (!admin) ctx.drawTextWithShadow(textRenderer, Text.literal("Tus compañeros"), x + 12, y + 33, 0xC8A0FF);
        int ly = listTop();
        for (int i = 0; i < Math.min(5, pets.size()); i++) {
            PetRecord r = pets.get(i);
            int ry = ly + i * 24;
            boolean hover = mouseX >= x + 10 && mouseX < x + 140 && mouseY >= ry && mouseY < ry + 22;
            boolean selRow = r.id.equals(selectedId);
            ctx.fill(x + 10, ry, x + 140, ry + 22, selRow ? ROW_SEL : (hover ? ROW_HOVER : ROW));
            if (selRow) ctx.fill(x + 10, ry, x + 12, ry + 22, BORDER);
            int dot = "caldito".equals(r.type) ? 0xFFE0B0FF : (0xFF000000 | r.color);
            ctx.fill(x + 16, ry + 6, x + 26, ry + 16, 0xFF000000);
            ctx.fill(x + 17, ry + 7, x + 25, ry + 15, dot);
            String nm = r.name.length() > 13 ? r.name.substring(0, 13) + "…" : r.name;
            ctx.drawTextWithShadow(textRenderer, Text.literal(nm), x + 32, ry + 3, 0xFFFFFF);
            ctx.drawTextWithShadow(textRenderer, Text.literal(r.active ? "Activo" : "Inactivo").formatted(r.active ? Formatting.GREEN : Formatting.GRAY),
                    x + 32, ry + 12, 0xFFFFFF);
        }
        if (pets.isEmpty()) {
            ctx.drawTextWithShadow(textRenderer, Text.literal("Aún no tienes compañeros."), x + 14, ly + 4, 0xFFFFFF);
            ctx.drawTextWithShadow(textRenderer, Text.literal("Coloca un dron hackeado"), x + 14, ly + 20, 0xC8A0FF);
            ctx.drawTextWithShadow(textRenderer, Text.literal("y dale clic derecho con"), x + 14, ly + 31, 0xC8A0FF);
            ctx.drawTextWithShadow(textRenderer, Text.literal("una batería de dron."), x + 14, ly + 42, 0xC8A0FF);
        }

        // ---- panel derecho
        PetRecord sel = selected();
        if (sel != null) {
            boolean caldito = "caldito".equals(sel.type);
            ctx.fill(x + 150, y + 30, x + 322, y + 126, BOX);
            ctx.fill(x + 150, y + 30, x + 322, y + 31, BORDER);
            drawPreview(ctx, sel, x + 236, y + 98, 0.45f + 0.55f * ease);
            ctx.drawTextWithShadow(textRenderer, Text.literal("Nombre"), x + 160, y + 128, 0xC8A0FF);
            ctx.drawTextWithShadow(textRenderer, Text.literal("Color"), x + 160, y + 160, 0xC8A0FF);
            if (caldito) {
                ctx.drawTextWithShadow(textRenderer, Text.literal("El color de Caldito está bloqueado"), x + 160, y + 174, 0xAA88CC);
                ctx.drawTextWithShadow(textRenderer, Text.literal("Infunde miedo a quien golpeas"), x + 160, y + 188, 0xE0B0FF);
            } else {
                for (int i = 0; i < COLORS.length; i++) {
                    int sx = swatchX(i), sy = swatchY(i);
                    boolean cur = (sel.color & 0xFFFFFF) == COLORS[i];
                    ctx.fill(sx - 1, sy - 1, sx + 15, sy + 13, cur ? 0xFFFFFFFF : 0xFF000000);
                    ctx.fill(sx, sy, sx + 14, sy + 12, 0xFF000000 | COLORS[i]);
                }
            }
        }

        // ---- botones propios (morados)
        for (Btn b : buttons) {
            boolean hover = b.hit(mouseX, mouseY);
            ctx.fill(b.x - 1, b.y - 1, b.x + b.w + 1, b.y + b.h + 1, b.enabled ? BORDER : 0xFF2A1F40);
            ctx.fill(b.x, b.y, b.x + b.w, b.y + b.h, !b.enabled ? BTN_OFF : (hover ? BTN_HOVER : BTN));
            int tw = textRenderer.getWidth(b.label);
            ctx.drawTextWithShadow(textRenderer, Text.literal(b.label), b.x + (b.w - tw) / 2, b.y + (b.h - 8) / 2,
                    b.enabled ? 0xFFFFFF : 0x808080);
        }

        super.render(ctx, mouseX, mouseY, delta); // campo de texto
        ms.pop();
    }

    @Override
    public boolean mouseClicked(double mx0, double my0, int button) {
        double mx = (mx0 - width / 2.0) / curScale + width / 2.0;
        double my = (my0 - height / 2.0) / curScale + height / 2.0;
        if (button == 0) {
            for (Btn b : buttons) {
                if (b.hit(mx, my)) {
                    b.action.run();
                    return true;
                }
            }
            int x = left();
            int ly = listTop();
            for (int i = 0; i < Math.min(5, pets.size()); i++) {
                int ry = ly + i * 24;
                if (mx >= x + 10 && mx < x + 140 && my >= ry && my < ry + 22) {
                    selectedId = pets.get(i).id;
                    keepName = null;
                    clearAndInit();
                    return true;
                }
            }
            PetRecord sel = selected();
            if (sel != null && !"caldito".equals(sel.type)) {
                for (int i = 0; i < COLORS.length; i++) {
                    int sx = swatchX(i), sy = swatchY(i);
                    if (mx >= sx && mx < sx + 14 && my >= sy && my < sy + 12) {
                        keepName = nameField != null ? nameField.getText() : null;
                        act("color", selectedId, "", COLORS[i]);
                        return true;
                    }
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
