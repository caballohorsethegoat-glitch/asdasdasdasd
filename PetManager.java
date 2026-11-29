package com.dronmod.pets;

import com.dronmod.DronMod;
import com.dronmod.entity.PetDroneEntity;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.entity.Entity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.Vec3d;

import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Guarda las mascotas de cada jugador y mantiene viva (y cerca) la mascota activa. */
public final class PetManager {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Map<UUID, List<PetRecord>> DATA = new ConcurrentHashMap<>();
    /** dueno -> uuid de la entidad de su mascota activa */
    public static final Map<UUID, UUID> ACTIVE = new ConcurrentHashMap<>();
    private static Path file;

    private PetManager() {
    }

    public static void init() {
        ServerLifecycleEvents.SERVER_STARTED.register(PetManager::load);
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> save());
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> {
            DATA.clear();
            ACTIVE.clear();
        });
        // al salir: la mascota desaparece y se olvida (no queda referencia vieja)
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            ServerPlayerEntity p = handler.getPlayer();
            UUID owner = p.getUuid();
            ACTIVE.remove(owner);
            for (ServerWorld w : server.getWorlds()) {
                for (PetDroneEntity pet : w.getEntitiesByType(DronMod.PET_DRONE, e -> owner.equals(e.getOwnerUuid()))) pet.discard();
            }
            save();
        });
        // al entrar: se vuelve a crear la mascota activa
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayerEntity p = handler.getPlayer();
            server.execute(() -> ensureActive(p, null));
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTicks() % 20 != 0) return;
            for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) ensureActive(p, null);
        });
    }

    // ------------------------------------------------------------------ datos
    private static void load(MinecraftServer server) {
        DATA.clear();
        ACTIVE.clear();
        file = server.getSavePath(WorldSavePath.ROOT).resolve("dronmod_pets.json");
        if (!Files.exists(file)) return;
        try (Reader r = Files.newBufferedReader(file)) {
            Type t = new TypeToken<Map<String, List<PetRecord>>>() {
            }.getType();
            Map<String, List<PetRecord>> m = GSON.fromJson(r, t);
            if (m != null) {
                for (Map.Entry<String, List<PetRecord>> e : m.entrySet()) {
                    try {
                        DATA.put(UUID.fromString(e.getKey()), new ArrayList<>(e.getValue()));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
        } catch (Exception ex) {
            System.err.println("[dronmod] No se pudo leer las mascotas: " + ex);
        }
    }

    public static synchronized void save() {
        if (file == null) return;
        try {
            Map<String, List<PetRecord>> m = new java.util.LinkedHashMap<>();
            for (Map.Entry<UUID, List<PetRecord>> e : DATA.entrySet()) m.put(e.getKey().toString(), e.getValue());
            try (Writer w = Files.newBufferedWriter(file)) {
                GSON.toJson(m, w);
            }
        } catch (Exception ex) {
            System.err.println("[dronmod] No se pudo guardar las mascotas: " + ex);
        }
    }

    public static List<PetRecord> get(UUID owner) {
        return DATA.computeIfAbsent(owner, k -> new ArrayList<>());
    }

    public static PetRecord find(UUID owner, String id) {
        for (PetRecord r : get(owner)) if (r.id.equals(id)) return r;
        return null;
    }

    public static PetRecord active(UUID owner) {
        for (PetRecord r : get(owner)) if (r.active) return r;
        return null;
    }

    public static PetRecord add(UUID owner, String type) {
        PetRecord r = new PetRecord();
        r.id = UUID.randomUUID().toString().substring(0, 8);
        r.type = type;
        r.name = "caldito".equals(type) ? "Caldito" : "Dron";
        r.active = active(owner) == null;
        get(owner).add(r);
        save();
        return r;
    }

    public static void remove(UUID owner, String id) {
        get(owner).removeIf(r -> r.id.equals(id));
        save();
    }

    public static void setActive(UUID owner, String id, boolean on) {
        for (PetRecord r : get(owner)) {
            if (r.id.equals(id)) r.active = on;
            else if (on) r.active = false;
        }
        save();
    }

    // ------------------------------------------------------------------ entidad
    /** Actualiza/crea/quita la entidad de la mascota activa de este jugador (si esta en linea). */
    public static void refresh(MinecraftServer server, UUID owner) {
        ServerPlayerEntity p = server.getPlayerManager().getPlayer(owner);
        if (p != null) ensureActive(p, null);
    }

    public static void ensureActive(ServerPlayerEntity p, Vec3d at) {
        if (!(p.getWorld() instanceof ServerWorld world)) return;
        UUID owner = p.getUuid();
        PetRecord rec = active(owner);
        UUID entId = ACTIVE.get(owner);
        Entity e = entId == null ? null : world.getEntity(entId);

        // limpia mascotas viejas/duplicadas de este jugador (por ejemplo guardadas en el chunk)
        for (PetDroneEntity old : world.getEntitiesByType(DronMod.PET_DRONE, x -> owner.equals(x.getOwnerUuid()) && x.isAlive())) {
            if (rec == null || !old.getUuid().equals(entId) || !old.getPetId().equals(rec.id)) old.discard();
        }
        e = entId == null ? null : world.getEntity(entId);

        if (rec == null) {
            if (e != null) e.discard();
            discardElsewhere(p, entId, world);
            ACTIVE.remove(owner);
            return;
        }
        if (e instanceof PetDroneEntity pet && pet.isAlive()) {
            if (pet.getPetId().equals(rec.id)) {
                pet.applyRecord(rec);
                return;
            }
            pet.discard(); // cambio de compañero: el anterior desaparece y se crea el nuevo
        }
        discardElsewhere(p, entId, world); // quedo en otra dimension
        PetDroneEntity pet = new PetDroneEntity(DronMod.PET_DRONE, world);
        pet.setOwner(owner, rec.id);
        pet.applyRecord(rec);
        Vec3d pos = at != null ? at : new Vec3d(p.getX() + 1.0, p.getEyeY(), p.getZ());
        pet.refreshPositionAndAngles(pos.x, pos.y, pos.z, p.getYaw(), 0.0f);
        world.spawnEntity(pet);
        ACTIVE.put(owner, pet.getUuid());
    }

    /** El jugador murio: pierde todos sus compañeros (desaparecen del menu y del mundo). */
    public static void clearAll(MinecraftServer server, UUID owner) {
        UUID entId = ACTIVE.remove(owner);
        if (entId != null) {
            for (ServerWorld w : server.getWorlds()) {
                Entity old = w.getEntity(entId);
                if (old != null) old.discard();
            }
        }
        get(owner).clear();
        save();
    }

    private static void discardElsewhere(ServerPlayerEntity p, UUID entId, ServerWorld current) {
        if (entId == null || p.getServer() == null) return;
        for (ServerWorld w : p.getServer().getWorlds()) {
            if (w == current) continue;
            Entity old = w.getEntity(entId);
            if (old != null) old.discard();
        }
    }
}
