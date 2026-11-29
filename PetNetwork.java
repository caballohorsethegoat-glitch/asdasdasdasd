package com.dronmod.pets;

import com.dronmod.network.PetActionPayload;
import com.dronmod.network.PetRequestPayload;
import com.dronmod.network.PetSyncPayload;
import com.google.gson.Gson;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.List;
import java.util.UUID;

/** Logica de servidor del menu de mascotas (valida permisos). */
public final class PetNetwork {
    private static final Gson GSON = new Gson();

    private PetNetwork() {
    }

    public static void init() {
        PayloadTypeRegistry.playC2S().register(PetRequestPayload.ID, PetRequestPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(PetActionPayload.ID, PetActionPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(PetSyncPayload.ID, PetSyncPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(com.dronmod.network.HealFlashPayload.ID, com.dronmod.network.HealFlashPayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(PetRequestPayload.ID, (payload, context) -> {
            ServerPlayerEntity p = context.player();
            UUID t = resolve(p, payload.target());
            if (t == null) return;
            sendSync(p, t);
        });

        ServerPlayNetworking.registerGlobalReceiver(PetActionPayload.ID, (payload, context) -> {
            ServerPlayerEntity p = context.player();
            UUID t = resolve(p, payload.target());
            if (t == null) return;
            boolean admin = p.hasPermissionLevel(2);
            PetRecord rec = PetManager.find(t, payload.petId());
            switch (payload.action()) {
                case "toggle" -> {
                    if (rec != null) PetManager.setActive(t, rec.id, !rec.active);
                }
                case "rename" -> {
                    String n = payload.arg().trim();
                    if (rec != null && !n.isEmpty()) {
                        rec.name = n.length() > 24 ? n.substring(0, 24) : n;
                        PetManager.save();
                    }
                }
                case "color" -> {
                    if (rec != null && !"caldito".equals(rec.type)) { // el color de Caldito esta bloqueado
                        rec.color = payload.num() & 0xFFFFFF;
                        PetManager.save();
                    }
                }
                case "add" -> {
                    if (admin) PetManager.add(t, "caldito".equals(payload.arg()) ? "caldito" : "dron");
                }
                case "remove" -> {
                    if (admin && rec != null) PetManager.remove(t, rec.id);
                }
                default -> {
                }
            }
            PetManager.refresh(context.server(), t);
            sendSync(p, t);
        });
    }

    /** Vacio = uno mismo. Otro jugador solo si eres OP. */
    private static UUID resolve(ServerPlayerEntity p, String target) {
        if (target == null || target.isEmpty()) return p.getUuid();
        try {
            UUID t = UUID.fromString(target);
            if (!t.equals(p.getUuid()) && !p.hasPermissionLevel(2)) return null;
            return t;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public static void sendSync(ServerPlayerEntity viewer, UUID target) {
        boolean admin = viewer.hasPermissionLevel(2);
        List<PetRecord> list = PetManager.get(target);
        StringBuilder players = new StringBuilder();
        String targetName = target.toString().substring(0, 8);
        ServerPlayerEntity tp = viewer.getServer().getPlayerManager().getPlayer(target);
        if (tp != null) targetName = tp.getGameProfile().getName();
        if (admin) {
            for (ServerPlayerEntity o : viewer.getServer().getPlayerManager().getPlayerList()) {
                if (players.length() > 0) players.append('\n');
                players.append(o.getUuid()).append('\t').append(o.getGameProfile().getName());
            }
        }
        ServerPlayNetworking.send(viewer, new PetSyncPayload(target.toString(), targetName, admin,
                GSON.toJson(list), players.toString()));
    }
}
