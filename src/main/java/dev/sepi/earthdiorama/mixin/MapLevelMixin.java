package dev.sepi.earthdiorama.mixin;

import dev.sepi.earthdiorama.EarthDioramaCompatMod;
import io.earthplatform.minecraft.cubic.Cubic;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "dev.diorama.render.MapLevel", remap = false)
public class MapLevelMixin {
    @Shadow
    @Final
    @Mutable
    private int minY;

    @Shadow
    @Final
    @Mutable
    private int maxY;

    @Inject(method = "<init>(IIILjava/nio/file/Path;Z)V", at = @At("RETURN"), remap = false)
    private void earthdiorama$cubicBounds(int minY, int maxY, int roof, java.nio.file.Path folder,
                                          boolean savedOnly, CallbackInfo ci) {
        if (savedOnly) {
            return;
        }
        Level level = Minecraft.getInstance().level;
        if (level == null || !Cubic.isCubic(level.dimension())) {
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            EarthDioramaCompatMod.LOGGER.warn("MapLevel created in cubic world without a player; keeping vanilla bounds");
            return;
        }
        int cubeY = Math.floorDiv(player.getBlockY(), 16);
        this.minY = (cubeY - Cubic.VERTICAL_RADIUS) << 4;
        this.maxY = (cubeY + Cubic.VERTICAL_RADIUS + 1) << 4;
        EarthDioramaCompatMod.LOGGER.info("Cubic map bounds set to Y {}..{}", this.minY, this.maxY);
    }
}
