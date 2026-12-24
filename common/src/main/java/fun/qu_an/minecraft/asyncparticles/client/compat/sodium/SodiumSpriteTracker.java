package fun.qu_an.minecraft.asyncparticles.client.compat.sodium;

import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.util.ExceptionUtil;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import net.caffeinemc.mods.sodium.client.SodiumClientMod;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;

public final class SodiumSpriteTracker {
	private static final MethodHandle ANIMATE_ONLY_VISIBLE_TEXTURES = findAnimationOption();
	private static ReferenceOpenHashSet<SpriteActivity> collecting = new ReferenceOpenHashSet<>();
	private static ReferenceOpenHashSet<SpriteActivity> published = new ReferenceOpenHashSet<>();

	private static MethodHandle findAnimationOption() {
		try {
			String legacy = "me.jellysquid.mods.sodium.client.SodiumClientMod";
			Class<?> sodium = ModListHelper.classExists(legacy)
				? Class.forName(legacy, false, SodiumSpriteTracker.class.getClassLoader()) : SodiumClientMod.class;
			MethodHandles.Lookup lookup = MethodHandles.lookup();
			MethodHandle options = lookup.unreflect(sodium.getMethod("options"));
			MethodHandle performance = lookup.unreflectGetter(options.type().returnType().getField("performance"));
			MethodHandle animate = lookup.findGetter(performance.type().returnType(), "animateOnlyVisibleTextures", boolean.class);
			return MethodHandles.filterReturnValue(MethodHandles.filterReturnValue(options, performance), animate);
		} catch (ReflectiveOperationException e) {
			return null; // Keep marking sprites if Sodium changes the option.
		}
	}

	private static boolean animateOnlyVisibleTextures() {
		try {
			return ANIMATE_ONLY_VISIBLE_TEXTURES == null || (boolean) ANIMATE_ONLY_VISIBLE_TEXTURES.invokeExact();
		} catch (Throwable t) {
			throw ExceptionUtil.toThrowDirectly(t);
		}
	}

	public static void record(TextureAtlasSprite sprite) {
		if (!animateOnlyVisibleTextures()) {
			return;
		}
		if (sprite != null) {
			SpriteContents contents = sprite.contents();
			if (contents.animatedTexture != null && contents instanceof SpriteActivity animated) {
				collecting.add(animated);
			}
		}
	}

	public static void publish() {
		if (!animateOnlyVisibleTextures()) {
			return;
		}
		// Extraction has finished and the main thread has appended the new particles.
		ReferenceOpenHashSet<SpriteActivity> previous = published;
		previous.clear();
		published = collecting;
		collecting = previous;
	}

	public static void markSpriteActive(TextureAtlasSprite sprite) {
		if (sprite != null && sprite.contents() instanceof SpriteActivity animated) {
			animated.asyncparticles$setSodiumActive(true);
		}
	}

	public static void markPublishedSprites() {
		if (animateOnlyVisibleTextures() && !published.isEmpty()) {
			published.forEach(sprite -> sprite.asyncparticles$setSodiumActive(true));
		}
	}

	public static void clear() {
		collecting.clear();
		published.clear();
	}

	public interface SpriteActivity {
		void asyncparticles$setSodiumActive(boolean active);
	}
}
