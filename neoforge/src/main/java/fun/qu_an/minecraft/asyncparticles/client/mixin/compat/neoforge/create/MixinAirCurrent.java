package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.neoforge.create;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.simibubi.create.content.kinetics.fan.AirCurrent;
import com.simibubi.create.content.kinetics.fan.IAirCurrentSource;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.AsyncReadArrayList;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;

@Mixin(value = AirCurrent.class, remap = false)
public class MixinAirCurrent {
	@Shadow
	public List<?> segments;
	@Unique
	private boolean asyncparticles$isClient;

	@Inject(method = "<init>", at = @At("RETURN"))
	private void asyncparticles$onInit(IAirCurrentSource source, CallbackInfo ci) {
		// A fan block entity can construct its air current before it has a level.
		asyncparticles$isClient = ThreadUtil.isOnClientTickThread();
		if (asyncparticles$isClient) {
			segments = new AsyncReadArrayList<>(segments, false, ThreadUtil::isOnMainThread);
		}
	}

	@WrapOperation(method = "rebuild", at = @At(value = "INVOKE", target = "Ljava/util/List;clear()V"))
	public void redirectRebuildClear(List<?> instance, Operation<Void> original, @Share("localSegs") LocalRef<List<?>> localSegs) {
		if (!asyncparticles$isClient) {
			original.call(instance);
		} else if (instance instanceof AsyncReadArrayList<?> aral && aral.isOwnerThread()) {
			original.call(instance);
			localSegs.set(aral);
		} else {
			localSegs.set(new ArrayList<>());
		}
	}

	@WrapOperation(method = "rebuild", at = @At(value = "INVOKE", target = "Ljava/util/List;add(Ljava/lang/Object;)Z"))
	public boolean redirectRebuildAdd(List<Object> instance, Object e, Operation<Boolean> original, @Share("localSegs") LocalRef<List<Object>> localSegs) {
		List<Object> segs = localSegs.get();
		if (segs == null) {
			return original.call(instance, e);
		}
		return segs.add(e);
	}

	@Inject(method = "rebuild", at = {
		@At(value = "INVOKE", target = "Lcom/simibubi/create/content/kinetics/fan/AirCurrent;findAffectedHandlers()V"),
		@At("RETURN")
	})
	private void asyncparticles$publishSegments(CallbackInfo ci, @Share("localSegs") LocalRef<List<?>> localSegs) {
		List<?> segs = localSegs.get();
		if (segs != null) {
			segments = segs instanceof AsyncReadArrayList<?> ? segs : new AsyncReadArrayList<>(segs, false, ThreadUtil::isOnMainThread);
			localSegs.set(null);
		}
	}
}
