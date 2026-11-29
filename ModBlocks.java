package com.dronmod;

import com.dronmod.block.CalditoBlock;
import com.dronmod.block.DroneBlock;
import com.dronmod.block.DroneBlockEntity;
import com.dronmod.block.PetDroneBlock;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.sound.BlockSoundGroup;

public class ModBlocks {
    private static AbstractBlock.Settings settings() {
        return AbstractBlock.Settings.create().strength(2.5f, 1200.0f).requiresTool().nonOpaque()
                .sounds(BlockSoundGroup.METAL);
    }

    public static final DroneBlock EVIL_DRONE = Registry.register(Registries.BLOCK, DronMod.id("evil_drone_block"),
            new DroneBlock(settings()));
    public static final PetDroneBlock PET_DRONE = Registry.register(Registries.BLOCK, DronMod.id("pet_drone_block"),
            new PetDroneBlock(settings()));

    public static final CalditoBlock CALDITO = Registry.register(Registries.BLOCK, DronMod.id("caldito_mascota"),
            new CalditoBlock(settings()));

    public static final BlockEntityType<DroneBlockEntity> DRONE_BE = Registry.register(Registries.BLOCK_ENTITY_TYPE,
            DronMod.id("drone_block"),
            FabricBlockEntityTypeBuilder.create(DroneBlockEntity::new, EVIL_DRONE, PET_DRONE, CALDITO).build());

    public static void init() {
    }
}
