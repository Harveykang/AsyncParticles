package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.polytone;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.VertexConsumer;
import fun.qu_an.minecraft.asyncparticles.client.addon.GpuParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.addon.ParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneParticleTypeAddon;
import net.mehvahdjukaar.polytone.particle.CustomParticleType;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CustomParticleType.Instance.class)
public abstract class MixinCustomParticleInstance extends TextureSheetParticle
	implements PolytoneParticleAddon, ParticleAddon, GpuParticleAddon {
	@Shadow(remap = false)
	@Final
	protected CustomParticleType type;
	@Unique
	private boolean asyncparticles$lockTickAndRender;

	protected MixinCustomParticleInstance(ClientLevel level, double x, double y, double z) {
		super(level, x, y, z);
	}

	@Override
	public boolean shouldCull() {
		return ((PolytoneParticleTypeAddon) type).asyncparticles$isSimpleQuad();
	}

	@Override
	public boolean asyncparticles$canRenderFast() {
		return ((Object) this).getClass() == CustomParticleType.Instance.class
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
	public int asyncparticles$getOColor() {
		return FastColor.ABGR32.color(
			(int) (alpha * 255.0f) & 255,
			(int) (bCol * 255.0f) & 255,
			(int) (gCol * 255.0f) & 255,
			(int) (rCol * 255.0f) & 255);
	}

	@Override
	public int asyncparticles$getColor(int oColor) {
		return oColor;
	}

	@ModifyExpressionValue(method = "<init>", at = @At(value = "FIELD", remap = false,
		target = "Lnet/mehvahdjukaar/polytone/particle/CustomParticleType;STATE_HACK",
		opcode = Opcodes.GETSTATIC))
	private BlockState getSpawnState(BlockState original) {
		return PolytoneCompat.SPAWN_STATE.get();
	}

	@Inject(method = "<init>", at = @At("RETURN"))
	private void preserveCustomGeometry(CallbackInfo ci) {
		asyncparticles$lockTickAndRender = PolytoneCompat.shouldLock(this);
	}

	@WrapOperation(method = "superRenderModified", remap = false, at = @At(value = "INVOKE", remap = true,
		target = "Lcom/mojang/blaze3d/vertex/VertexConsumer;color(FFFF)Lcom/mojang/blaze3d/vertex/VertexConsumer;"))
	private VertexConsumer clampColor(VertexConsumer consumer, float red, float green, float blue, float alpha,
									  Operation<VertexConsumer> original) {
		return original.call(consumer, Mth.clamp(red, 0f, 1f), Mth.clamp(green, 0f, 1f),
			Mth.clamp(blue, 0f, 1f), Mth.clamp(alpha, 0f, 1f));
	}
}
