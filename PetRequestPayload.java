package com.dronmod.network;

import com.dronmod.DronMod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;

/** Cliente -> servidor: abre/actualiza el menu de mascotas. target vacio = tus propias mascotas (OP puede pedir otro jugador). */
public record PetRequestPayload(String target) implements CustomPayload {
    public static final CustomPayload.Id<PetRequestPayload> ID = new CustomPayload.Id<>(DronMod.id("pet_request"));
    public static final PacketCodec<RegistryByteBuf, PetRequestPayload> CODEC = PacketCodec.tuple(
            PacketCodecs.STRING, PetRequestPayload::target,
            PetRequestPayload::new);

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
