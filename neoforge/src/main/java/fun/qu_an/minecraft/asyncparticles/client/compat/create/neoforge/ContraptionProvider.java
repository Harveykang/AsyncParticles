package fun.qu_an.minecraft.asyncparticles.client.compat.create.neoforge;

import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.Collection;

public interface ContraptionProvider {
	@Nullable
	Collection<WeakReference<Entity>> asyncparticles$getContraptions();

	ContraptionHeightMap asyncparticles$getHeightMap();
}
