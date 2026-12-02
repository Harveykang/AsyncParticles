package fun.qu_an.minecraft.asyncparticles.client.mixin.off_thread_access;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ClientChunkCache.class, priority = 500)
public abstract class MixinClientChunkCache {
	@Shadow
	public abstract void onLightUpdate(LightLayer layer, SectionPos pos);

	@WrapOperation(method = "getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/LevelChunk;", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/multiplayer/ClientChunkCache$Storage;getChunk(I)Lnet/minecraft/world/level/chunk/LevelChunk;"), require = 0)
	private LevelChunk getChunkDuringResize(@Coerce Object storage, int index, Operation<LevelChunk> original) {
		try {
			return original.call(storage, index);
		} catch (IndexOutOfBoundsException e) {
			if (ThreadUtil.isOnParticleThread()) {
				return null; // Vanilla handles a missing slot, including its empty-chunk fallback.
			}
			throw e;
		}
	}

	@Inject(method = "onLightUpdate", at = @At("HEAD"), cancellable = true)
	public void onLightUpdateWrap(LightLayer layer, SectionPos pos, CallbackInfo ci) {
		if (ThreadUtil.isOnParticleThread()) {
			ci.cancel();
			ThreadUtil.enqueueClientTask(() -> this.onLightUpdate(layer, pos));
		}
	}
}
