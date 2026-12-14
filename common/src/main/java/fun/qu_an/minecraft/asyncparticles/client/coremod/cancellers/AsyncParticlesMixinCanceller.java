package fun.qu_an.minecraft.asyncparticles.client.coremod.cancellers;

import com.bawnorton.mixinsquared.api.MixinCanceller;
import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;

import java.util.List;

public class AsyncParticlesMixinCanceller implements MixinCanceller {
	@Override
	public boolean shouldCancel(List<String> targetClassNames, String mixinClassName) {
		return switch (mixinClassName) {
			case "com.moepus.flerovium.mixins.Particle.ParticleEngineMixin",
				 "com.moepus.flerovium.mixins.Particle.ParticleMixin",
//				 "net.diebuddies.mixins.ocean.MixinParticleEngine", // Physics mod
				 "indi.yunherry.weather.mixin.MixinParticle",
				 "me.thosea.badoptimizations.forge.mixin.particle.MixinParticleEngine",
				 "me.thosea.badoptimizations.fabric.mixin.particle.MixinParticleEngine",
				 "forge.me.thosea.badoptimizations.mixin.MixinParticleManager",
				 "fabric.me.thosea.badoptimizations.mixin.MixinParticleManager"
				-> true;
			// see fun.qu_an.minecraft.asyncparticles.client.compat.particle_core.ParticleCoreEarlyCompat#initEarly
			case "me.fzzyhmstrs.particle_core.mixins.ParticleMoveAdjustMixin" -> ModListHelper.VS_LOADED;
			default -> false;
		};
	}
}
