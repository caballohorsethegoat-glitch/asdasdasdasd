package com.dronmod.client;

import com.dronmod.entity.DroneEntity;
import com.dronmod.entity.PetDroneEntity;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.entity.model.EntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Modelos horneados desde Blockbench (dron y caldito). Las helices del dron giran; si estan rotas se paran.
 * kind 0 = dron, kind 1 = caldito.
 */
public class BakedDroneModel<T extends LivingEntity> extends EntityModel<T> {
    private static final String[] DATA = {"/assets/dronmod/models/dron_quads.json", "/assets/dronmod/models/caldito_quads.json"};

    public static final class Bone {
        float px, py, pz;
        float[][] quads;
    }

    /** Animacion de Blockbench: por hueso, listas de {tiempo, x, y, z} para posicion (px), rotacion (grados) y escala. */
    public static final class Anim {
        float length;
        final Map<String, float[][][]> bones = new HashMap<>(); // [0]=pos [1]=rot [2]=scale
    }

    private static final Map<Integer, Map<String, Bone>> CACHE = new HashMap<>();
    private static final Map<Integer, Anim> ANIMS = new HashMap<>();

    public static synchronized Anim anim(int kind) {
        load(kind);
        return ANIMS.get(kind);
    }

    private static float[][] keys(JsonArray arr) {
        float[][] r = new float[arr.size()][4];
        for (int i = 0; i < arr.size(); i++) {
            JsonArray k = arr.get(i).getAsJsonArray();
            for (int j = 0; j < 4; j++) r[i][j] = k.get(j).getAsFloat();
        }
        return r;
    }

    private static float[] sample(float[][] k, float t, float def) {
        if (k.length == 0) return new float[]{def, def, def};
        if (t <= k[0][0]) return new float[]{k[0][1], k[0][2], k[0][3]};
        for (int i = 0; i < k.length - 1; i++) {
            if (t <= k[i + 1][0]) {
                float f = (t - k[i][0]) / Math.max(1e-5f, k[i + 1][0] - k[i][0]);
                return new float[]{k[i][1] + (k[i + 1][1] - k[i][1]) * f,
                        k[i][2] + (k[i + 1][2] - k[i][2]) * f, k[i][3] + (k[i + 1][3] - k[i][3]) * f};
            }
        }
        float[] l = k[k.length - 1];
        return new float[]{l[1], l[2], l[3]};
    }

