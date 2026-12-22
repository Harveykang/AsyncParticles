package fun.qu_an.minecraft.asyncparticles.client.mixin.off_thread_access;

import fun.qu_an.minecraft.asyncparticles.client.core.Diagnostic;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.AsyncReadArrayList;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.RealThreadLocalRandomSource;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.WritableLevelData;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(value = ClientLevel.class, priority = 1500)
public abstract class MixinClientLevel extends Level {
	@Mutable
	@Shadow
	@Final
	private List<AbstractClientPlayer> players;

	protected MixinClientLevel(WritableLevelData levelData, ResourceKey<Level> dimension, RegistryAccess registryAccess, Holder<DimensionType> dimensionTypeRegistration, boolean isClientSide, int maxChainedNeighborUpdates) {
		super(levelData, dimension, registryAccess, dimensionTypeRegistration, isClientSide, maxChainedNeighborUpdates);
	}

	@Mutable
	@Shadow
	@Final
	private List<?> dragonParts;

	@Shadow
	public abstract void addEntity(Entity entity);

	@Shadow
	public abstract void removeEntity(int id, Entity.RemovalReason removalReason);

	@Inject(method = "addEntity", at = @At("HEAD"), cancellable = true, order = 500)
	private void onAddEntity(Entity entity, CallbackInfo ci) {
		if (ThreadUtil.isOnParticleThread()) {
			ci.cancel();
			ThreadUtil.enqueueClientTask(() -> {
				// The particle may have been discarded before its entity is added.
				if (!entity.isRemoved()) {
					this.addEntity(entity);
				}
			});
			Diagnostic.onWorkerEntityLifecycle();
		}
	}

	@Inject(method = "removeEntity", at = @At("HEAD"), cancellable = true, order = 500)
	private void onRemoveEntity(int id, Entity.RemovalReason removalReason, CallbackInfo ci) {
		if (ThreadUtil.isOnParticleThread()) {
			ci.cancel();
			ThreadUtil.enqueueClientTask(() -> this.removeEntity(id, removalReason));
			Diagnostic.onWorkerEntityLifecycle();
		}
	}

	@Inject(method = "destroyBlockProgress", at = @At("HEAD"), cancellable = true)
	private void injectDestroyBlockProgress(int id, BlockPos pos, int progress, CallbackInfo ci) {
		if (ThreadUtil.isOnParticleThread()) {
			ci.cancel();
			BlockPos immutablePos = pos.immutable();
			ThreadUtil.enqueueClientTask(() -> this.destroyBlockProgress(id, immutablePos, progress));
		}
	}

	@Inject(method = "<init>", at = @At("RETURN"))
	private void onInit(CallbackInfo ci) {
		players = new AsyncReadArrayList<>(players, true, ThreadUtil::isOnMainThread);
		dragonParts = new AsyncReadArrayList<>(dragonParts, true, ThreadUtil::isOnMainThread);
		if (this.random.getClass() != RealThreadLocalRandomSource.class) {
			this.random = new RealThreadLocalRandomSource(ThreadUtil::isOnMainThread);
		}
	}
}
