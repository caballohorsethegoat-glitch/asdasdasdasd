package com.dronmod.network;

import com.dronmod.DronMod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;

/** Servidor -> cliente: tu mascota te acaba de curar (bordes verdes en pantalla). */
public record HealFlashPayload() implements CustomPayload {
    public static final CustomPayload.Id<HealFlashPayload> ID = new CustomPayload.Id<>(DronMod.id("heal_flash"));
    public static final PacketCodec<RegistryByteBuf, HealFlashPayload> CODEC = PacketCodec.unit(new HealFlashPayload());

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
