package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.forge.photon_editor;

import com.bawnorton.mixinsquared.TargetHandler;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.GpuParticleBehavior;
import fun.qu_an.minecraft.asyncparticles.client.util.CombinedIterable;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleRenderType;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Desc;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.HashMap;
import java.util.Queue;
import java.util.Set;

@Mixin(value = ParticleEngine.class, priority = 1500)
public abstract class MixinParticleEngine {
	@Dynamic
	@TargetHandler(
		mixin = "com.lowdragmc.photon.forge.core.mixins.no_iris.ParticleEngineMixin",
		name = "iris$selectParticlesToRender"
	)
	@ModifyExpressionValue(method = "@MixinSquared:Handler", remap = false, require = 1,
		at = @At(value = "NEW", target = "(Ljava/util/Map;)Ljava/util/HashMap;"))
	private HashMap<ParticleRenderType, Queue<Particle>> addGpuRenderTypes(HashMap<ParticleRenderType, Queue<Particle>> map) {
		for (ParticleRenderType type : GpuParticleBehavior.getInstance().getGpuParticles().keySet()) {
			map.putIfAbsent(type, null);
		}
		return map;
	}

	@SuppressWarnings("DisallowedTargetInsn")
	@Dynamic
	@Redirect(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;Lnet/minecraft/client/renderer/LightTexture;Lnet/minecraft/client/Camera;FLnet/minecraft/client/renderer/culling/Frustum;)V",
		remap = false, at = @At(value = "INVOKE",
		desc = @Desc(owner = CombinedIterable.class, value = "ofIdentitySet", args = {Set.class, Set.class}, ret = Set.class)))
	private Set<ParticleRenderType> useFilteredRenderTypes(Set<ParticleRenderType> gpuTypes, Set<ParticleRenderType> filteredTypes) {
		return filteredTypes;
	}
}
