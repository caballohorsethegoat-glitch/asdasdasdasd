package com.dronmod.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.block.BlockWithEntity;

/** Caldito como bloque: clic derecho (sin bateria) y se convierte en tu mascota. */
public class CalditoBlock extends DroneBlock {
    public static final MapCodec<CalditoBlock> CODEC = createCodec(CalditoBlock::new);

    public CalditoBlock(Settings settings) {
        super(settings);
    }

    @Override
    public int variant() {
        return 2;
    }

    @Override
    protected MapCodec<? extends BlockWithEntity> getCodec() {
        return CODEC;
    }
}
