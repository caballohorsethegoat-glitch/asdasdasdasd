package com.dronmod.entity;

import com.dronmod.ModParticles;
import com.dronmod.network.HealFlashPayload;
import com.dronmod.pets.PetManager;
import com.dronmod.pets.PetRecord;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ai.control.FlightMoveControl;
import net.minecraft.entity.ai.control.MoveControl;
import net.minecraft.entity.ai.pathing.MobNavigation;
import net.minecraft.entity.ai.pathing.BirdNavigation;
import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.UUID;
import java.util.function.Consumer;

/** Dron bueno: mascota que sigue a su dueno, lo cura 1 PV (medio corazon) cada 5 s con un rayo verde. */
public class PetDroneEntity extends PathAwareEntity {
    private static final TrackedData<Integer> COLOR = DataTracker.registerData(PetDroneEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Integer> KIND = DataTracker.registerData(PetDroneEntity.class, TrackedDataHandlerRegistry.INTEGER);
    public static final int HEAL_INTERVAL = 100; // 5 s

    public static Consumer<PetDroneEntity> clientTickHook = e -> {};
    public boolean soundStarted = false;

    private UUID ownerUuid;
    private String petId = "";
    private int healCooldown = 0;
    private boolean grounded = false;

    public PetDroneEntity(EntityType<? extends PathAwareEntity> type, World world) {
        super(type, world);
        this.moveControl = new FlightMoveControl(this, 20, true);
        this.setNoGravity(true);
        this.setPersistent();
    }

    public static DefaultAttributeContainer.Builder createAttributes() {
        return MobEntity.createMobAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, 20.0)
                .add(EntityAttributes.GENERIC_FLYING_SPEED, 0.8)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.4);
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(COLOR, 0x166089);
        builder.add(KIND, 0);
    }

    @Override
    public EntityDimensions getBaseDimensions(EntityPose pose) {
        return getKind() == 1 ? EntityDimensions.fixed(1.0f, 1.0f) : super.getBaseDimensions(pose);
    }

    @Override
    public void onTrackedDataSet(TrackedData<?> data) {
        super.onTrackedDataSet(data);
        if (KIND.equals(data)) calculateDimensions();
    }

    /** 0 = dron bueno, 1 = caldito */
    public int getKind() {
        return dataTracker.get(KIND);
    }

    public int getColor() {
        return dataTracker.get(COLOR);
    }

    public UUID getOwnerUuid() {
        return ownerUuid;
    }

    public String getPetId() {
        return petId;
    }

    public void setOwner(UUID owner, String id) {
        this.ownerUuid = owner;
        this.petId = id;
    }

    /** Aplica nombre y color elegidos en el menu. */
    public void applyRecord(PetRecord rec) {
        dataTracker.set(KIND, "caldito".equals(rec.type) ? 1 : 0);
        dataTracker.set(COLOR, rec.color);
        if ("caldito".equals(rec.type) && !grounded) applyGround();
        Text n = Text.literal(rec.name);
        if (!n.equals(getCustomName())) setCustomName(n);
        setCustomNameVisible(true);
    }

    /** Caldito camina por el suelo (el dron vuela). */
    private void applyGround() {
        grounded = true;
        this.moveControl = new MoveControl(this);
        this.navigation = new MobNavigation(this, getWorld());
        this.setNoGravity(false);
    }

    @Override
    protected EntityNavigation createNavigation(World world) {
        return new BirdNavigation(this, world);
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        // solo muere con /kill o el vacio (el menu la vuelve a crear)
        if (source.isOf(DamageTypes.OUT_OF_WORLD) || source.isOf(DamageTypes.GENERIC_KILL)) {
            return super.damage(source, amount);
        }
        return false;
    }

    @Override
    public boolean handleFallDamage(float fallDistance, float damageMultiplier, DamageSource source) {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean isDisallowedInPeaceful() {
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        if (getWorld().isClient) {
            clientTickHook.accept(this);
            return;
        }
        PlayerEntity owner = ownerUuid == null ? null : getWorld().getPlayerByUuid(ownerUuid);
        if (owner == null) {
            discard(); // el dueno se fue o cambio de dimension: el gestor la vuelve a crear
            return;
        }
        UUID reg = PetManager.ACTIVE.get(ownerUuid);
        if (reg != null && !reg.equals(getUuid())) {
            discard(); // duplicado
            return;
        }
        if (!(owner instanceof ServerPlayerEntity sp) || !sp.isAlive()) return;
        follow(sp);
        if (getKind() == 0) heal(sp);
    }

    /** Siempre cerca del hombro izquierdo; si te teletransportas (perla, /tp) aparece a tu lado. */
    private void followGround(ServerPlayerEntity sp) {
        double dx = sp.getX() - getX(), dz = sp.getZ() - getZ(), dy = sp.getY() - getY();
        double d2 = dx * dx + dz * dz;
        if (d2 > 144.0 || Math.abs(dy) > 10.0 || sp.getWorld() != getWorld()) {
            // si te teletransportas o te alejas mucho, aparece a tu lado
            refreshPositionAndAngles(sp.getX() + 1.0, sp.getY(), sp.getZ(), sp.getYaw(), 0.0f);
            getNavigation().stop();
            setVelocity(Vec3d.ZERO);
            return;
        }
        if (d2 > 6.25) {
            getMoveControl().moveTo(sp.getX(), sp.getY(), sp.getZ(), 1.6);
            if (horizontalCollision && isOnGround()) jump();
        }
        getLookControl().lookAt(sp, 30.0f, 30.0f);
        if (isTouchingWater()) addVelocity(0.0, 0.04, 0.0);
    }

    private void follow(ServerPlayerEntity sp) {
        if (getKind() == 1) {
            followGround(sp);
            return;
        }
        double yaw = Math.toRadians(sp.getYaw());
        double lx = Math.cos(yaw), lz = Math.sin(yaw);      // izquierda del jugador
        double bx = Math.sin(yaw), bz = -Math.cos(yaw);     // detras del jugador
        double wx = sp.getX() + lx * 0.9 + bx * 0.5;
        double wz = sp.getZ() + lz * 0.9 + bz * 0.5;
        double wy = sp.getEyeY() + 0.3 + Math.sin(age * 0.1) * 0.12;
        Vec3d d = new Vec3d(wx - getX(), wy - getY(), wz - getZ());
        if (d.length() > 8.0 || sp.getWorld() != getWorld()) {
            refreshPositionAndAngles(wx, wy, wz, sp.getYaw(), 0.0f);
            setVelocity(Vec3d.ZERO);
            return;
        }
        Vec3d v = d.multiply(0.3);
        if (v.length() > 1.0) v = v.normalize();
        setVelocity(v);
        float yawDeg = MathHelper.lerpAngleDegrees(0.25f, getYaw(), sp.getYaw());
        setYaw(yawDeg);
        setBodyYaw(yawDeg);
        setHeadYaw(yawDeg);
    }

    private void heal(ServerPlayerEntity sp) {
        if (healCooldown > 0) {
            healCooldown--;
            return;
        }
        if (sp.getHealth() >= sp.getMaxHealth()) return;
        sp.heal(1.0f); // medio corazon
        healCooldown = HEAL_INTERVAL;
        if (getWorld() instanceof ServerWorld sw) {
            Vec3d from = new Vec3d(getX(), getY() + 0.3, getZ());
            Vec3d to = new Vec3d(sp.getX(), sp.getY() + sp.getHeight() * 0.6, sp.getZ());
            Vec3d dir = to.subtract(from);
            double len = dir.length();
            if (len > 0.01) {
                Vec3d step = dir.normalize().multiply(0.3);
                Vec3d p = from;
                for (double t = 0; t < len; t += 0.3) {
                    sw.spawnParticles(ModParticles.GREEN_DUST, p.x, p.y, p.z, 1, 0, 0, 0, 0);
                    p = p.add(step);
                }
            }
            sw.spawnParticles(net.minecraft.particle.ParticleTypes.HAPPY_VILLAGER, sp.getX(), sp.getY() + 1.0, sp.getZ(), 5, 0.3, 0.5, 0.3, 0.0);
        }
        getWorld().playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME,
                SoundCategory.PLAYERS, 1.2f, 1.5f);
        ServerPlayNetworking.send(sp, new HealFlashPayload());
    }

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        if (ownerUuid != null) nbt.putUuid("Owner", ownerUuid);
        nbt.putString("PetId", petId);
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        if (nbt.containsUuid("Owner")) ownerUuid = nbt.getUuid("Owner");
        petId = nbt.getString("PetId");
    }
}
