package com.dronmod.network;

import com.dronmod.DronMod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;

/** Servidor -> cliente: datos del menu (mascotas del jugador objetivo en JSON, y jugadores en linea si eres OP). */
public record PetSyncPayload(String target, String targetName, boolean admin, String petsJson, String players)
        implements CustomPayload {
    public static final CustomPayload.Id<PetSyncPayload> ID = new CustomPayload.Id<>(DronMod.id("pet_sync"));
    public static final PacketCodec<RegistryByteBuf, PetSyncPayload> CODEC = PacketCodec.tuple(
            PacketCodecs.STRING, PetSyncPayload::target,
            PacketCodecs.STRING, PetSyncPayload::targetName,
            PacketCodecs.BOOL, PetSyncPayload::admin,
            PacketCodecs.STRING, PetSyncPayload::petsJson,
            PacketCodecs.STRING, PetSyncPayload::players,
            PetSyncPayload::new);

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
