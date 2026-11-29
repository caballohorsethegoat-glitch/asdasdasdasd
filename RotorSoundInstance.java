package com.dronmod.client;

import com.dronmod.ModSounds;
import com.dronmod.entity.DroneEntity;
import net.minecraft.client.sound.MovingSoundInstance;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.sound.SoundCategory;

/** Sonido de aspas en bucle que sigue al dron. Mas grave si tiene las aspas rotas. */
public class RotorSoundInstance extends MovingSoundInstance {
    private final Entity entity;

    public RotorSoundInstance(Entity entity, float volume, SoundCategory category) {
        super(ModSounds.DRONE_LOOP, category, SoundInstance.createRandom());
        this.entity = entity;
        this.repeat = true;
        this.repeatDelay = 0;
        this.volume = volume;
        this.pitch = 1.0f;
        this.x = entity.getX();
        this.y = entity.getY();
        this.z = entity.getZ();
    }

    @Override
    public void tick() {
        if (entity.isRemoved() || (entity instanceof LivingEntity le && !le.isAlive())) {
            setDone();
            return;
        }
        this.x = entity.getX();
        this.y = entity.getY();
        this.z = entity.getZ();
        this.pitch = (entity instanceof DroneEntity d && d.isWingsBroken()) ? 0.6f : 1.0f;
    }
}
