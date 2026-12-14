package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.polytone;

import com.llamalad7.mixinextras.injector.ModifyReceiver;
import com.llamalad7.mixinextras.sugar.Local;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneParticleTypeAddon;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.GpuParticleBehavior;
import net.mehvahdjukaar.polytone.particle.CustomParticleType;
import net.mehvahdjukaar.polytone.particle.RotationMode;
import net.mehvahdjukaar.polytone.particle.RotationProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

@Mixin(value = CustomParticleType.class, remap = false)
public abstract class MixinCustomParticleType implements PolytoneParticleTypeAddon {
	@Shadow
	@Final
	private RotationProvider rotationProvider;
	@Shadow
	@Final
	private CustomParticleType.RenderMode renderMode;
	@Shadow
	@Final
	private ResourceLocation model;

	@Unique
	private boolean asyncparticles$simpleQuad;

	@Inject(method = "<init>", at = @At("RETURN"))
	private void cacheSimpleQuad(CallbackInfo ci) {
		asyncparticles$simpleQuad = model == null && rotationProvider == RotationMode.LOOK_AT_XYZ
			&& (renderMode == CustomParticleType.RenderMode.TERRAIN
			|| renderMode == CustomParticleType.RenderMode.OPAQUE
			|| renderMode == CustomParticleType.RenderMode.TRANSLUCENT
			|| renderMode == CustomParticleType.RenderMode.LIT);
	}

	@Override
	public boolean asyncparticles$isSimpleQuad() {
		return asyncparticles$simpleQuad;
	}

	@Inject(method = "setStateHack", at = @At("HEAD"), cancellable = true)
	private static void setSpawnState(BlockState state, CallbackInfo ci) {
		PolytoneCompat.SPAWN_STATE.set(state);
		ci.cancel();
	}

	@ModifyReceiver(method = "createParticle", at = @At(value = "INVOKE", remap = false,
		target = "Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;"))
	private Map<?, ?> selectExclusionQueue(Map<?, ?> queues, Object layer, @Local CustomParticleType.Instance particle) {
		if (ConfigHelper.isPolytoneGpuRendering() && ((PolytoneParticleAddon) particle).asyncparticles$canRenderFast()) {
			return GpuParticleBehavior.getInstance().getGpuParticles();
		}
		return queues;
	}
}
