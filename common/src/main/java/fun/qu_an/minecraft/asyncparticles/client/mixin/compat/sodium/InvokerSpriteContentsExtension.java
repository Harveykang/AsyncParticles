package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.sodium;

import fun.qu_an.minecraft.asyncparticles.client.compat.sodium.SodiumSpriteTracker.SpriteActivity;
import net.caffeinemc.mods.sodium.client.render.texture.SpriteContentsExtension;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Invoker;

@Pseudo
@Mixin(value = SpriteContentsExtension.class,
	targets = "me.jellysquid.mods.sodium.client.render.texture.SpriteContentsExtended", remap = false)
public interface InvokerSpriteContentsExtension extends SpriteActivity {
	@Override
	@Invoker("sodium$setActive")
	void asyncparticles$setSodiumActive(boolean active);
}
