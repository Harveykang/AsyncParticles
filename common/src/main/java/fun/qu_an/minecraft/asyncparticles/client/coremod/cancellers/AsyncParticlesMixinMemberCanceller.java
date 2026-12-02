package fun.qu_an.minecraft.asyncparticles.client.coremod.cancellers;

import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.coremod.mixin_extension.member_canceller.MixinMemberCanceller;

import java.util.List;

public class AsyncParticlesMixinMemberCanceller implements MixinMemberCanceller {
	@Override
	public boolean preCancel(List<String> targetClassNames, String mixinClassName) {
		return switch (mixinClassName) {
			case "einstein.subtle_effects.mixin.client.particle.ParticleEngineMixin",
			     "io.github.fabricators_of_create.porting_lib.mixin.client.ParticleEngineMixin",
			     "com.moepus.flerovium.mixins.Particle.ParticleEngineMixin",
			     "team.teampotato.ruok.mixin.minecraft.ParticleManagerMixin",
			     "team.teampotato.ruok.mixin.minecraft.particle.ParticleManagerMixin",
			     "net.diebuddies.mixins.weather.MixinParticleEngine",
			     "foundry.veil.mixin.performance.client.PerformanceLevelRendererMixin",
			     "me.fzzyhmstrs.particle_core.mixins.ParticleManagerAsyncMixin"
				-> true;
			case "qouteall.imm_ptl.core.mixin.client.particle.MixinParticleEngine" -> ImmPtlEarlyCompat.AVAILABLE;
			default -> false;
		};
	}

	@Override
	public boolean shouldCancelMethod(List<String> targetClassNames, String mixinClassName, List<String> targetMethodDescs, String mixinMethodName, String mixinMethodDesc) {
		return switch (mixinClassName) {
			case "einstein.subtle_effects.mixin.client.particle.ParticleEngineMixin" ->
				"shouldRenderParticle".equals(mixinMethodName); // FIXME how can i get it work...
			// See mixin.fabric.porting_lib_base.MixinMixinParticleEngine
			case "io.github.fabricators_of_create.porting_lib.mixin.client.ParticleEngineMixin" ->
				"addCustomRenderTypes".equals(mixinMethodName);
			case "com.moepus.flerovium.mixins.Particle.ParticleEngineMixin" ->
				"skipGeneratingAABB".equals(mixinMethodName) || "FastFrustumCheck".equals(mixinMethodName);
			case "net.diebuddies.mixins.weather.MixinParticleEngine" ->
				"tick".equals(mixinMethodName);
			case "qouteall.imm_ptl.core.mixin.client.particle.MixinParticleEngine" ->
				// The compatibility mixin handles remote-level ticks.
				ImmPtlEarlyCompat.AVAILABLE && "onTickParticle".equals(mixinMethodName);
			case "foundry.veil.mixin.performance.client.PerformanceLevelRendererMixin" ->
				"clearParticlesColor".equals(mixinMethodName);
			case "me.fzzyhmstrs.particle_core.mixins.ParticleManagerAsyncMixin" ->
				"particle_core_synchronizeParticleAdds".equals(mixinMethodName) || "particle_core_asyncParticleTicking".equals(mixinMethodName);
			case "team.teampotato.ruok.mixin.minecraft.ParticleManagerMixin" ->
				"tick".equals(mixinMethodName);
			case "team.teampotato.ruok.mixin.minecraft.particle.ParticleManagerMixin" ->
				"tick".equals(mixinMethodName);
			default -> false;
		};
	}

	@Override
	public boolean shouldCancelField(List<String> targetClassNames, String mixinClassName, String mixinFieldName, String mixinFieldDesc) {
		return false;
	}
}
