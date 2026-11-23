
package fun.qu_an.minecraft.asyncparticles.client.mixin.core.particle.gpu_acceleration;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import fun.qu_an.minecraft.asyncparticles.client.addon.ParticleEngineAddon;
import fun.qu_an.minecraft.asyncparticles.client.compat.opallight.OpalLightCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.opallight.OpalLightEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.TaskHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.ParticleHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.GpuParticleBehavior;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.IParticleRenderer;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl.MappingFailure;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.AsyncTickBehavior;
import net.minecraft.client.particle.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Collection;
import java.util.Map;
import java.util.Queue;

@Mixin(value = ParticleEngine.class, priority = 1500)
public abstract class MixinParticleEngine implements ParticleEngineAddon {
	@Shadow
	public Map<ParticleRenderType, Queue<Particle>> particles;

	@Shadow
	protected abstract void tickParticleList(Collection<Particle> collection);

	@ModifyExpressionValue(method = "countParticles", at = @At(value = "INVOKE", target = "Ljava/util/stream/IntStream;sum()I"))
	private int modifyCount(int i) {
		return i + GpuParticleBehavior.getInstance().getGpuParticles().values().stream().mapToInt(Collection::size).sum();
	}

	@WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Ljava/util/Queue;add(Ljava/lang/Object;)Z"))
	public boolean wrapAdd(Queue<?> instance, Object e, Operation<Boolean> original) {
		if (ConfigHelper.isGpuParticles()
			&& e instanceof TextureSheetParticle tsp
			&& GpuParticleBehavior.getInstance().canRenderFast(tsp)) {
			GpuParticleBehavior.getInstance().onAddGpu(tsp);
			GpuParticleBehavior.getInstance().getGpuParticles().computeIfAbsent(tsp.getRenderType(), k -> ParticleHelper.newParticleQueue()).add(tsp);
		} else {
			original.call(instance, e);
		}
		return true;
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	@Inject(method = "tick", order = 500, at = @At("TAIL"))
	private void tickTail(CallbackInfo ci) {
		if (!ConfigHelper.isGpuParticles()) {
			return;
		}
		AsyncTickBehavior tickBehavior = AsyncTickBehavior.getInstance();
		GpuParticleBehavior gpuParticleBehavior = GpuParticleBehavior.getInstance();
		int publishedCapacity = 0;
		if (tickBehavior.isTailTick()) {
			try {
				publishedCapacity = gpuParticleBehavior.flushBufferAndSwap();
			} catch (MappingFailure e) {
				gpuParticleBehavior.onMappingFailure(e);
				return;
			}
		}
		int sum = 0;
		boolean tickAsync = ConfigHelper.isAsyncParticleTick() && tickBehavior.isParticlePhase();
		TaskHelper taskHelper = tickBehavior.getTickTaskManager();
		Map<ParticleRenderType, Queue<TextureSheetParticle>> gpuParticles = gpuParticleBehavior.getGpuParticles();
		for (Map.Entry<ParticleRenderType, Queue<TextureSheetParticle>> entry : gpuParticles.entrySet()) {
			Queue<TextureSheetParticle> queue = entry.getValue();
			int size = queue.size();
			if (size == 0) {
				continue;
			}
			sum += size;
			if (!tickAsync || tickBehavior.shouldSyncRenderType(entry.getKey().getClass())) {
				ParticleHelper.tickGpuParticles(() -> tickParticleList((Collection) queue));
			} else {
				ParticleRenderType renderType = entry.getKey();
				ParticleHelper.tickGpuParticles(() -> tickParticleList(tickBehavior.getSyncGpuParticles(renderType)));
				taskHelper.addTask(() -> ParticleHelper.tickGpuParticles(() -> tickParticleList((Collection) queue)));
			}
		}
		if (tickAsync) {
			taskHelper.groupTasks(true);
		}
		if (!tickBehavior.isTailTick()) {
			return;
		}
		gpuParticleBehavior.setUpNextTickRendering(Math.max(publishedCapacity, sum));
		IParticleRenderer renderer = gpuParticleBehavior.getOrCreateRenderer();
		try {
			renderer.prepareBuffer();
		} catch (MappingFailure e) {
			gpuParticleBehavior.onMappingFailure(e);
			return;
		}
		if (!tickAsync && ConfigHelper.isTickRendererOnMainThread()) {
			asyncparticles$tickRenderer(renderer);
		} else {
			if (OpalLightEarlyCompat.AVAILABLE && sum != 0 && ConfigHelper.isOpalLightFixGpuCompat()) {
				OpalLightCompat.capture();
			}
			taskHelper.addTask(() -> asyncparticles$tickRenderer(renderer));
		}
	}

	@Unique
	private void asyncparticles$tickRenderer(IParticleRenderer renderer) {
		renderer.tick(GpuParticleBehavior.getInstance().getPerTickCameraPos(), GpuParticleBehavior.getInstance().getGpuParticles());
	}
}
