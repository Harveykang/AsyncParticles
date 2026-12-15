package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.neoforge.create;

import net.createmod.catnip.data.WorldAttached;
import net.minecraft.world.level.LevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.Map;

@Mixin(value = WorldAttached.class, remap = false)
public interface AccessorWorldAttached<T> {
	@Accessor("attached")
	Map<LevelAccessor, T> asyncparticles$getAttached();

	@Invoker("get")
	T asyncparticles$get(LevelAccessor level);
}
