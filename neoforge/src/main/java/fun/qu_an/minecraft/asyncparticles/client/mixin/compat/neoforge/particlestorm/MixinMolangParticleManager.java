package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.neoforge.particlestorm;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormEngineAddon;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.player.LocalPlayer;
import org.mesdag.particlestorm.PSClientConfigs;
import org.mesdag.particlestorm.api.IDepthPrepassParticleType;
import org.mesdag.particlestorm.api.IMolangParticleInstance;
import org.mesdag.particlestorm.particle.MolangParticleEngine;
import org.mesdag.particlestorm.particle.MolangParticleManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Iterator;
import java.util.Map;
import java.util.Queue;

@Mixin(value = MolangParticleManager.class, remap = false)
public abstract class MixinMolangParticleManager implements ParticleStormEngineAddon {
	@Shadow @Final protected Reference2ObjectOpenHashMap<ParticleRenderType, Queue<IMolangParticleInstance>> groupedParticles;
	@Shadow @Final protected Queue<IMolangParticleInstance> particlesToAdd;

	@Override
	public Map<ParticleRenderType, Queue<IMolangParticleInstance>> asyncparticles$getGroupedParticles() {
		return groupedParticles;
	}

	@Override
	public Queue<IMolangParticleInstance> asyncparticles$getParticlesToAdd() {
		return particlesToAdd;
	}

	@Inject(method = "tick", at = @At("TAIL"))
	private void publishTick(Minecraft minecraft, LocalPlayer player, CallbackInfo ci) {
		if ((Object) this == MolangParticleEngine.INSTANCE && ConfigHelper.isParticleStormGpuRendering()) {
			ParticleStormCompat.afterTick(groupedParticles, minecraft.gameRenderer.getMainCamera());
		}
	}

	@WrapOperation(method = "renderParticles", at = @At(value = "INVOKE", target = "Ljava/util/Queue;iterator()Ljava/util/Iterator;"))
	private Iterator<IMolangParticleInstance> renderLayer(Queue<IMolangParticleInstance> queue,
	                                                    Operation<Iterator<IMolangParticleInstance>> original,
	                                                    @Local ParticleRenderType type,
	                                                    @Local(argsOnly = true) Camera camera,
	                                                    @Local(argsOnly = true) float partialTick,
	                                                    @Share("depthLayer") LocalRef<ParticleRenderType> depthLayer) {
		if ((Object) this == MolangParticleEngine.INSTANCE) {
			Iterator<IMolangParticleInstance> cpu = ParticleStormCompat.render(type, camera, partialTick);
			if (cpu != null) {
				if (PSClientConfigs.depthPrepass && type instanceof IDepthPrepassParticleType) {
					depthLayer.set(type);
				}
				return cpu;
			}
		}
		return original.call(queue);
	}

	// Both the empty-mesh and CPU-mesh paths return to the layer iterator after their color draws.
	@Inject(method = "renderParticles", at = @At(value = "INVOKE", target = "Lit/unimi/dsi/fastutil/objects/ObjectIterator;hasNext()Z"))
	private void finishPreviousLayer(CallbackInfo ci, @Share("depthLayer") LocalRef<ParticleRenderType> depthLayer) {
		ParticleRenderType type = depthLayer.get();
		if (type != null) {
			ParticleStormCompat.renderDepth(type);
			depthLayer.set(null);
		}
	}

	@Inject(method = {"clearScene", "removeAll"}, at = @At("HEAD"))
	private void releaseRenderer(CallbackInfo ci) {
		if ((Object) this == MolangParticleEngine.INSTANCE) {
			ParticleStormCompat.release();
		}
	}
}
