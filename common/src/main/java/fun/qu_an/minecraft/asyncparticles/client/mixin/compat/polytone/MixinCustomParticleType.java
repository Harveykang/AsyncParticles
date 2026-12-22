package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.polytone;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReceiver;
import com.llamalad7.mixinextras.sugar.Local;
import fun.qu_an.minecraft.asyncparticles.client.addon.GpuParticleGroup;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneParticleTypeAddon;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import net.mehvahdjukaar.polytone.content.particle.custom.*;
import net.minecraft.client.particle.ParticleGroup;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Queue;

@Mixin(value = CustomParticleType.class, remap = false)
public abstract class MixinCustomParticleType implements PolytoneParticleTypeAddon {
	@Shadow
	@Final
	protected IRotationProvider rotationProvider;
	@Shadow
	@Final
	protected ParticleRenderMode renderType;
	@Shadow
	@Final
	protected CustomParticleType.RenderOffset offset;

	@Unique
	private boolean asyncparticles$simpleQuad;

	@Inject(method = "<init>", at = @At("RETURN"))
	private void cacheSimpleQuad(CallbackInfo ci) {
		asyncparticles$simpleQuad = rotationProvider == RotationMode.LOOK_AT_XYZ
			&& offset.camera() == 0.0f
			&& (renderType == ParticleRenderMode.TERRAIN
			|| renderType == ParticleRenderMode.SOLID
			|| renderType == ParticleRenderMode.CUTOUT
			|| renderType == ParticleRenderMode.OPAQUE
			|| renderType == ParticleRenderMode.TRANSLUCENT);
	}

	@Override
	public boolean asyncparticles$isSimpleQuad() {
		return asyncparticles$simpleQuad;
	}

	@Override
	public Vec3 asyncparticles$getWorldOffset() {
		return offset.world();
	}

	@ModifyExpressionValue(method = "createParticle", remap = true, at = @At(value = "INVOKE", remap = false,
		target = "Lnet/mehvahdjukaar/polytone/content/config/OptionHolder;get()Ljava/lang/Object;"))
	private Object initParticlesAsync(Object offThread,
									  @SuppressWarnings("UnresolvedLocalCapture")
									  @Local(ordinal = 0) CustomParticleInstance particle) {
		if (offThread == Boolean.FALSE || !ConfigHelper.isPolytoneAsyncTick()) {
			return offThread;
		}
		if (ConfigHelper.isGpuOnlyAsyncParticleTick() || ConfigHelper.isPolytoneGpuOnlyAsyncTick()) {
			return false;
		}
		// GPU particles must finish init before the main thread appends their rendering data.
		if (ConfigHelper.isPolytoneGpuRendering() && ((PolytoneParticleAddon) particle).asyncparticles$canRenderFast()) {
			return false;
		}
		return offThread;
	}

	/**
	 * Before Polytone 26.3-6.9.2.
	 * @see MixinExclusionGrid#selectExclusionQueue
	 */
	@ModifyReceiver(method = "createParticle", remap = true, require = 0, expect = 0, at = @At(value = "INVOKE", remap = false,
		target = "Ljava/util/Queue;iterator()Ljava/util/Iterator;"))
	private Queue<?> selectExclusionQueue(Queue<?> queue, @Local CustomParticleInstance particle, @Local ParticleGroup<?> group) {
		if (ConfigHelper.isPolytoneGpuRendering() && group instanceof GpuParticleGroup gpuGroup
			&& ((PolytoneParticleAddon) particle).asyncparticles$canRenderFast()) {
			return gpuGroup.asyncparticles$getGpuParticles();
		}
		return queue;
	}
}
