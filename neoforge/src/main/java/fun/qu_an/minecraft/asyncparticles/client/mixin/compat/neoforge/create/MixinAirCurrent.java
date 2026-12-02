package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.neoforge.create;

import com.simibubi.create.content.kinetics.fan.AirCurrent;
import com.simibubi.create.content.kinetics.fan.IAirCurrentSource;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.AsyncReadArrayList;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(value = AirCurrent.class, remap = false)
public class MixinAirCurrent {
	@Shadow
	public List<?> segments;

	@Inject(method = "<init>", at = @At("RETURN"))
	private void asyncparticles$onInit(IAirCurrentSource source, CallbackInfo ci) {
		// A fan block entity can construct its air current before it has a level.
		if (ThreadUtil.isOnClientTickThread()) {
			segments = new AsyncReadArrayList<>(segments, true, ThreadUtil::isOnMainThread);
		}
	}
}
