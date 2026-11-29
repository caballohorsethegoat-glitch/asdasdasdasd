package com.dronmod.network;

import com.dronmod.DronMod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;

/** Cliente -> servidor: toggle / rename / color / add / remove (el servidor valida permisos). */
public record PetActionPayload(String action, String target, String petId, String arg, int num)
        implements CustomPayload {
    public static final CustomPayload.Id<PetActionPayload> ID = new CustomPayload.Id<>(DronMod.id("pet_action"));
    public static final PacketCodec<RegistryByteBuf, PetActionPayload> CODEC = PacketCodec.tuple(
            PacketCodecs.STRING, PetActionPayload::action,
            PacketCodecs.STRING, PetActionPayload::target,
            PacketCodecs.STRING, PetActionPayload::petId,
            PacketCodecs.STRING, PetActionPayload::arg,
            PacketCodecs.VAR_INT, PetActionPayload::num,
            PetActionPayload::new);

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
