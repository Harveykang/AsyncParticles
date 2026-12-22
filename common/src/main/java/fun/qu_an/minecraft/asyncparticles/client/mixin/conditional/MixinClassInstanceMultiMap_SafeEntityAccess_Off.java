package fun.qu_an.minecraft.asyncparticles.client.mixin.conditional;

import com.google.common.collect.ImmutableList;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.Diagnostic;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.EntityStorageHelper;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import net.minecraft.util.ClassInstanceMultiMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

@Mixin(ClassInstanceMultiMap.class)
public class MixinClassInstanceMultiMap_SafeEntityAccess_Off {
	@Shadow
	@Final
	private List<?> allInstances;
	@Shadow
	@Final
	private Map<Class<?>, List<?>> byClass;

	@WrapMethod(method = "getAllInstances")
	public List<?> onGetAllInstances(Operation<List<?>> original) {
		return !ModListHelper.ASYNC_LOADED && EntityStorageHelper.isReadBlocked() ? Collections.emptyList() : original.call();
	}

	@WrapMethod(method = "iterator")
	public Iterator<?> onIterator(Operation<Iterator<?>> original) {
		if (!ThreadUtil.isOnParticleThread()) {
			return original.call();
		}
		if (ModListHelper.ASYNC_LOADED) {
			return allInstances instanceof CopyOnWriteArrayList<?> ? original.call() : ImmutableList.copyOf(allInstances).iterator();
		}
		Diagnostic.illegalEntityStorageAccess();
		return Collections.emptyIterator();
	}

	@WrapMethod(method = "find")
	public Collection<?> onFind(Class<?> type, Operation<Collection<?>> original) {
		if (!ThreadUtil.isOnParticleThread()) {
			return original.call(type);
		}
		if (ModListHelper.ASYNC_LOADED) {
			// The type-specific list must also support iteration after find releases Async's lock.
			Collection<?> result = original.call(type);
			return byClass.get(type) instanceof CopyOnWriteArrayList<?> ? result : ImmutableList.copyOf(result);
		}
		Diagnostic.illegalEntityStorageAccess();
		return Collections.emptyList();
	}
}
