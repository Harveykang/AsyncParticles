package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.polytone;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import fun.qu_an.minecraft.asyncparticles.client.addon.GpuParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.addon.ParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneParticleTypeAddon;
import net.mehvahdjukaar.polytone.content.particle.custom.CustomParticleInstance;
import net.mehvahdjukaar.polytone.content.particle.custom.CustomParticleType;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.util.ARGB;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CustomParticleInstance.class)
public abstract class MixinCustomParticleInstance extends SingleQuadParticle implements PolytoneParticleAddon, ParticleAddon, GpuParticleAddon {
	protected MixinCustomParticleInstance(ClientLevel level, double x, double y, double z) {
		super(level, x, y, z, null);
	}

	@Shadow(remap = false)
	@Final
	public CustomParticleType type;
	@Unique
	private boolean asyncparticles$lockTickAndRender;
	@Shadow(remap = false)
	private float oAlpha;
	@Shadow(remap = false)
	private float oBCol;
	@Shadow(remap = false)
	private float oGCol;
	@Shadow(remap = false)
	private float oRCol;

	@Override
	public boolean asyncparticles$canRenderFast() {
		return ((Object) this).getClass() == CustomParticleInstance.class
			&& getGroup() == ParticleRenderType.SINGLE_QUADS
			&& ((PolytoneParticleTypeAddon) type).asyncparticles$isSimpleQuad();
	}

	@Override
	public boolean asyncparticles$shouldLockTickAndRender() {
		return asyncparticles$lockTickAndRender;
	}

	@Override
	public boolean asyncparticles$isStaticLight() {
		return true;
	}

	@Override
	public double asyncparticles$getXo() {
		return xo + ((PolytoneParticleTypeAddon) type).asyncparticles$getWorldOffset().x;
	}

	@Override
	public double asyncparticles$getYo() {
		return yo + ((PolytoneParticleTypeAddon) type).asyncparticles$getWorldOffset().y;
	}

	@Override
	public double asyncparticles$getZo() {
		return zo + ((PolytoneParticleTypeAddon) type).asyncparticles$getWorldOffset().z;
	}

	@Override
	public double asyncparticles$getX() {
		return x + ((PolytoneParticleTypeAddon) type).asyncparticles$getWorldOffset().x;
	}

	@Override
	public double asyncparticles$getY() {
		return y + ((PolytoneParticleTypeAddon) type).asyncparticles$getWorldOffset().y;
	}

	@Override
	public double asyncparticles$getZ() {
		return z + ((PolytoneParticleTypeAddon) type).asyncparticles$getWorldOffset().z;
	}

	@Override
	public int asyncparticles$getOColor() {
		return ARGB.color(
			(int) (oAlpha * 255.0f) & 255,
			(int) (oBCol * 255.0f) & 255,
			(int) (oGCol * 255.0f) & 255,
			(int) (oRCol * 255.0f) & 255);
	}

	@Override
	public int asyncparticles$getColor(int oColor) {
		return ARGB.color(
			(int) (alpha * 255.0f) & 255,
			(int) (bCol * 255.0f) & 255,
			(int) (gCol * 255.0f) & 255,
			(int) (rCol * 255.0f) & 255);
	}

	@Inject(method = "<init>", at = @At("RETURN"))
	private void onInit(CallbackInfo ci) {
		asyncparticles$lockTickAndRender = PolytoneCompat.shouldLock(this);
	}

	@WrapMethod(method = "tick")
	private void tickWithRenderState(Operation<Void> original) {
		if (!asyncparticles$lockTickAndRender) {
			original.call();
			return;
		}
		synchronized (this) {
			original.call();
			asyncparticles$setTicked();
		}
	}

	@WrapMethod(method = "extract")
	private void extractWithTickState(QuadParticleRenderState state, Camera camera, float partialTick, Operation<Void> original) {
		if (!asyncparticles$lockTickAndRender) {
			original.call(state, camera, partialTick);
			return;
		}
		synchronized (this) {
			if (partialTick > 1f && asyncparticles$isTicked()) {
				partialTick -= 1f;
			}
			original.call(state, camera, partialTick);
		}
	}
}
