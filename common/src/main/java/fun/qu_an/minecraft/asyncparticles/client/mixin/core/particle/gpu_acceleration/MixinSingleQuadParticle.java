package fun.qu_an.minecraft.asyncparticles.client.mixin.core.particle.gpu_acceleration;

import fun.qu_an.minecraft.asyncparticles.client.addon.GpuParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.addon.ParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.compat.sodium.SodiumSpriteTracker;
import fun.qu_an.minecraft.asyncparticles.client.core.Diagnostic;
import fun.qu_an.minecraft.asyncparticles.client.util.ExceptionUtil;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.ARGB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(SingleQuadParticle.class)
public abstract class MixinSingleQuadParticle extends Particle implements GpuParticleAddon, ParticleAddon {
	@Unique
	private boolean asyncparticles$isGpuLightGot = false;

	protected MixinSingleQuadParticle(ClientLevel level, double x, double y, double z) {
		super(level, x, y, z);
	}

	@Shadow
	protected TextureAtlasSprite sprite;

	@Shadow
	public abstract float getQuadSize(float a);

	@Shadow
	public abstract float getU0();

	@Shadow
	public abstract float getV0();

	@Shadow
	public abstract float getU1();

	@Shadow
	public abstract float getV1();

	@Shadow
	public float oRoll;

	@Shadow
	public float roll;

	@Shadow
	public float alpha;

	@Shadow
	public float bCol;

	@Shadow
	public float gCol;

	@Shadow
	public float rCol;

	@Shadow
	public abstract SingleQuadParticle.Layer getLayer();

	@Redirect(method = "extractRotatedQuad(Lnet/minecraft/client/renderer/state/level/QuadParticleRenderState;Lorg/joml/Quaternionf;FFFF)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/util/ARGB;colorFromFloat(FFFF)I"))
	private static int packColor(float a, float r, float g, float b) {
		return ARGB.color(asyncparticles$colorChannel(a), asyncparticles$colorChannel(r), asyncparticles$colorChannel(g), asyncparticles$colorChannel(b));
	}

	@Unique
	private static int asyncparticles$colorChannel(float value) {
		return Math.min(255, Math.max(0, (int) (value * 255f)));
	}

	@Override
	public void asyncparticles$postTick(long address, boolean appending) {
		if (ModListHelper.SODIUM_LOADED) {
			SodiumSpriteTracker.record(sprite);
		}
	}

	@Override
	public boolean asyncparticles$shouldRender() {
		return true;
	}

	@Override
	public float asyncparticles$getQuadSize(float partialTickTime) {
		return getQuadSize(partialTickTime);
	}

	@Override
	public float asyncparticles$getU0() {
		return getU0();
	}

	@Override
	public float asyncparticles$getV0() {
		return getV0();
	}

	@Override
	public float asyncparticles$getU1() {
		return getU1();
	}

	@Override
	public float asyncparticles$getV1() {
		return getV1();
	}

	@Override
	public int asyncparticles$getGpuLightCoords(float deltaPartialTick) {
		if (!asyncparticles$isGpuLightGot) {
			// A workaround for level light update latency
			asyncparticles$isGpuLightGot = true;
			return asyncparticles$getCachedLight();
		}
		try {
			return getLightCoords(deltaPartialTick);
		} catch (Exception e) {
			if (ThreadUtil.isOnParticleThread()) {
				Diagnostic.onGetGpuLightFailure(e);
			} else {
				throw ExceptionUtil.toThrowDirectly(e);
			}
			return 0;
		}
	}

	@Override
	public double asyncparticles$getXo() {
		return xo;
	}

	@Override
	public double asyncparticles$getYo() {
		return yo;
	}

	@Override
	public double asyncparticles$getZo() {
		return zo;
	}

	@Override
	public double asyncparticles$getX() {
		return x;
	}

	@Override
	public double asyncparticles$getY() {
		return y;
	}

	@Override
	public double asyncparticles$getZ() {
		return z;
	}

	@Override
	public float asyncparticles$getORoll() {
		return oRoll;
	}

	@Override
	public float asyncparticles$getRoll() {
		return roll;
	}

	@Override
	public int asyncparticles$getOColor() {
		return ARGB.color( // ABGR
			(int) (alpha * 255.0f),
			(int) (bCol * 255.0f),
			(int) (gCol * 255.0f),
			(int) (rCol * 255.0f));
	}

	@Override
	public int asyncparticles$getColor(int oColor) {
		return ARGB.color((int) (alpha * 255.0f), oColor);
	}

	@Override
	public SingleQuadParticle.Layer asyncparticles$getLayer() {
		return getLayer();
	}

	public float asyncparticles$getAlpha() {
		return alpha;
	}

	public float asyncparticles$getRed() {
		return rCol;
	}

	public float asyncparticles$getGreen() {
		return gCol;
	}

	public float asyncparticles$getBlue() {
		return bCol;
	}
}
