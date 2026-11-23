package fun.qu_an.minecraft.asyncparticles.client.mixin.conditional;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.EntityStorageHelper;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntityLookup;
import net.minecraft.world.level.entity.EntityTypeTest;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Collections;
import java.util.UUID;

@Mixin(value = EntityLookup.class, priority = 1500)
public class MixinEntityLookup_SafeEntityAccess_Off<T extends EntityAccess> {
	@WrapMethod(method = "getEntity(I)Lnet/minecraft/world/level/entity/EntityAccess;")
	private T onGetEntity(int id, Operation<T> original) {
		return EntityStorageHelper.isReadBlocked() ? null : original.call(id);
	}

	@WrapMethod(method = "getEntity(Ljava/util/UUID;)Lnet/minecraft/world/level/entity/EntityAccess;")
	private T onGetEntity(UUID uuid, Operation<T> original) {
		return EntityStorageHelper.isReadBlocked() ? null : original.call(uuid);
	}

	@WrapMethod(method = "count")
	private int onCount(Operation<Integer> original) {
		return EntityStorageHelper.isReadBlocked() ? 0 : original.call();
	}

	@WrapMethod(method = "getEntities")
	private <U extends T> void onGetEntities(EntityTypeTest<T, U> type,
			AbortableIterationConsumer<U> consumer, Operation<Void> original) {
		if (!EntityStorageHelper.isReadBlocked()) {
			original.call(type, consumer);
		}
	}

	@WrapOperation(method = "getAllEntities", at = @At(value = "INVOKE",
		target = "Lcom/google/common/collect/Iterables;unmodifiableIterable(Ljava/lang/Iterable;)Ljava/lang/Iterable;"))
	private Iterable<T> onGetAllEntities(Iterable<T> iterable, Operation<Iterable<T>> original) {
		if (!ThreadUtil.isOnClientTickThread()) {
			return original.call(iterable);
		}
		return EntityStorageHelper.isReadBlocked() ? Collections.emptyList() : EntityStorageHelper.guardReads(iterable);
	}
}
