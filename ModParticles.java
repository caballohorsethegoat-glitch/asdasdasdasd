package com.dronmod;

import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.SimpleParticleType;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import org.joml.Vector3f;

public class ModParticles {
    public static final SimpleParticleType PURPLE_FLAME = Registry.register(
            Registries.PARTICLE_TYPE, DronMod.id("purple_flame"), FabricParticleTypes.simple());

    /** Particula invisible (para la zona de fuego en el suelo, que no debe llenar la pantalla de particulas). */
    public static final SimpleParticleType NONE = Registry.register(
            Registries.PARTICLE_TYPE, DronMod.id("none"), FabricParticleTypes.simple());

    public static final DustParticleEffect PURPLE_DUST = new DustParticleEffect(new Vector3f(0.6f, 0.15f, 1.0f), 1.2f);
    public static final DustParticleEffect GREEN_DUST = new DustParticleEffect(new Vector3f(0.2f, 1.0f, 0.4f), 1.0f);

    public static void init() {
    }
}
