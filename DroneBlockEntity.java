package com.dronmod.block;

import com.dronmod.ModBlocks;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.util.math.BlockPos;

/** Solo existe para que el bloque se dibuje con el modelo 3D del dron (BlockEntityRenderer). */
public class DroneBlockEntity extends BlockEntity {
    public DroneBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.DRONE_BE, pos, state);
    }
}
