package com.dronmod.mixin;

import com.dronmod.ModItems;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.registry.tag.DamageTypeTags;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Los items del dron no se destruyen con explosiones ni fuego. */
@Mixin(ItemEntity.class)
public abstract class ItemEntityMixin {
    @Inject(method = "damage", at = @At("HEAD"), cancellable = true, require = 0)
    private void dronmod$tough(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        ItemEntity self = (ItemEntity) (Object) this;
        if (ModItems.TOUGH.contains(self.getStack().getItem())
                && (source.isIn(DamageTypeTags.IS_EXPLOSION) || source.isIn(DamageTypeTags.IS_FIRE))) {
            cir.setReturnValue(false);
        }
    }
}
