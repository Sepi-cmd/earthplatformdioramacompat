package dev.sepi.earthdiorama.mixin;

import dev.sepi.earthdiorama.EarthDioramaBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "dev.diorama.render.gpu.GpuBakeCheck", remap = false)
public class GpuBakeCheckMixin {
    @Inject(method = "open", at = @At("HEAD"), remap = false)
    private static void earthdiorama$clearStaleMark(String device, CallbackInfo ci) {
        EarthDioramaBridge.clearStaleGpuMark();
    }
}
