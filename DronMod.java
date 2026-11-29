package com.dronmod;

import com.dronmod.entity.DroneEntity;
import com.dronmod.entity.PetDroneEntity;
import com.dronmod.block.DroneBlock;
import com.dronmod.pets.PetManager;
import com.dronmod.pets.PetRecord;
import net.minecraft.util.Formatting;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import com.dronmod.pets.PetNetwork;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.block.BlockState;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;import com.dronmod.network.EscapePayload;
import com.dronmod.network.LockPayload;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.TypedActionResult;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.SpawnEggItem;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;

public class DronMod implements ModInitializer {
    public static final String MOD_ID = "dronmod";

    public static final EntityType<DroneEntity> DRON = Registry.register(
            Registries.ENTITY_TYPE,
            id("dron"),
            EntityType.Builder.create(DroneEntity::new, SpawnGroup.MONSTER)
                    .dimensions(1.0f, 0.7f)
                    .maxTrackingRange(10)
                    .build("dron"));

    public static final Item DRON_SPAWN_EGG = Registry.register(
            Registries.ITEM,
            id("dron_spawn_egg"),
            new SpawnEggItem(DRON, 0xFFFFFF, 0xFFFFFF, new Item.Settings()));

    public static final EntityType<PetDroneEntity> PET_DRONE = Registry.register(
            Registries.ENTITY_TYPE,
            id("pet_drone"),
            EntityType.Builder.create(PetDroneEntity::new, SpawnGroup.MISC)
                    .dimensions(0.9f, 0.6f)
                    .maxTrackingRange(10)
                    .trackingTickInterval(1)
                    .disableSaving()
                    .build("pet_drone"));

