package fun.qu_an.minecraft.asyncparticles.client.mixin.conditional;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.SingleWriterInt2ObjectLinkedMap;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.SingleWriterMap;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.UnsplitView;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntityLookup;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;
import java.util.UUID;

@Mixin(value = EntityLookup.class, priority = 9000)
public class MixinEntityLookup_SafeEntityAccess_On<T extends EntityAccess> {
	@Shadow
	@Final
	@Mutable
	private Int2ObjectMap<T> byId;
	@Shadow
	@Final
	@Mutable
	private Map<UUID, T> byUuid;

	@Inject(method = "<init>", at = @At("RETURN"))
	private void onInit(CallbackInfo ci) {
		if (!ThreadUtil.isOnMainThread()) {
			return;
		}
		byId = new SingleWriterInt2ObjectLinkedMap<>(ThreadUtil::isOnMainThread, byId);
		byUuid = new SingleWriterMap<>(ThreadUtil::isOnMainThread, byUuid);
	}

	@WrapMethod(method = "getEntity(Ljava/util/UUID;)Lnet/minecraft/world/level/entity/EntityAccess;")
	private T onGetEntity(UUID uuid, Operation<T> original) {
		return uuid == null && byId instanceof SingleWriterInt2ObjectLinkedMap<?> ? null : original.call(uuid);
	}

	@WrapOperation(method = "getAllEntities", at = @At(value = "INVOKE",
		target = "Lcom/google/common/collect/Iterables;unmodifiableIterable(Ljava/lang/Iterable;)Ljava/lang/Iterable;"))
	private Iterable<T> onGetAllEntities(Iterable<T> iterable, Operation<Iterable<T>> original) {
		return iterable instanceof SingleWriterInt2ObjectLinkedMap<T>.ValueCollection values
			? (UnsplitView<T>) values::readOnlyIterator : original.call(iterable);
	}
}
