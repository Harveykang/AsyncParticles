package fun.qu_an.minecraft.asyncparticles.client.mixin.conditional;

import fun.qu_an.minecraft.asyncparticles.client.core.particle.EntityStorageHelper;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.CheckedSingleWriterMap;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import net.minecraft.core.Registry;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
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

import java.util.concurrent.ConcurrentMap;

@Mixin(value = LevelChunk.class, priority = 1500)
public abstract class MixinLevelChunk_SafeBlockEntityMap_Off_Late extends ChunkAccess {
	@Shadow
	@Final
	private Level level;

	public MixinLevelChunk_SafeBlockEntityMap_Off_Late(ChunkPos chunkPos, UpgradeData upgradeData, LevelHeightAccessor levelHeightAccessor, Registry<Biome> biomeRegistry, long inhabitedTime, @Nullable LevelChunkSection[] sections, @Nullable BlendingData blendingData) {
		super(chunkPos, upgradeData, levelHeightAccessor, biomeRegistry, inhabitedTime, sections, blendingData);
	}

	@Inject(method = {
		"<init>(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/ChunkPos;)V",
		"<init>(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/world/level/chunk/UpgradeData;Lnet/minecraft/world/ticks/LevelChunkTicks;Lnet/minecraft/world/ticks/LevelChunkTicks;J[Lnet/minecraft/world/level/chunk/LevelChunkSection;Lnet/minecraft/world/level/chunk/LevelChunk$PostLoadProcessor;Lnet/minecraft/world/level/levelgen/blending/BlendingData;)V"
	}, at = @At("RETURN"))
	private void onInit1(CallbackInfo ci) {
		if (level.isClientSide) {
			if (!(blockEntities instanceof CheckedSingleWriterMap<?, ?>) && !(blockEntities instanceof ConcurrentMap<?, ?>)) {
				blockEntities = new CheckedSingleWriterMap<>(ThreadUtil::isOnMainThread, EntityStorageHelper::isBeWriteApproved,
					false, blockEntities);
			}
			if (!(pendingBlockEntities instanceof CheckedSingleWriterMap<?, ?>) && !(pendingBlockEntities instanceof ConcurrentMap<?, ?>)) {
				pendingBlockEntities = new CheckedSingleWriterMap<>(ThreadUtil::isOnMainThread, EntityStorageHelper::isBeWriteApproved,
					false, pendingBlockEntities);
			}
		}
	}
}
