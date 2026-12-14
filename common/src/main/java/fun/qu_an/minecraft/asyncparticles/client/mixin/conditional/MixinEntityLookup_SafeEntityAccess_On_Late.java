package fun.qu_an.minecraft.asyncparticles.client.mixin.conditional;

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

@Mixin(value = EntityLookup.class, priority = 1500)
public class MixinEntityLookup_SafeEntityAccess_On_Late<T extends EntityAccess> {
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
		if (!(byUuid instanceof ConcurrentMap<?, ?>)) {
			byUuid = new SingleWriterMap<>(ThreadUtil::isOnMainThread, byUuid);
		}
	}
}
