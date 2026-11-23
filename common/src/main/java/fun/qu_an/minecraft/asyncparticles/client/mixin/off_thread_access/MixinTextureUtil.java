package fun.qu_an.minecraft.asyncparticles.client.mixin.off_thread_access;

import com.mojang.blaze3d.platform.TextureUtil;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = TextureUtil.class, priority = 500)
public class MixinTextureUtil {
	@Inject(method = "releaseTextureId", remap = false, at = @At("HEAD"), cancellable = true)
	private static void releaseTextureId(int i, CallbackInfo ci) {
		if (ThreadUtil.isOnParticleThread()) {
			ci.cancel();
			ThreadUtil.enqueueClientTask(() -> TextureUtil.releaseTextureId(i));
		}
	}
}
