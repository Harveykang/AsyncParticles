package fun.qu_an.minecraft.asyncparticles.client.mixin.conditional;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.EntityStorageHelper;
import net.minecraft.util.ClassInstanceMultiMap;
import org.spongepowered.asm.mixin.*;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

@Mixin(value = ClassInstanceMultiMap.class)
public class MixinClassInstanceMultiMap_SafeEntityAccess_Off {
	@WrapMethod(method = "getAllInstances")
	public List<?> onGetAllInstances(Operation<List<?>> original) {
		if (!EntityStorageHelper.isReadBlocked()) {
			return original.call();
		}
		return Collections.emptyList();
	}

	@WrapMethod(method = "iterator")
	public Iterator<?> onIterator(Operation<Iterator<?>> original) {
		if (!EntityStorageHelper.isReadBlocked()) {
			return original.call();
		}
		return Collections.emptyIterator();
	}

	@WrapMethod(method = "find")
	public Collection<?> onFind(Class<?> class_, Operation<Collection<?>> original) {
		if (!EntityStorageHelper.isReadBlocked()) {
			return original.call(class_);
		}
		return ModListHelper.PERFORMANT_LOADED ? new ArrayList<>(0) : Collections.emptyList();
	}
}
