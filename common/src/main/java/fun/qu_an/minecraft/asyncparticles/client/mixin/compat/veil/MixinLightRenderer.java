package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.veil;

import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.SingleWriterMap;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Collections;
import java.util.Map;

@Pseudo
@Mixin(targets = "foundry.veil.api.client.render.light.renderer.LightRenderer", remap = false)
public class MixinLightRenderer {
	@Mutable
	@Shadow
	@Final
	private Map<?, ?> renderers;

	@Mutable
	@Shadow
	@Final
	private Map<?, ?> renderersView;

	@Dynamic
	@Inject(method = "<init>", require = 0, at = @At("RETURN"))
	private void onInit(CallbackInfo ci) {
		renderers = new SingleWriterMap<>(ThreadUtil::isOnMainThread, renderers);
		renderersView = Collections.unmodifiableMap(renderers);
	}
}
