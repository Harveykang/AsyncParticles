package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.opallight;

import fun.qu_an.minecraft.asyncparticles.client.compat.opallight.OpalLightCompat;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ParticleEngine.class, priority = 99)
public abstract class MixinParticleEngine_Early {
	@Shadow
	protected ClientLevel level;

	@Inject(method = "destroy",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;getShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/shapes/VoxelShape;"))
	private void fixBlackDestroyParticle1(BlockPos blockPos, BlockState blockState, CallbackInfo ci) {
		if (ThreadUtil.isOnMainThread() && ConfigHelper.isGpuParticles() && ConfigHelper.isOpalLightDestructionColorPrediction()) {
			OpalLightCompat.beginDestroy(level, blockPos, blockState);
		}
	}

}
