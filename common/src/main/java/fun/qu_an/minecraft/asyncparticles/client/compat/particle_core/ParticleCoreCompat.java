package fun.qu_an.minecraft.asyncparticles.client.compat.particle_core;

import fun.qu_an.minecraft.asyncparticles.client.addon.GpuParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormParticle;
import me.fzzyhmstrs.particle_core.PcConfig;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

public class ParticleCoreCompat {
	public static boolean shouldExtractParticle(SingleQuadParticle particle, Vec3 cameraPosition) {
		if (ParticleStormEarlyCompat.SUPPORTED && particle instanceof ParticleStormParticle storm) {
			Vector3f pos = storm.asyncparticles$getLocalSpaceRenderPosition();
			if (pos != null) {
				return PcConfig.INSTANCE.shouldRenderParticle(pos.x, pos.y, pos.z, cameraPosition);
			}
		}
		return shouldRenderParticle((GpuParticleAddon) particle, cameraPosition);
	}

	public static boolean shouldRenderParticle(GpuParticleAddon gpuParticle, Vec3 cameraPosition) {
		return PcConfig.INSTANCE.shouldRenderParticle(gpuParticle.asyncparticles$getX(), gpuParticle.asyncparticles$getY(), gpuParticle.asyncparticles$getZ(), cameraPosition);
	}
}
