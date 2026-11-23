package fun.qu_an.minecraft.asyncparticles.client.mixin.conditional;

import com.bawnorton.mixinsquared.TargetHandler;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.EntityStorageHelper;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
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
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.util.Collections;
import java.util.function.Function;
import java.util.function.LongFunction;
import java.util.stream.LongStream;
import java.util.stream.Stream;

@Mixin(value = EntitySectionStorage.class, priority = 1500)
public class MixinEntitySectionStorage_SafeEntityAccess_Off<T extends EntityAccess> {
	@WrapMethod(method = "getSection")
	private EntitySection<T> onGetSection(long pos, Operation<EntitySection<T>> original) {
		return EntityStorageHelper.isReadBlocked() ? null : original.call(pos);
	}

	@WrapMethod(method = "count")
	private int onCount(Operation<Integer> original) {
		return EntityStorageHelper.isReadBlocked() ? 0 : original.call();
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

	@Dynamic
	@TargetHandler(
		mixin = "qouteall.imm_ptl.core.mixin.common.mc_util.MixinEntitySectionStorage",
		name = "ip_traverseSectionInBox"
	)
	@WrapMethod(method = "@MixinSquared:Handler", remap = false, require = 0, expect = 0)
	private <R> R onTraverseSectionInBox(int minX, int maxX, int minY, int maxY, int minZ, int maxZ,
										 Function<EntitySection<T>, R> visitor, Operation<R> original) {
		return EntityStorageHelper.isReadBlocked() ? null : original.call(minX, maxX, minY, maxY, minZ, maxZ, visitor);
	}

	@WrapMethod(method = "getExistingSectionPositionsInChunk")
	private LongStream onGetSectionPositions(long chunk, Operation<LongStream> original) {
		return EntityStorageHelper.isReadBlocked() ? LongStream.empty() : original.call(chunk);
	}

	// A stream opened on the owner can be consumed on a particle thread after its IDs were buffered.
	@ModifyArg(method = "getExistingSectionsInChunk", at = @At(value = "INVOKE", remap = false,
		target = "Ljava/util/stream/LongStream;mapToObj(Ljava/util/function/LongFunction;)Ljava/util/stream/Stream;"), index = 0)
	private LongFunction<EntitySection<T>> onStreamLookup(LongFunction<EntitySection<T>> lookup) {
		return ThreadUtil.isOnClientTickThread()
			? (key -> EntityStorageHelper.isReadBlocked() ? null : lookup.apply(key)) : lookup;
	}

	@Dynamic
	@WrapMethod(method = "lithium$IterateEntitiesInTrackedSections()Ljava/lang/Iterable;", remap = false, require = 0, expect = 0)
	private Iterable<T> onTrackedEntities(Operation<Iterable<T>> original) {
		if (!ThreadUtil.isOnClientTickThread()) {
			return original.call();
		}
		return EntityStorageHelper.isReadBlocked() ? Collections.emptyList() : EntityStorageHelper.guardReads(original.call());
	}

	@Dynamic
	@TargetHandler(
		mixin = "com.axalotl.async.common.mixin.entity.movement.EntitySectionStorageMixin",
		name = "getExistingSections"
	)
	@ModifyReturnValue(method = "@MixinSquared:Handler", at = @At("RETURN"), remap = false, require = 0, expect = 0)
	private Stream<EntitySection<T>> onGetExistingSections(Stream<EntitySection<T>> sections) {
		if (!ThreadUtil.isOnClientTickThread()) {
			return sections;
		}
		return ThreadUtil.isOnMainThread() ? sections.takeWhile(section -> !EntityStorageHelper.isReadBlocked()) : Stream.empty();
	}
}
