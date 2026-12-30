package fun.qu_an.minecraft.asyncparticles.client.mixin.conditional;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.EntityStorageHelper;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongSets;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collections;
import java.util.stream.LongStream;
import java.util.stream.Stream;

@Mixin(value = EntitySectionStorage.class, priority = 1500)
public class MixinEntitySectionStorage_SafeEntityAccess_Off<T extends EntityAccess> {
	@Inject(method = "getSection", at = @At("HEAD"), cancellable = true)
	private void onGetSection(CallbackInfoReturnable<EntitySection<T>> cir) {
		if (EntityStorageHelper.isReadBlocked()) {
			cir.cancel();
		}
	}

	@WrapMethod(method = "getAllChunksWithExistingSections")
	private LongSet onGetChunks(Operation<LongSet> original) {
		return EntityStorageHelper.isReadBlocked() ? LongSets.EMPTY_SET : original.call();
	}

	@WrapMethod(method = "forEachAccessibleNonEmptySection")
	private void onForEachSection(AABB box, AbortableIterationConsumer<EntitySection<T>> consumer, Operation<Void> original) {
		if (!EntityStorageHelper.isReadBlocked()) {
			original.call(box, consumer);
		}
	}

	@WrapMethod(method = "getExistingSectionPositionsInChunk")
	private LongStream onGetSectionPositions(long chunk, Operation<LongStream> original) {
		return EntityStorageHelper.isReadBlocked() ? LongStream.empty() : original.call(chunk);
	}

	@WrapMethod(method = "getExistingSectionsInChunk")
	private Stream<EntitySection<T>> onGetSections(long chunk, Operation<Stream<EntitySection<T>>> original) {
		return EntityStorageHelper.isReadBlocked() ? Stream.empty() : original.call(chunk);
	}

	@Dynamic
	@WrapMethod(method = "lithiumIterateEntitiesInTrackedSections()Ljava/lang/Iterable;", remap = false, require = 0, expect = 0)
	private Iterable<T> onTrackedEntities(Operation<Iterable<T>> original) {
		return EntityStorageHelper.isReadBlocked() ? Collections.emptyList() : original.call();
	}
}
