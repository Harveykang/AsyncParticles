package fun.qu_an.minecraft.asyncparticles.client.compat.sodium;

import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import me.jellysquid.mods.sodium.client.SodiumClientMod;
import me.jellysquid.mods.sodium.client.render.texture.SpriteContentsExtended;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

public final class SodiumSpriteTracker {
	private static ReferenceOpenHashSet<SpriteContentsExtended> collecting = new ReferenceOpenHashSet<>();
	private static ReferenceOpenHashSet<SpriteContentsExtended> published = new ReferenceOpenHashSet<>();

	private static boolean animateOnlyVisibleTextures() {
		return SodiumClientMod.options().performance.animateOnlyVisibleTextures;
	}

	public static void record(TextureAtlasSprite sprite) {
		if (sprite != null && animateOnlyVisibleTextures()
			&& sprite.contents() instanceof SpriteContentsExtended animated && animated.sodium$hasAnimation()) {
			collecting.add(animated);
		}
	}

	public static void publish() {
		if (!animateOnlyVisibleTextures()) {
			return;
		}
		// Extraction has finished and the main thread has appended the new particles.
		ReferenceOpenHashSet<SpriteContentsExtended> previous = published;
		previous.clear();
		published = collecting;
		collecting = previous;
	}

	public static void markSpriteActive(TextureAtlasSprite sprite) {
		if (sprite != null && sprite.contents() instanceof SpriteContentsExtended animated && animated.sodium$hasAnimation()) {
			animated.sodium$setActive(true);
		}
	}

	public static void markPublishedSprites() {
		if (animateOnlyVisibleTextures() && !published.isEmpty()) {
			published.forEach(sprite -> sprite.sodium$setActive(true));
		}
	}

	public static void clear() {
		collecting.clear();
		published.clear();
	}
}
