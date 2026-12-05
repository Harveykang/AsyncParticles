package fun.qu_an.minecraft.asyncparticles.client.mixin.conditional;

import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.compat.async.AsyncCompat;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.SingleWriterLong2ObjectMap;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.SingleWriterLongSortedSet;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongSortedSet;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.level.entity.EntitySectionStorage;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = EntitySectionStorage.class, priority = 1500)
public class MixinEntitySectionStorage_SafeEntityAccess_On<T extends EntityAccess> {
	@Shadow
	@Final
	@Mutable
	private Long2ObjectMap<EntitySection<T>> sections;
	@Shadow
	@Final
	@Mutable
	private LongSortedSet sectionIds;

	@Inject(method = "<init>", at = @At("RETURN"))
	private void onInit(CallbackInfo ci) {
		if (!ThreadUtil.isOnMainThread()) {
			return;
		}
		if (!ModListHelper.ASYNC_LOADED || !AsyncCompat.isConcurrent(sections)) {
			sections = new SingleWriterLong2ObjectMap<>(ThreadUtil::isOnMainThread, sections);
		}
		if (!ModListHelper.ASYNC_LOADED || !AsyncCompat.isConcurrent(sectionIds)) {
			LongSortedSet ids = new SingleWriterLongSortedSet(ThreadUtil::isOnMainThread);
			ids.addAll(sectionIds);
			sectionIds = ids;
		}
	}
}
