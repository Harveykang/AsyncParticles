package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.create;

import fun.qu_an.minecraft.asyncparticles.client.compat.create.ContraptionRainBlocking;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = LevelRenderer.class, priority = 100)
public class MixinLevelRenderer_Rain_Early {
	@Shadow
	private @Nullable ClientLevel level;

	@Inject(method = "tickRain", at = @At("HEAD"))
	private void onTickRain(Camera camera,
	                        CallbackInfo ci) {
		BlockPos blockPos = camera.getBlockPosition();
		ContraptionRainBlocking.tickRainBlocking(
			level,
			blockPos.getX(),
			blockPos.getZ(),
			ConfigHelper.getTickRainBlockingRange());
	}
}
