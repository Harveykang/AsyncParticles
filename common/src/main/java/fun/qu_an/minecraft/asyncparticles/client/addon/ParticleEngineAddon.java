package fun.qu_an.minecraft.asyncparticles.client.addon;

import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.culling.Frustum;
import org.jetbrains.annotations.ApiStatus;

import java.util.function.Predicate;

@ApiStatus.Internal
public interface ParticleEngineAddon {
	void asyncparticles$initializeQueues();

	void asyncparticles$switchToDeferredQueue();

	void asyncparticles$switchToTickQueue();

	void asyncparticles$addDefers();

	void asyncparticle$addRenderType(ParticleRenderType particleRenderType);

	void asyncparticle$setFrustum(Frustum asyncparticle$frustum);

	Frustum asyncparticle$getFrustum();

	void asyncparticles$discardParticlesToAdd();

	void asyncparticles$removeParticleIf(Predicate<Particle> predicate);
}
