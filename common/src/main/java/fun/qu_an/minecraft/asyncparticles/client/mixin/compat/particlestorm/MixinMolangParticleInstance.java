package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.particlestorm;

import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormParticle;
import fun.qu_an.minecraft.asyncparticles.client.compat.sodium.SodiumSpriteTracker;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.mesdag.particlestorm.particle.MolangParticleInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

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
		return asyncparticles$invoke_getLightColor(partialTickTime);
	}
}
