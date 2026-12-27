package dev.sepi.earthdiorama.mixin;

import dev.diorama.render.MapLevel;
import dev.sepi.earthdiorama.EarthDioramaBridge;
import io.earthplatform.minecraft.cubic.Cubic;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "dev.diorama.MapSession", remap = false)
public class MapSessionMixin {
    @Shadow
    @Final
    private ClientLevel level;

    @Shadow
    @Final
    private MapLevel map;

    @Inject(method = "updateSavedChunks", at = @At("HEAD"), cancellable = true, remap = false)
    private void earthdiorama$skipCarrierSaveImport(net.minecraft.client.Minecraft mc, CallbackInfo ci) {
        if (Cubic.isCubic(this.level.dimension())) {
            ci.cancel();
        }
    }

    @Inject(method = "schedule", at = @At("HEAD"), cancellable = true, remap = false)
    private void earthdiorama$skipCarrierSnapshots(int chunkX, int chunkZ, long delayMs, int[] box, CallbackInfo ci) {
        if (Cubic.isCubic(this.level.dimension())) {
            ci.cancel();
        }
    }

    @Inject(method = "tickSession", at = @At("HEAD"), remap = false)
    private void earthdiorama$tick(net.minecraft.client.Minecraft mc, CallbackInfo ci) {
        EarthDioramaBridge.tick(this.level, this.map);
    }
}
