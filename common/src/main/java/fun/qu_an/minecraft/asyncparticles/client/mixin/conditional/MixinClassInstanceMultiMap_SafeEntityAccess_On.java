package fun.qu_an.minecraft.asyncparticles.client.mixin.conditional;

import com.google.common.collect.ImmutableList;
import com.llamalad7.mixinextras.expression.Definition;
import com.llamalad7.mixinextras.expression.Expression;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.AsyncReadArrayList;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.EntityIndexRequests;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.SingleWriterClassCache;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import net.minecraft.util.ClassInstanceMultiMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Mixin(value = ClassInstanceMultiMap.class, priority = 1500)
public class MixinClassInstanceMultiMap_SafeEntityAccess_On {
	@Final
	@Mutable
	@Shadow
	private Map<Class<?>, List<?>> byClass;

	@Mutable
	@Final
	@Shadow
	private List<?> allInstances;

	@Inject(method = "<init>", at = @At("RETURN"))
	private void newHashMap(Class<?> baseClass, CallbackInfo ci) {
		if (!ThreadUtil.isOnMainThread()) {
			return;
		}
		if (!ModListHelper.ASYNC_LOADED || !(allInstances instanceof CopyOnWriteArrayList<?>)) {
			AsyncReadArrayList<?> instances = new AsyncReadArrayList<>(allInstances, true, ThreadUtil::isOnMainThread);
			allInstances = instances;
			if (!(byClass instanceof ConcurrentMap<?, ?>)) {
				byClass = new SingleWriterClassCache(byClass, baseClass, instances);
			}
		}
	}

	@Definition(id = "baseClass", field = "Lnet/minecraft/util/ClassInstanceMultiMap;baseClass:Ljava/lang/Class;")
	@Definition(id = "isAssignableFrom", method = "Ljava/lang/Class;isAssignableFrom(Ljava/lang/Class;)Z", remap = false)
	@Expression("this.baseClass.isAssignableFrom(?)")
	@ModifyExpressionValue(method = "find", at = @At("MIXINEXTRAS:EXPRESSION"), require = 0, expect = 0)
	private boolean asyncparticles$allowTypeQuery(boolean assignable) {
		return assignable || byClass instanceof SingleWriterClassCache;
	}

	@WrapOperation(method = "find", at = @At(value = "INVOKE",
		target = "Ljava/util/Collections;unmodifiableCollection(Ljava/util/Collection;)Ljava/util/Collection;", remap = false), require = 0, expect = 0)
	private <T> Collection<T> asyncparticles$readOnlyView(Collection<T> source, Operation<Collection<T>> original) {
		return ThreadUtil.isOnClientTickThread() && source instanceof AsyncReadArrayList<T> aral ? aral.readOnlyView() : original.call(source);
	}

	@WrapMethod(method = "find")
	private <T> Collection<T> asyncparticles$find(Class<T> type, Operation<Collection<T>> original) {
		if (!ThreadUtil.isOnClientTickThread() || !(byClass instanceof SingleWriterClassCache cache)) {
			Collection<T> result = original.call(type);
			return ModListHelper.ASYNC_LOADED && ThreadUtil.isOnParticleThread()
				&& !(byClass.get(type) instanceof CopyOnWriteArrayList<?>) ? ImmutableList.copyOf(result) : result;
		}
		if (((AsyncReadArrayList<?>) allInstances).isOwnerThread()) {
			int generation = cache.generation();
			Collection<T> result = original.call(type);
			// Some mods put a list then return that same local list, ignoring Map.put's result.
			return generation == cache.generation() ? result : cache.readView(type);
		}
		Collection<T> cached = cache.cachedReadView(type);
		return cached != null ? cached : EntityIndexRequests.requestIndex(cache, type, (ClassInstanceMultiMap<?>) (Object) this);
	}
}
