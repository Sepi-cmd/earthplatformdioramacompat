package dev.sepi.earthdiorama.mixin;

import dev.sepi.earthdiorama.EarthDioramaBridge;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "io.earthplatform.minecraft.cubic.compat.CubicMaps", remap = false)
public class CubicMapsMixin {
    @Inject(method = "columnChanged", at = @At("HEAD"), remap = false)
    private static void earthdiorama$columnChanged(ClientLevel level, int cx, int cz, CallbackInfo ci) {
        EarthDioramaBridge.columnChanged(level, cx, cz);
    }

    @Inject(method = "leave", at = @At("HEAD"), remap = false)
    private static void earthdiorama$leave(CallbackInfo ci) {
        EarthDioramaBridge.leave();
    }
}
