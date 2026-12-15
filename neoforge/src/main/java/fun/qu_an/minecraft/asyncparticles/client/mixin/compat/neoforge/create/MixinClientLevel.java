package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.neoforge.create;

import com.simibubi.create.content.contraptions.ContraptionHandler;
import fun.qu_an.minecraft.asyncparticles.client.compat.create.neoforge.ContraptionHeightMap;
import fun.qu_an.minecraft.asyncparticles.client.compat.create.neoforge.ContraptionProvider;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.ref.WeakReference;
import java.util.Collection;
import java.util.Map;

@Mixin(ClientLevel.class)
public class MixinClientLevel implements ContraptionProvider {
	@Unique
	private final ContraptionHeightMap asyncparticles$contraptionHeightMap = new ContraptionHeightMap();
	@Unique
	private volatile Collection<WeakReference<Entity>> asyncparticles$contraptions;

	@SuppressWarnings("unchecked")
	@Inject(method = "tick", at = @At("HEAD"))
	private void refreshContraptions(CallbackInfo ci) {
		asyncparticles$contraptions = ((AccessorWorldAttached<Map<Integer, WeakReference<Entity>>>) ContraptionHandler.loadedContraptions)
			.asyncparticles$get((LevelAccessor) this).values();
	}

	@Override
	public Collection<WeakReference<Entity>> asyncparticles$getContraptions() {
		return asyncparticles$contraptions;
	}

	@Override
	public ContraptionHeightMap asyncparticles$getHeightMap() {
		return asyncparticles$contraptionHeightMap;
	}
}
