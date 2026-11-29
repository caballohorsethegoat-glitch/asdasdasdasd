package com.dronmod.client;

import com.dronmod.entity.PetDroneEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.MobEntityRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;

public class PetDroneRenderer extends MobEntityRenderer<PetDroneEntity, BakedDroneModel<PetDroneEntity>> {

    public PetDroneRenderer(EntityRendererFactory.Context ctx) {
        super(ctx, new BakedDroneModel<>(0.6f), 0.25f);
    }

    @Override
    public void render(PetDroneEntity entity, float yaw, float tickDelta, MatrixStack matrices,
                       VertexConsumerProvider vertexConsumers, int light) {
        super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light);
    }

    @Override
    public Identifier getTexture(PetDroneEntity entity) {
        return entity.getKind() == 1 ? PetTextures.CALDITO : PetTextures.get(entity.getColor());
    }
}
