package com.dronmod.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.block.BlockWithEntity;

/** Dron hackeado como bloque: al darle clic derecho con una bateria de dron se despierta como mascota. */
public class PetDroneBlock extends DroneBlock {
    public static final MapCodec<PetDroneBlock> CODEC = createCodec(PetDroneBlock::new);

    public PetDroneBlock(Settings settings) {
        super(settings);
    }

    @Override
    public int variant() {
        return 1;
    }

    @Override
    protected MapCodec<? extends BlockWithEntity> getCodec() {
        return CODEC;
    }
}
