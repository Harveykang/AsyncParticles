package fun.qu_an.minecraft.asyncparticles.client.mixin.conditional;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.compat.async.AsyncCompat;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.SingleWriterInt2ObjectLinkedMap;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.SingleWriterMap;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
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
import java.util.concurrent.ConcurrentMap;

@Mixin(EntityLookup.class)
public class MixinEntityLookup_SafeEntityAccess_On<T extends EntityAccess> {
	@Shadow
	@Final
	@Mutable
	private Int2ObjectMap<T> byId;
	@Shadow
	@Final
	@Mutable
	private Map<UUID, T> byUuid;

	@Inject(method = "<init>", order = 1500, at = @At("RETURN"))
	private void onInit(CallbackInfo ci) {
		if (!ThreadUtil.isOnMainThread()) {
			return;
		}
		if (!ModListHelper.ASYNC_LOADED || !AsyncCompat.isConcurrent(byId)) {
			byId = new SingleWriterInt2ObjectLinkedMap<>(ThreadUtil::isOnMainThread, byId);
		}
		if (!(byUuid instanceof ConcurrentMap<?, ?>)) {
			byUuid = new SingleWriterMap<>(ThreadUtil::isOnMainThread, byUuid);
		}
	}

	@WrapMethod(method = "getEntity(Ljava/util/UUID;)Lnet/minecraft/world/level/entity/EntityAccess;")
	private T onGetEntity(UUID uuid, Operation<T> original) {
		return uuid == null && ThreadUtil.isOnClientTickThread() ? null : original.call(uuid);
	}
}
