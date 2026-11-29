package com.dronmod;

import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroup;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.text.Text;

import java.util.HashSet;
import java.util.Set;

public class ModItems {
    /** Items resistentes a explosiones y fuego (lo comprueba ItemEntityMixin). */
    public static final Set<Item> TOUGH = new HashSet<>();

    public static final Item DRON_CORE = tough("dron_core");
    public static final Item DRON_SCRAP = tough("dron_scrap");
    public static final Item DRON_BRAIN = tough("dron_brain");
    public static final Item DRON_BRAIN_HACKED = tough("dron_brain_hacked");
    public static final Item DRON_BATTERY = tough("dron_battery");

    public static final Item EVIL_DRONE_BLOCK = Registry.register(Registries.ITEM, DronMod.id("evil_drone_block"),
            new BlockItem(ModBlocks.EVIL_DRONE, new Item.Settings().fireproof()));
    public static final Item PET_DRONE_BLOCK = Registry.register(Registries.ITEM, DronMod.id("pet_drone_block"),
            new BlockItem(ModBlocks.PET_DRONE, new Item.Settings().fireproof()));

    public static final Item CALDITO_BLOCK = Registry.register(Registries.ITEM, DronMod.id("caldito_mascota"),
            new BlockItem(ModBlocks.CALDITO, new Item.Settings().fireproof()));

    static {
        TOUGH.add(CALDITO_BLOCK);
        TOUGH.add(EVIL_DRONE_BLOCK);
        TOUGH.add(PET_DRONE_BLOCK);
    }

    public static final ItemGroup GROUP = Registry.register(Registries.ITEM_GROUP, DronMod.id("main"),
            FabricItemGroup.builder()
                    .icon(() -> new ItemStack(DRON_CORE))
                    .displayName(Text.translatable("itemGroup.dronmod"))
                    .entries((ctx, entries) -> {
                        entries.add(DRON_SCRAP);
                        entries.add(DRON_CORE);
                        entries.add(DRON_BRAIN);
                        entries.add(DRON_BRAIN_HACKED);
                        entries.add(DRON_BATTERY);
                        entries.add(EVIL_DRONE_BLOCK);
                        entries.add(PET_DRONE_BLOCK);
                        entries.add(CALDITO_BLOCK);
                    })
                    .build());

    private static Item tough(String name) {
        Item item = Registry.register(Registries.ITEM, DronMod.id(name), new Item(new Item.Settings().fireproof()));
        TOUGH.add(item);
        return item;
    }

    public static void init() {
    }
}
