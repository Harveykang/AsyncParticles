package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.create;

import fun.qu_an.minecraft.asyncparticles.client.compat.create.ContraptionHeightMap;
import fun.qu_an.minecraft.asyncparticles.client.compat.create.ContraptionProvider;
import fun.qu_an.minecraft.asyncparticles.client.compat.create.CreateUtil;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.LevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.ref.WeakReference;
import java.util.Collection;

// FIXME: thread safe and reletive pos storage
@Mixin(ClientLevel.class)
public class MixinClientLevel implements ContraptionProvider {
	@Unique
	private final ContraptionHeightMap asyncparticles$contraptionHeightMap = new ContraptionHeightMap();
	@Unique
	private volatile Collection<WeakReference<?>> asyncparticles$contraptions;

	@Inject(method = "tick", at = @At("HEAD"))
	private void refreshContraptions(CallbackInfo ci) {
		asyncparticles$contraptions = CreateUtil.loadedContraptions().asyncparticles$get((LevelAccessor) this).values();
	}

	@Override
	public Collection<WeakReference<?>> asyncparticles$getContraptions() {
		return asyncparticles$contraptions;
	}

	@Override
	public ContraptionHeightMap asyncparticles$getHeightMap() {
		return asyncparticles$contraptionHeightMap;
	}
}
