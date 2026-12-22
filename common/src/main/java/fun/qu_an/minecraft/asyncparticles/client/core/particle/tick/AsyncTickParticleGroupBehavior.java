package fun.qu_an.minecraft.asyncparticles.client.core.particle.tick;

import fun.qu_an.minecraft.asyncparticles.client.addon.AsyncTickableParticleGroup;
import fun.qu_an.minecraft.asyncparticles.client.compat.Mappings;
import net.minecraft.client.particle.ParticleGroup;

public class AsyncTickParticleGroupBehavior {
	public static final String TICK_PARTICLES_METHOD = Mappings.getTickParticlesMethod();

	public static boolean canTickAsync(ParticleGroup<?> group) {
		if (!(group instanceof AsyncTickableParticleGroup)) {
			return false;
		}
		try {
			return group.getClass().getMethod(TICK_PARTICLES_METHOD).getDeclaringClass() == ParticleGroup.class;
		} catch (NoSuchMethodException e) {
			return false;
		}
	}
}
