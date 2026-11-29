package com.dronmod.entity;

import com.dronmod.ModEffects;
import com.dronmod.ModParticles;
import com.dronmod.ModSounds;
import com.dronmod.network.LockPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ai.control.MoveControl;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.world.RaycastContext;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.control.FlightMoveControl;
import net.minecraft.entity.ai.goal.ActiveTargetGoal;
import net.minecraft.entity.ai.goal.FlyGoal;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.pathing.BirdNavigation;
import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Dron: te persigue siempre (se teletransporta si te alejas mucho), flota cerca de ti
 * (al alcance de espada y flecha), dispara lasers morados y te "agarra":
 * el cliente bloquea la camara y no puedes atacar ni usar items hasta llenar la barra de ESPACIO.
 */
public class DroneEntity extends HostileEntity {
    public static final double HOVER_DIST = 3.2;          // distancia a la que flota (alcance de espada)
    public static final double LOCK_DIST = 8.5;           // a esta distancia (con linea de vision) te agarra
    public static final int REGRAB_COOLDOWN = 160;        // ticks sin poder agarrar tras liberarte (8 s)
    public static final double TELEPORT_DIST = 28.0;      // si te alejas mas, se teletransporta a ti
    public static final double GRAB_TELEPORT_DIST = 16.0; // igual, pero mientras te tiene agarrado
    public static final int CHARGE_TICKS = 22;            // tiempo de carga antes de disparar el laser
    private static final TrackedData<Boolean> WINGS_BROKEN = DataTracker.registerData(DroneEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private int wingHits = 0;

    /** Jugadores agarrados (lado servidor). */
    public static final Set<UUID> GRABBED = ConcurrentHashMap.newKeySet();
    /** Lo rellena el cliente: dice si el jugador local esta agarrado. */
    public static BooleanSupplier clientLockedHook = () -> false;
    /** Lo rellena el cliente: inicia el sonido en bucle del dron. */
    public static Consumer<DroneEntity> clientTickHook = e -> {};
    public boolean soundStarted = false;

    private UUID grabbed = null;
    private int cooldown = 0;
    private int shootTimer = 40;
    private int chargeTicks = 0;

    public DroneEntity(EntityType<? extends HostileEntity> type, World world) {
        super(type, world);
        this.moveControl = new FlightMoveControl(this, 20, true);
        this.setPersistent();
    }

    public static DefaultAttributeContainer.Builder createDroneAttributes() {
        return HostileEntity.createHostileAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, 16.0)
                .add(EntityAttributes.GENERIC_FLYING_SPEED, 0.7)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.3)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 40.0);
    }

    /** True si este jugador esta agarrado por un dron (en cliente usa el estado local). */
    public static boolean isLocked(PlayerEntity p) {
        if (p.getWorld().isClient) return clientLockedHook.getAsBoolean();
        return GRABBED.contains(p.getUuid());
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(WINGS_BROKEN, false);
    }

    public boolean isWingsBroken() {
        return dataTracker.get(WINGS_BROKEN);
    }

    /** Aspas rotas: cae despacio (gravedad, sin volar) pero sigue persiguiendo y disparando. */
    private void breakWings() {
        dataTracker.set(WINGS_BROKEN, true);
        applyBrokenMovement();
        if (getWorld() instanceof ServerWorld sw) {
            sw.spawnParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 0.5, getZ(), 12, 0.3, 0.2, 0.3, 0.02);
            sw.spawnParticles(ParticleTypes.CRIT, getX(), getY() + 0.5, getZ(), 10, 0.3, 0.2, 0.3, 0.2);
        }
        getWorld().playSound(null, getX(), getY(), getZ(), SoundEvents.ENTITY_ITEM_BREAK, SoundCategory.HOSTILE, 1.2f, 0.6f);
        getWorld().playSound(null, getX(), getY(), getZ(), SoundEvents.ENTITY_IRON_GOLEM_DAMAGE, SoundCategory.HOSTILE, 1.0f, 0.8f);
    }

    private void applyBrokenMovement() {
        this.moveControl = new MoveControl(this);
        this.setNoGravity(false);
    }

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putBoolean("WingsBroken", isWingsBroken());
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        if (nbt.getBoolean("WingsBroken")) {
            dataTracker.set(WINGS_BROKEN, true);
            applyBrokenMovement();
        }
    }

    @Override
    protected EntityNavigation createNavigation(World world) {
        return new BirdNavigation(this, world);
    }

    @Override
    protected void initGoals() {
        this.targetSelector.add(1, new ActiveTargetGoal<>(this, PlayerEntity.class, true));
        this.goalSelector.add(1, new HoverGoal(this));
        this.goalSelector.add(5, new FlyGoal(this, 1.0));
    }

    @Override
    public boolean isDisallowedInPeaceful() {
        return false;
    }

    @Override
    public boolean handleFallDamage(float fallDistance, float damageMultiplier, DamageSource source) {
        return false;
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        if (source.isOf(DamageTypes.IN_WALL)) return false; // no se asfixia al teletransportarse
        boolean r = super.damage(source, amount);
        // 2 golpes: probabilidad de que se rompan las aspas (si no, sigue volando y reinicia la cuenta)
        if (r && !getWorld().isClient && !isWingsBroken() && isAlive() && source.getAttacker() != null) {
            if (++wingHits >= 2) {
                wingHits = 0;
                if (random.nextFloat() < 0.6f) breakWings();
            }
        }
        return r;
    }

    public boolean isGrabbing(PlayerEntity p) {
        return grabbed != null && grabbed.equals(p.getUuid());
    }

    @Override
    public void tick() {
        super.tick();
        if (getWorld().isClient) {
            clientTickHook.accept(this);
            return;
        }
        if (cooldown > 0) cooldown--;
        if (isWingsBroken()) {
            Vec3d v = getVelocity();
            if (v.y < -0.08) setVelocity(v.x, -0.08, v.z); // cae despacio
            if (age % 5 == 0 && getWorld() instanceof ServerWorld sw) {
                sw.spawnParticles(ParticleTypes.SMOKE, getX(), getY() + 0.6, getZ(), 2, 0.2, 0.1, 0.2, 0.01);
            }
        }

        LivingEntity target = getTarget();
        PlayerEntity gp = grabbed == null ? null : getWorld().getPlayerByUuid(grabbed);
        if (gp != null && target != gp) setTarget(gp);
        LivingEntity chase = gp != null ? gp : target;

        if (chase != null) {
            // siempre de frente al jugador
            double dx = chase.getX() - getX();
            double dz = chase.getZ() - getZ();
            float yaw = (float) (-MathHelper.atan2(dx, dz) * 180.0 / Math.PI);
            setYaw(yaw);
            setBodyYaw(yaw);
            setHeadYaw(yaw);

            // si te alejas mucho (enderpearl, etc.) el dron se teletransporta a ti
            double limit = gp != null ? GRAB_TELEPORT_DIST : TELEPORT_DIST;
            if (distanceTo(chase) > limit) teleportNear(chase);
        }

        // ---- ataque a distancia: carga (particulas convergen al punto de disparo) y luego laser
        if (target != null) {
            if (chargeTicks > 0) {
                chargeTicks--;
                chargeParticles(target);
                if (chargeTicks == 0) {
                    if (canSee(target) && distanceTo(target) <= 24.0) shootLaser(target);
                    shootTimer = grabbed != null ? 70 : 50;
                }
            } else if (shootTimer > 0) {
                shootTimer--;
            } else if (canSee(target) && distanceTo(target) <= 24.0 && distanceTo(target) >= 1.5) {
                chargeTicks = CHARGE_TICKS;
                getWorld().playSound(null, getX(), getY(), getZ(), ModSounds.DRONE_CHARGE,
                        SoundCategory.HOSTILE, 1.2f, 1.0f);
            }
        }

        // ---- agarre
        if (grabbed != null) {
            if (gp == null || !gp.isAlive() || gp.isSpectator() || gp.getWorld() != getWorld()) {
                releasePlayer(false);
            } else if (age % 20 == 0 && gp instanceof ServerPlayerEntity sp) {
                ServerPlayNetworking.send(sp, new LockPayload(getId(), true)); // refresco
            }
        } else if (cooldown == 0 && target instanceof ServerPlayerEntity sp && sp.isAlive()
                && distanceTo(sp) <= LOCK_DIST && canSee(sp) && !GRABBED.contains(sp.getUuid())) {
            grabbed = sp.getUuid();
            GRABBED.add(grabbed);
            sp.stopUsingItem(); // cancela arco, escudo, etc.
            ServerPlayNetworking.send(sp, new LockPayload(getId(), true));
        }
    }

    private void teleportNear(LivingEntity t) {
        for (int i = 0; i < 10; i++) {
            double ang = random.nextDouble() * Math.PI * 2;
            double r = i < 6 ? HOVER_DIST : 1.5;
            double x = t.getX() + Math.cos(ang) * r;
            double z = t.getZ() + Math.sin(ang) * r;
            double y = t.getEyeY() + (i < 6 ? 0.0 : 1.0);
            Box moved = getBoundingBox().offset(x - getX(), y - getY(), z - getZ());
            if (getWorld().isSpaceEmpty(this, moved) || i == 9) {
                getWorld().playSound(null, getX(), getY(), getZ(), SoundEvents.ENTITY_ENDERMAN_TELEPORT,
                        SoundCategory.HOSTILE, 1.0f, 1.6f);
                refreshPositionAndAngles(x, y, z, getYaw(), getPitch());
                getNavigation().stop();
                setVelocity(Vec3d.ZERO);
                getWorld().playSound(null, x, y, z, SoundEvents.ENTITY_ENDERMAN_TELEPORT,
                        SoundCategory.HOSTILE, 1.0f, 1.6f);
                return;
            }
        }
    }

    private Vec3d muzzle(LivingEntity target) {
        Vec3d dir = target.getPos().add(0, target.getHeight() * 0.6, 0).subtract(getPos()).normalize();
        return getPos().add(0, 0.35, 0).add(dir.multiply(0.55));
    }

    /** Particulas moradas que viajan desde una esfera que se encoge hacia el cañon. */
    private void chargeParticles(LivingEntity target) {
        if (!(getWorld() instanceof ServerWorld sw)) return;
        Vec3d m = muzzle(target);
        double prog = 1.0 - chargeTicks / (double) CHARGE_TICKS;
        double r = 2.0 * (1.0 - prog) + 0.08;
        for (int i = 0; i < 10; i++) {
            double ang = i * 2.39996 + age * 0.35;
            double y = 1.0 - (i / 9.0) * 2.0;
            double rad = Math.sqrt(Math.max(0.0, 1.0 - y * y));
            Vec3d p = m.add(Math.cos(ang) * rad * r, y * r, Math.sin(ang) * rad * r);
            sw.spawnParticles(ModParticles.PURPLE_DUST, p.x, p.y, p.z, 1, 0, 0, 0, 0);
        }
        sw.spawnParticles(ParticleTypes.END_ROD, m.x, m.y, m.z, 1, 0.02, 0.02, 0.02, 0.0);
    }

    /** Laser instantaneo: atraviesa el agua, se detiene en bloques, daña al primer ser vivo y deja fuego morado. */
    private void shootLaser(LivingEntity target) {
        World w = getWorld();
        if (!(w instanceof ServerWorld sw)) return;
        Vec3d from = muzzle(target);
        Vec3d aim = target.getPos().add(0, target.getHeight() * 0.6, 0);
        Vec3d dir = aim.subtract(from).normalize();
        double range = 32.0;
        Vec3d far = from.add(dir.multiply(range));
        BlockHitResult bh = w.raycast(new RaycastContext(from, far, RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE, this));
        boolean blockHit = bh.getType() != HitResult.Type.MISS;
        Vec3d end = blockHit ? bh.getPos() : far;
        double best = from.distanceTo(end);

        LivingEntity hit = null;
        Vec3d hitPos = null;
        Box box = new Box(from, end).expand(1.0);
        for (Entity e : w.getOtherEntities(this, box, en -> en instanceof LivingEntity le && le.isAlive()
                && !(en instanceof DroneEntity) && !(en instanceof PetDroneEntity) && !en.isSpectator())) {
            Optional<Vec3d> r = e.getBoundingBox().expand(0.3).raycast(from, end);
            if (r.isPresent()) {
                double d = r.get().distanceTo(from);
                if (d < best) {
                    best = d;
                    hit = (LivingEntity) e;
                    hitPos = r.get();
                }
            }
        }

        // el rayo visible
        Vec3d step = dir.multiply(0.45);
        Vec3d p = from;
        for (double t = 0; t < best; t += 0.45) {
            sw.spawnParticles(ModParticles.PURPLE_DUST, p.x, p.y, p.z, 1, 0.02, 0.02, 0.02, 0.0);
            p = p.add(step);
        }
        w.playSound(null, getX(), getY(), getZ(), ModSounds.LASER_SHOT, SoundCategory.HOSTILE, 1.3f, 1.0f);

        Vec3d impact = null;
        if (hit != null) {
            hit.damage(getDamageSources().mobAttack(this), 3.0f);
            hit.addStatusEffect(new StatusEffectInstance(ModEffects.PURPLE_BURN, 100, 0));
            hit.addStatusEffect(new StatusEffectInstance(StatusEffects.WEAKNESS, 200, 0));
            impact = hitPos;
        } else if (blockHit) {
            impact = bh.getPos().add(Vec3d.of(bh.getSide().getVector()).multiply(0.1));
        }
        if (impact != null) {
            DronFireZone zone = new DronFireZone(w, impact.x, impact.y, impact.z);
            zone.setRadius(2.2f);
            zone.setDuration(140);
            w.spawnEntity(zone);
            sw.spawnParticles(ParticleTypes.END_ROD, impact.x, impact.y, impact.z, 6, 0.15, 0.15, 0.15, 0.05);
        }
    }

    /** Explota como un creeper normal al morir. */
    @Override
    public void onDeath(DamageSource damageSource) {
        if (!getWorld().isClient) {
            releasePlayer(false);
            // primero la explosion y luego los drops, para que no se lleve las piezas
            getWorld().createExplosion(this, getX(), getY(), getZ(), 3.0f, World.ExplosionSourceType.MOB);
        }
        super.onDeath(damageSource);
    }

    /** Suelta al jugador. Si escaped=true no puede volver a agarrarlo durante un rato (pero sigue cerca y disparando). */
    public void releasePlayer(boolean escaped) {
        if (grabbed != null) {
            GRABBED.remove(grabbed);
            PlayerEntity p = getWorld().getPlayerByUuid(grabbed);
            if (p instanceof ServerPlayerEntity sp) {
                ServerPlayNetworking.send(sp, new LockPayload(getId(), false));
            }
            grabbed = null;
        }
        if (escaped) cooldown = REGRAB_COOLDOWN;
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!getWorld().isClient) releasePlayer(false);
        super.remove(reason);
    }

    /** Persigue al jugador y flota a HOVER_DIST con un ligero vaiven (se puede golpear con habilidad). */
    private static class HoverGoal extends Goal {
        private final DroneEntity drone;

        HoverGoal(DroneEntity drone) {
            this.drone = drone;
            setControls(EnumSet.of(Control.MOVE, Control.LOOK));
        }

        @Override
        public boolean canStart() {
            LivingEntity t = drone.getTarget();
            return t != null && t.isAlive();
        }

        @Override
        public boolean shouldContinue() {
            return canStart();
        }

        @Override
        public void tick() {
            LivingEntity t = drone.getTarget();
            if (t == null) return;
            Vec3d eye = t.getEyePos();
            Vec3d flat = new Vec3d(drone.getX() - eye.x, 0, drone.getZ() - eye.z);
            flat = flat.lengthSquared() < 0.01 ? new Vec3d(1, 0, 0) : flat.normalize();
            Vec3d side = new Vec3d(-flat.z, 0, flat.x);
            double sway = Math.sin(drone.age * 0.12) * 1.1;
            double bob = Math.sin(drone.age * 0.2) * 0.25;
            if (drone.isWingsBroken()) {
                // sin aspas: se arrastra hacia el jugador
                double dx = t.getX() - drone.getX(), dz = t.getZ() - drone.getZ();
                double len = Math.sqrt(dx * dx + dz * dz);
                if (len > 2.0) drone.addVelocity(dx / len * 0.04, 0, dz / len * 0.04);
                drone.getLookControl().lookAt(t, 30.0f, 30.0f);
                return;
            }
            Vec3d want = eye.add(flat.multiply(HOVER_DIST)).add(side.multiply(sway)).add(0, 0.1 + bob, 0);
            if (drone.squaredDistanceTo(want) > 0.25) {
                drone.getMoveControl().moveTo(want.x, want.y, want.z, 1.5);
            }
            drone.getLookControl().lookAt(t, 30.0f, 30.0f);
        }
    }
}
