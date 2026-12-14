package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.create;

import com.simibubi.create.foundation.utility.WorldAttached;
import net.minecraft.world.level.LevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.Map;

@Pseudo
@Mixin(value = WorldAttached.class, targets = "net.createmod.catnip.data.WorldAttached", remap = false)
public interface AccessorWorldAttached<T> {
	@Accessor("attached")
	Map<LevelAccessor, T> asyncparticles$getAttached();

	@Invoker("get")
	T asyncparticles$get(LevelAccessor level);
}