    public static Identifier id(String path) {
        return Identifier.of(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        ModSounds.init();
        ModParticles.init();
        ModEffects.init();
        ModBlocks.init();
        ModItems.init();
        PetNetwork.init();
        PetManager.init();
        PayloadTypeRegistry.playS2C().register(LockPayload.ID, LockPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(EscapePayload.ID, EscapePayload.CODEC);

        FabricDefaultAttributeRegistry.register(DRON, DroneEntity.createDroneAttributes());
        FabricDefaultAttributeRegistry.register(PET_DRONE, PetDroneEntity.createAttributes());

        // El jugador lleno la barra: el dron (o drones) que lo tienen agarrado lo sueltan y huyen
        ServerPlayNetworking.registerGlobalReceiver(EscapePayload.ID, (payload, context) -> {
            ServerPlayerEntity player = context.player();
            Box box = player.getBoundingBox().expand(40.0);
            for (DroneEntity d : player.getServerWorld().getEntitiesByClass(DroneEntity.class, box, e -> e.isGrabbing(player))) {
                d.releasePlayer(true);
            }
        });

        // Mientras el dron te agarra no puedes atacar, romper/poner bloques ni usar items (arco, perlas...)
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if (DroneEntity.isLocked(player)) return ActionResult.FAIL;
            if (!world.isClient && player instanceof ServerPlayerEntity sp && !sp.isSpectator()
                    && entity instanceof LivingEntity target && !(entity instanceof PetDroneEntity)) {
                tryFear(sp, target);
            }
            return ActionResult.PASS;
        });
        AttackBlockCallback.EVENT.register((player, world, hand, pos, dir) ->
                DroneEntity.isLocked(player) ? ActionResult.FAIL : ActionResult.PASS);
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (DroneEntity.isLocked(player)) return ActionResult.FAIL;
            BlockState state = world.getBlockState(hit.getBlockPos());
            if (!(state.getBlock() instanceof DroneBlock db) || player.isSpectator()) return ActionResult.PASS;
            ItemStack held = player.getStackInHand(hand);
            if (db.variant() == 2) { // Caldito: clic derecho y es tu mascota (sin bateria)
                if (player.isSneaking() && !held.isEmpty()) return ActionResult.PASS;
                if (hand != Hand.MAIN_HAND) return ActionResult.PASS;
                if (!world.isClient && player instanceof ServerPlayerEntity sp) awaken(sp, hit.getBlockPos(), db, held);
                return ActionResult.SUCCESS;
            }
            if (held.isOf(ModItems.DRON_BATTERY)) {
                if (!world.isClient && player instanceof ServerPlayerEntity sp) awaken(sp, hit.getBlockPos(), db, held);
                return ActionResult.SUCCESS;
            }
            if (held.isEmpty() && hand == Hand.MAIN_HAND) {
                if (!world.isClient) player.sendMessage(Text.literal(db.isPet()
                        ? "Dron hackeado: dale clic derecho con una Batería de dron para despertarlo."
                        : "Dron maligno: dale clic derecho con una Batería de dron para activarlo (¡cuidado!)."), true);
                return ActionResult.SUCCESS;
            }
            return ActionResult.PASS;
        });
        UseItemCallback.EVENT.register((player, world, hand) ->
                DroneEntity.isLocked(player) ? TypedActionResult.fail(player.getStackInHand(hand)) : TypedActionResult.pass(ItemStack.EMPTY));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            DroneEntity.GRABBED.clear();
            FEAR_IMMUNE.clear();
        });

        // al morir pierdes todos tus compañeros
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayerEntity sp && sp.getServer() != null && !PetManager.get(sp.getUuid()).isEmpty()) {
                PetManager.clearAll(sp.getServer(), sp.getUuid());
                sp.sendMessage(Text.literal("Moriste: perdiste a todos tus compañeros.").formatted(Formatting.RED), false);
            }
        });

        ItemGroupEvents.modifyEntriesEvent(ItemGroups.SPAWN_EGGS).register(e -> e.add(DRON_SPAWN_EGG));
    }

    private static final Map<UUID, Long> FEAR_IMMUNE = new ConcurrentHashMap<>();

    /** Con Caldito activo, el enemigo que golpeas se paraliza de miedo (con un breve respiro despues). */
    private static void tryFear(ServerPlayerEntity sp, LivingEntity target) {
        PetRecord rec = PetManager.active(sp.getUuid());
        if (rec == null || !"caldito".equals(rec.type)) return;
        long now = sp.getServerWorld().getTime();
        Long until = FEAR_IMMUNE.get(target.getUuid());
        if ((until != null && now < until) || target.hasStatusEffect(ModEffects.FEAR)) return;
        if (FEAR_IMMUNE.size() > 400) FEAR_IMMUNE.clear();
        target.addStatusEffect(new StatusEffectInstance(ModEffects.FEAR, 50, 0));
        FEAR_IMMUNE.put(target.getUuid(), now + 50 + 80);
        sp.sendMessage(Text.literal("~ Infundiste miedo en tu oponente ~").formatted(Formatting.LIGHT_PURPLE, Formatting.ITALIC), true);
        sp.getServerWorld().spawnParticles(ParticleTypes.SOUL, target.getX(), target.getY() + target.getHeight() * 0.6, target.getZ(),
                6, 0.3, 0.4, 0.3, 0.02);
        sp.getServerWorld().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.ENTITY_WARDEN_HEARTBEAT,
                SoundCategory.PLAYERS, 0.8f, 0.7f);
    }

    /** Bateria sobre un dron-bloque: lo despierta (mascota del jugador o dron maligno). */
    private static void awaken(ServerPlayerEntity sp, BlockPos pos, DroneBlock block, ItemStack battery) {
        ServerWorld world = sp.getServerWorld();
        Vec3d at = Vec3d.ofBottomCenter(pos).add(0, 0.5, 0);
        if (block.variant() != 2 && !sp.isCreative()) battery.decrement(1);
        world.removeBlock(pos, false);
        world.spawnParticles(ParticleTypes.END_ROD, at.x, at.y + 0.3, at.z, 25, 0.4, 0.4, 0.4, 0.05);
        world.playSound(null, pos, SoundEvents.BLOCK_BEACON_ACTIVATE, SoundCategory.BLOCKS, 1.0f, 1.6f);
        if (block.variant() == 2) {
            PetManager.add(sp.getUuid(), "caldito");
            PetManager.ensureActive(sp, at);
            sp.sendMessage(Text.literal("¡Caldito es ahora tu compañero! Abre el menú de compañeros (tecla M)."), false);
        } else if (block.isPet()) {
            PetManager.add(sp.getUuid(), "dron");
            PetManager.ensureActive(sp, at);
            sp.sendMessage(Text.literal("¡Tu dron despertó! Abre el menú de mascotas (tecla M) para ponerle nombre y color."), false);
        } else {
            DroneEntity d = new DroneEntity(DRON, world);
            d.refreshPositionAndAngles(at.x, at.y, at.z, sp.getYaw() + 180.0f, 0.0f);
            world.spawnEntity(d);
        }
    }
}
