package fun.qu_an.minecraft.asyncparticles.client.mixin.conditional;

import fun.qu_an.minecraft.asyncparticles.client.core.particle.EntityStorageHelper;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.CheckedSingleWriterMap;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.blending.BlendingData;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.ConcurrentMap;

@Mixin(value = LevelChunk.class)
public abstract class MixinLevelChunk_SafeBlockEntityMap_Off extends ChunkAccess {
	@Shadow
	@Final
	private Level level;

	public MixinLevelChunk_SafeBlockEntityMap_Off(ChunkPos chunkPos, UpgradeData upgradeData, LevelHeightAccessor levelHeightAccessor, Registry<Biome> biomeRegistry, long inhabitedTime, @Nullable LevelChunkSection[] sections, @Nullable BlendingData blendingData) {
		super(chunkPos, upgradeData, levelHeightAccessor, biomeRegistry, inhabitedTime, sections, blendingData);
	}

	@Inject(method = "getBlockEntity(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/chunk/LevelChunk$EntityCreationType;)Lnet/minecraft/world/level/block/entity/BlockEntity;",
		order = 500, at = @At("HEAD"), cancellable = true)
	private void onGetBlockEntity(BlockPos pos,
								  LevelChunk.EntityCreationType creationType,
								  CallbackInfoReturnable<BlockEntity> cir) {
		if (ThreadUtil.isOnParticleThread()) {
			cir.setReturnValue(blockEntities.get(pos));
		}
	}

	@Inject(method = {
		"<init>(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/ChunkPos;)V",
		"<init>(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/world/level/chunk/UpgradeData;Lnet/minecraft/world/ticks/LevelChunkTicks;Lnet/minecraft/world/ticks/LevelChunkTicks;J[Lnet/minecraft/world/level/chunk/LevelChunkSection;Lnet/minecraft/world/level/chunk/LevelChunk$PostLoadProcessor;Lnet/minecraft/world/level/levelgen/blending/BlendingData;)V"
	}, order = 1500, at = @At("RETURN"))
	private void onInit1(CallbackInfo ci) {
		if (level.isClientSide) {
			if (!(blockEntities instanceof CheckedSingleWriterMap) && !(blockEntities instanceof ConcurrentMap)) {
				blockEntities = new CheckedSingleWriterMap<>(ThreadUtil::isOnMainThread, EntityStorageHelper::isBeWriteApproved,
					false, blockEntities);
			}
			if (!(pendingBlockEntities instanceof CheckedSingleWriterMap) && !(pendingBlockEntities instanceof ConcurrentMap)) {
				pendingBlockEntities = new CheckedSingleWriterMap<>(ThreadUtil::isOnMainThread, EntityStorageHelper::isBeWriteApproved,
					false, pendingBlockEntities);
			}
		}
	}
}
