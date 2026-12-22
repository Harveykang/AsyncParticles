package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.particlestorm;

import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormParticle;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.mesdag.particlestorm.particle.MolangParticleInstance;
import org.mesdag.particlestorm.particle.ParticleEmitter;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(value = MolangParticleInstance.class, remap = false)
public abstract class MixinMolangParticleInstance_LocalSpace implements ParticleStormParticle {
	@Shadow
	protected ParticleEmitter emitter;
	@Shadow
	@Final
	protected Vector3f renderPosition;

	@Override
	@Nullable
	public Vector3f asyncparticles$getLocalSpaceRenderPosition() {
		return emitter != null && emitter.isLocalSpace() ? renderPosition : null;
	}
}
