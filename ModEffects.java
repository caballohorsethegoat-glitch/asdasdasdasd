package com.dronmod;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.math.Vec3d;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectCategory;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.world.ServerWorld;

public class ModEffects {
    public static final RegistryEntry<StatusEffect> PURPLE_BURN = Registry.registerReference(
            Registries.STATUS_EFFECT, DronMod.id("purple_burn"), new PurpleBurn());

    public static final RegistryEntry<StatusEffect> FEAR = Registry.registerReference(
            Registries.STATUS_EFFECT, DronMod.id("fear"), new Fear());

    /** Miedo: el afectado se queda paralizado (sin moverse, saltar ni atacar). */
    public static class Fear extends StatusEffect {
        public Fear() {
            super(StatusEffectCategory.HARMFUL, 0x6A0DAD);
            addAttributeModifier(EntityAttributes.GENERIC_MOVEMENT_SPEED, DronMod.id("fear_speed"), -1.0,
                    EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
            addAttributeModifier(EntityAttributes.GENERIC_FLYING_SPEED, DronMod.id("fear_flying"), -1.0,
                    EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
            addAttributeModifier(EntityAttributes.GENERIC_JUMP_STRENGTH, DronMod.id("fear_jump"), -1.0,
                    EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        }

        @Override
        public boolean canApplyUpdateEffect(int duration, int amplifier) {
            return true;
        }

        @Override
        public boolean applyUpdateEffect(LivingEntity entity, int amplifier) {
            if (entity.getWorld() instanceof ServerWorld sw) {
                if (entity instanceof MobEntity m) {
                    m.getNavigation().stop();
                    m.setTarget(null);
                }
                Vec3d v = entity.getVelocity();
                boolean still = entity.isOnGround() || entity.hasNoGravity();
                entity.setVelocity(0.0, still ? 0.0 : Math.min(0.0, v.y), 0.0);
                entity.velocityModified = true;
                if (entity.age % 10 == 0) {
                    sw.spawnParticles(ParticleTypes.SOUL, entity.getX(), entity.getY() + entity.getHeight() * 0.8, entity.getZ(),
                            1, entity.getWidth() * 0.2, 0.1, entity.getWidth() * 0.2, 0.01);
                }
            }
            return true;
        }
    }

    /** Fuego morado: quema (1 de dano por segundo) y suelta llamas moradas. */
    public static class PurpleBurn extends StatusEffect {
        public PurpleBurn() {
            super(StatusEffectCategory.HARMFUL, 0x9B30FF);
        }

        @Override
        public boolean canApplyUpdateEffect(int duration, int amplifier) {
            return duration % 5 == 0;
        }

        @Override
        public boolean applyUpdateEffect(LivingEntity entity, int amplifier) {
            if (entity.getWorld() instanceof ServerWorld sw) {
                // pocas llamas, solo sobre el cuerpo de la persona
                sw.spawnParticles(ModParticles.PURPLE_FLAME, entity.getX(), entity.getY() + entity.getHeight() * 0.5, entity.getZ(),
                        1, entity.getWidth() * 0.25, entity.getHeight() * 0.3, entity.getWidth() * 0.25, 0.0);
                if (entity.age % 20 < 5) {
                    entity.damage(entity.getDamageSources().onFire(), 1.0f);
                }
            }
            return true;
        }
    }

    public static void init() {
    }
}
