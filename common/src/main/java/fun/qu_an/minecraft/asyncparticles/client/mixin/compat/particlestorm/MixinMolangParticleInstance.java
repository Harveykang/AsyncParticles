package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.particlestorm;

import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormParticle;
import fun.qu_an.minecraft.asyncparticles.client.compat.sodium.SodiumSpriteTracker;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.mesdag.particlestorm.particle.MolangParticleInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MolangParticleInstance.class, remap = false)
public abstract class MixinMolangParticleInstance implements ParticleStormParticle {
	@Shadow
	protected float[] billboardSize;
	@Shadow
	protected float xRot;
	@Shadow
	protected float yRot;
	@Shadow
	protected float xRotO;
	@Shadow
	protected float yRotO;

	@Shadow
	public abstract TextureAtlasSprite getSprite();

	@Shadow
	protected abstract int getLightCoords(float partialTick);

	@Unique
	private int asyncparticles$gpuGeneration;

	@Override
	public int asyncparticles$getGpuGeneration() {
		return asyncparticles$gpuGeneration;
	}

	@Override
	public void asyncparticles$setGpuGeneration(int generation) {
		asyncparticles$gpuGeneration = generation;
	}

	@Inject(method = "extract", at = @At("HEAD"), cancellable = true)
	private void skipGpuParticle(CallbackInfo ci) {
		if (ParticleStormCompat.isGpuParticle(asyncparticles$gpuGeneration)) {
			ci.cancel();
		}
	}

	@Override
	public void asyncparticles$postTick(long address, boolean appending) {
		if (ModListHelper.SODIUM_LOADED) {
			SodiumSpriteTracker.markSpriteActive(getSprite());
		}
	}

	@Override
	public float[] asyncparticles$getBillboardSize() {
		return billboardSize;
	}

	@Override
	public float asyncparticles$getXRot() {
		return xRot;
	}

	@Override
	public float asyncparticles$getYRot() {
		return yRot;
	}

	@Override
	public float asyncparticles$getXRotO() {
		return xRotO;
	}

	@Override
	public float asyncparticles$getYRotO() {
		return yRotO;
	}

	@Override
	public int asyncparticles$getParticleStormLight(float partialTickTime) {
		return getLightCoords(partialTickTime);
	}
}
