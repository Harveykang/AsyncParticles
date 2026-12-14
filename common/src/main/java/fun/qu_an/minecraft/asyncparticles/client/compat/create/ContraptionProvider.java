package fun.qu_an.minecraft.asyncparticles.client.compat.create;

import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.Collection;

public interface ContraptionProvider {
	@Nullable
	Collection<WeakReference<?>> asyncparticles$getContraptions();

	ContraptionHeightMap asyncparticles$getHeightMap();
}
