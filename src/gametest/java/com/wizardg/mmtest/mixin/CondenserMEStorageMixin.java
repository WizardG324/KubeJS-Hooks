package com.wizardg.mmtest.mixin;

import appeng.api.stacks.AEKey;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

// Swaps out the call that 'test:per_power' hooks, which has to keep working
@Mixin(targets = "appeng.blockentity.misc.CondenserMEStorage")
public abstract class CondenserMEStorageMixin {
    @Redirect(method = "insert", at = @At(value = "INVOKE", target = "Lappeng/api/stacks/AEKey;getAmountPerOperation()I"))
    private int amountPerOperation(AEKey key) {
        return key.getAmountPerOperation();
    }
}
