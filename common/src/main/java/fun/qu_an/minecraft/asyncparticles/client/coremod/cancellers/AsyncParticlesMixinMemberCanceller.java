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
			     "io.github.fabricators_of_create.porting_lib.client.mixin.ParticleEngineMixin",
			     "me.fzzyhmstrs.particle_core.mixins.ParticleManagerAsyncMixin",
			     "team.teampotato.ruok.mixin.minecraft.ParticleManagerMixin",
			     "team.teampotato.ruok.mixin.minecraft.particle.ParticleManagerMixin" -> true;
			case "qouteall.imm_ptl.core.mixin.client.particle.MixinParticleGroup" -> ImmPtlEarlyCompat.AVAILABLE;
			default -> false;
		};
	}

	@Override
	public boolean shouldCancelMethod(List<String> targetClassNames, String mixinClassName, List<String> targetMethodDescs, String mixinMethodName, String mixinMethodDesc) {
		return switch (mixinClassName) {
			case "einstein.subtle_effects.mixin.client.particle.ParticleEngineMixin" ->
				"shouldRenderParticle".equals(mixinMethodName);
			case "io.github.fabricators_of_create.porting_lib.mixin.client.ParticleEngineMixin",
			     "io.github.fabricators_of_create.porting_lib.client.mixin.ParticleEngineMixin" ->
				"addCustomRenderTypes".equals(mixinMethodName);
			case "me.fzzyhmstrs.particle_core.mixins.ParticleManagerAsyncMixin" ->
				"particle_core_synchronizeParticleAdds".equals(mixinMethodName) || "particle_core_asyncParticleTicking".equals(mixinMethodName);
			case "team.teampotato.ruok.mixin.minecraft.ParticleManagerMixin" -> "tick".equals(mixinMethodName);
			case "team.teampotato.ruok.mixin.minecraft.particle.ParticleManagerMixin" -> "tick".equals(mixinMethodName);
			case "qouteall.imm_ptl.core.mixin.client.particle.MixinParticleGroup" ->
				ImmPtlEarlyCompat.AVAILABLE && "onTickParticle".equals(mixinMethodName);
			default -> false;
		};
	}

	@Override
	public boolean shouldCancelField(List<String> targetClassNames, String mixinClassName, String mixinFieldName, String mixinFieldDesc) {
		return false;
	}
}