    public static synchronized Map<String, Bone> load(int kind) {
        Map<String, Bone> cached = CACHE.get(kind);
        if (cached != null) return cached;
        Map<String, Bone> bones = new LinkedHashMap<>();
        try (InputStream in = BakedDroneModel.class.getResourceAsStream(DATA[kind])) {
            if (in == null) throw new IllegalStateException("No se encontro " + DATA[kind]);
            JsonObject root = new Gson().fromJson(new InputStreamReader(in), JsonObject.class);
            for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("bones").entrySet()) {
                JsonObject o = e.getValue().getAsJsonObject();
                Bone bone = new Bone();
                JsonArray pv = o.getAsJsonArray("pivot");
                bone.px = pv.get(0).getAsFloat();
                bone.py = pv.get(1).getAsFloat();
                bone.pz = pv.get(2).getAsFloat();
                JsonArray qs = o.getAsJsonArray("quads");
                bone.quads = new float[qs.size()][];
                for (int i = 0; i < qs.size(); i++) {
                    JsonArray q = qs.get(i).getAsJsonArray();
                    float[] arr = new float[q.size()];
                    for (int j = 0; j < arr.length; j++) arr[j] = q.get(j).getAsFloat();
                    bone.quads[i] = arr;
                }
                bones.put(e.getKey(), bone);
            }
            JsonObject an = root.has("anim") ? root.getAsJsonObject("anim") : null;
            if (an != null) {
                Anim a = new Anim();
                a.length = an.get("length").getAsFloat();
                for (Map.Entry<String, JsonElement> e : an.getAsJsonObject("bones").entrySet()) {
                    JsonObject b = e.getValue().getAsJsonObject();
                    a.bones.put(e.getKey(), new float[][][]{keys(b.getAsJsonArray("pos")),
                            keys(b.getAsJsonArray("rot")), keys(b.getAsJsonArray("scale"))});
                }
                ANIMS.put(kind, a);
            }
        } catch (Exception ex) {
            throw new RuntimeException("Error cargando el modelo " + DATA[kind], ex);
        }
        CACHE.put(kind, bones);
        return bones;
    }

    private final float scale;
    private int kind = 0;
    private float bodyOffsetY = 0f;
    private float tilt = 0f;
    private final float[] spins = new float[8];
    /** hueso -> {px,py,pz, rotX, sx,sy,sz} (animacion de caminar) o null si esta quieto */
    private Map<String, float[]> pose = null;

    public BakedDroneModel() {
        this(1.0f);
    }

    public BakedDroneModel(float scale) {
        super();
        this.scale = scale;
    }

    @Override
    public void setAngles(T entity, float limbAngle, float limbDistance,
                          float animationProgress, float headYaw, float headPitch) {
        kind = entity instanceof PetDroneEntity p ? p.getKind() : 0;
        boolean broken = entity instanceof DroneEntity d && d.isWingsBroken();
        float spin = broken ? 0f : animationProgress * 1.3f;
        int i = 0;
        for (String key : load(kind).keySet()) {
            if (key.startsWith("prop_")) spins[i % 8] = (i++ % 2 == 0) ? spin : -spin;
        }
        bodyOffsetY = broken ? 0f : (float) Math.sin(animationProgress * 0.15f) * (kind == 1 ? 0.03f : 0.02f);
        tilt = broken ? 0.3f : 0f;

        // caldito: animacion "caminar" de Blockbench mientras se mueve
        pose = null;
        Anim an = anim(kind);
        if (kind == 1 && an != null && limbDistance > 0.02f) {
            float t = (animationProgress / 20.0f) % an.length;
            Map<String, float[]> m = new HashMap<>();
            for (Map.Entry<String, float[][][]> e : an.bones.entrySet()) {
                float[] ps = sample(e.getValue()[0], t, 0f);
                float[] rt = sample(e.getValue()[1], t, 0f);
                float[] sc = sample(e.getValue()[2], t, 1f);
                m.put(e.getKey(), new float[]{ps[0] / 16f, ps[1] / 16f, ps[2] / 16f, (float) Math.toRadians(rt[0]), sc[0], sc[1], sc[2]});
            }
            pose = m;
        }
    }

    @Override
    public void render(MatrixStack matrices, VertexConsumer vertices, int light, int overlay, int color) {
        // deshace el scale(-1,-1,1) + translate(0,-1.501,0) del LivingEntityRenderer (nuestros datos son Y hacia arriba)
        matrices.push();
        matrices.translate(0.0f, 1.501f, 0.0f);
        matrices.scale(-1.0f, -1.0f, 1.0f);
        float s = kind == 1 ? 0.92f : scale; // Caldito mide exactamente un bloque (1x1x1)
        matrices.scale(s, s, s);
        if (tilt != 0f) {
            matrices.translate(0.0f, 0.3f, 0.0f);
            matrices.multiply(new Quaternionf().rotationZ(tilt));
            matrices.translate(0.0f, -0.3f, 0.0f);
        }
        draw(load(kind), matrices, vertices, light, overlay, color, bodyOffsetY, spins, pose);
        matrices.pop();
    }

    /** Dibujo para bloques/items/menu (sin la transformacion de LivingEntityRenderer). */
    public static void renderStatic(int kind, MatrixStack matrices, VertexConsumer vertices, int light, int overlay, int color) {
        draw(load(kind), matrices, vertices, light, overlay, color, 0f, new float[8], null);
    }

    private static void draw(Map<String, Bone> bones, MatrixStack matrices, VertexConsumer vertices, int light, int overlay,
                             int color, float bodyOffsetY, float[] spins, Map<String, float[]> pose) {
        int pi = 0;
        for (Map.Entry<String, Bone> en : bones.entrySet()) {
            Bone bone = en.getValue();
            float rot = 0f;
            if (en.getKey().startsWith("prop_")) rot = spins[pi++ % 8];
            matrices.push();
            matrices.translate(0.0f, bodyOffsetY, 0.0f);
            float[] pz = pose == null ? null : pose.get(en.getKey());
            if (pz != null) {
                matrices.translate(pz[0], pz[1], pz[2]);
                matrices.translate(bone.px, bone.py, bone.pz);
                matrices.multiply(new Quaternionf().rotationX(pz[3]));
                matrices.scale(pz[4], pz[5], pz[6]);
                matrices.translate(-bone.px, -bone.py, -bone.pz);
            }
            if (rot != 0.0f) {
                matrices.translate(bone.px, bone.py, bone.pz);
                matrices.multiply(new Quaternionf().rotationY(rot));
                matrices.translate(-bone.px, -bone.py, -bone.pz);
            }
            MatrixStack.Entry entry = matrices.peek();
            Vector3f pos = new Vector3f();
            Vector3f nor = new Vector3f();
            for (float[] q : bone.quads) {
                entry.transformNormal(q[20], q[21], q[22], nor);
                for (int v = 0; v < 4; v++) {
                    int o = v * 5;
                    entry.getPositionMatrix().transformPosition(q[o], q[o + 1], q[o + 2], pos);
                    vertices.vertex(pos.x, pos.y, pos.z, color, q[o + 3], q[o + 4], overlay, light,
                            nor.x, nor.y, nor.z);
                }
            }
            matrices.pop();
        }
    }
}
