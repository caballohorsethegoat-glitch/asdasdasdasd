package com.dronmod.client;

import com.dronmod.DronMod;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/** Textura del dron bueno: solo se recolorea lo que es #166089 (cian); lo demas queda igual. */
public final class PetTextures {
    public static final int BASE_COLOR = 0x166089;
    private static final String PATH = "/assets/dronmod/textures/entity/dron_good.png";
    public static final Identifier BASE = DronMod.id("textures/entity/dron_good.png");
    public static final Identifier CALDITO = DronMod.id("textures/entity/caldito.png");
    private static final Map<Integer, Identifier> CACHE = new HashMap<>();

    private PetTextures() {
    }

    public static Identifier get(int rgb) {
        rgb &= 0xFFFFFF;
        if (rgb == BASE_COLOR) return BASE;
        Identifier id = CACHE.get(rgb);
        if (id == null) {
            id = make(rgb);
            CACHE.put(rgb, id);
        }
        return id;
    }

    private static Identifier make(int rgb) {
        try (InputStream in = PetTextures.class.getResourceAsStream(PATH)) {
            if (in == null) return BASE;
            BufferedImage img = ImageIO.read(in);
            for (int y = 0; y < img.getHeight(); y++) {
                for (int x = 0; x < img.getWidth(); x++) {
                    int p = img.getRGB(x, y);
                    if ((p >>> 24) == 255 && (p & 0xFFFFFF) == BASE_COLOR) {
                        img.setRGB(x, y, 0xFF000000 | rgb);
                    }
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(img, "png", out);
            NativeImage ni = NativeImage.read(new ByteArrayInputStream(out.toByteArray()));
            Identifier id = DronMod.id("dynamic/pet_" + Integer.toHexString(rgb));
            MinecraftClient.getInstance().getTextureManager().registerTexture(id, new NativeImageBackedTexture(ni));
            return id;
        } catch (Exception e) {
            return BASE;
        }
    }
}
