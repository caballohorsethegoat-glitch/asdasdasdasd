package com.dronmod.client;

import com.dronmod.DronMod;
import com.dronmod.block.DroneBlock;
import com.dronmod.block.DroneBlockEntity;
import net.fabricmc.fabric.api.client.rendering.v1.BuiltinItemRendererRegistry;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Direction;
import org.joml.Quaternionf;

/** Dibuja el dron como bloque (y como item 3D) con su modelo. */
public class DroneBlockRenderer implements BlockEntityRenderer<DroneBlockEntity> {
    private static final Identifier EVIL = DronMod.id("textures/entity/dron.png");
    private static final Identifier CALDITO = DronMod.id("textures/entity/caldito.png");

    public DroneBlockRenderer(BlockEntityRendererFactory.Context ctx) {
    }

    /** variant: 0 dron maligno, 1 dron hackeado, 2 caldito */
    public static void draw(MatrixStack matrices, VertexConsumerProvider vcp, int light, int overlay,
                            int variant, Direction facing) {
        Identifier tex = variant == 2 ? CALDITO : (variant == 1 ? PetTextures.BASE : EVIL);
        VertexConsumer vc = vcp.getBuffer(RenderLayer.getEntityCutoutNoCull(tex));
        float s = variant == 2 ? 0.92f : 0.55f;
        matrices.push();
        matrices.translate(0.5, 0.0, 0.5);
        matrices.multiply(new Quaternionf().rotationY((float) Math.toRadians(180.0 - facing.asRotation())));
        matrices.scale(s, s, s);
        BakedDroneModel.renderStatic(variant == 2 ? 1 : 0, matrices, vc, light, overlay, 0xFFFFFFFF);
        matrices.pop();
    }

    @Override
    public void render(DroneBlockEntity entity, float tickDelta, MatrixStack matrices,
                       VertexConsumerProvider vertexConsumers, int light, int overlay) {
        if (!(entity.getCachedState().getBlock() instanceof DroneBlock block)) return;
        draw(matrices, vertexConsumers, light, overlay, block.variant(), entity.getCachedState().get(DroneBlock.FACING));
    }

    /** Los items de los bloques tambien se ven en 3D (inventario, mano, suelo). */
    public static void registerItems() {
        BuiltinItemRendererRegistry.INSTANCE.register(com.dronmod.ModItems.EVIL_DRONE_BLOCK,
                (ItemStack stack, ModelTransformationMode mode, MatrixStack m, VertexConsumerProvider v, int light, int overlay) ->
                        draw(m, v, light, overlay, 0, Direction.SOUTH));
        BuiltinItemRendererRegistry.INSTANCE.register(com.dronmod.ModItems.PET_DRONE_BLOCK,
                (ItemStack stack, ModelTransformationMode mode, MatrixStack m, VertexConsumerProvider v, int light, int overlay) ->
                        draw(m, v, light, overlay, 1, Direction.SOUTH));
        BuiltinItemRendererRegistry.INSTANCE.register(com.dronmod.ModItems.CALDITO_BLOCK,
                (ItemStack stack, ModelTransformationMode mode, MatrixStack m, VertexConsumerProvider v, int light, int overlay) ->
                        draw(m, v, light, overlay, 2, Direction.SOUTH));
    }
}
