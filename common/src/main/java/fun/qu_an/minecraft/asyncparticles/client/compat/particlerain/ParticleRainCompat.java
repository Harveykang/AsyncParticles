package fun.qu_an.minecraft.asyncparticles.client.compat.particlerain;

import pigcart.particlerain.ParticleSpawner;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;

public class ParticleRainCompat {
	public static final VarHandle PARTICLE_COUNT;

	static {
		try {
			PARTICLE_COUNT = MethodHandles.lookup().findStaticVarHandle(ParticleSpawner.class, "particleCount", int.class);
		} catch (ReflectiveOperationException e) {
			throw new ExceptionInInitializerError(e);
		}
	}
}
