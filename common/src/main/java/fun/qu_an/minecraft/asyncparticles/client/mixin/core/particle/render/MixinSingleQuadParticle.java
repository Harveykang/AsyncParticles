package fun.qu_an.minecraft.asyncparticles.client.mixin.core.particle.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.particle.SingleQuadParticle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import static fun.qu_an.minecraft.asyncparticles.client.core.particle.ParticleHelper.colorChannel;

@Mixin(SingleQuadParticle.class)
public abstract class MixinSingleQuadParticle {
	@Redirect(method = "renderVertex", at = @At(value = "INVOKE",
		target = "Lcom/mojang/blaze3d/vertex/VertexConsumer;setColor(FFFF)Lcom/mojang/blaze3d/vertex/VertexConsumer;"))
	private static VertexConsumer setColor(VertexConsumer consumer, float r, float g, float b, float a) {
		return consumer.setColor(colorChannel(r), colorChannel(g), colorChannel(b), colorChannel(a));
	}
}
