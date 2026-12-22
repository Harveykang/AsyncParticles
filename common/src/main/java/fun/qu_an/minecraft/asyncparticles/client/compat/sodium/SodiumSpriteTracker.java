package fun.qu_an.minecraft.asyncparticles.client.compat.sodium;

import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import net.caffeinemc.mods.sodium.api.texture.SpriteUtil;
import net.caffeinemc.mods.sodium.client.SodiumClientMod;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

public final class SodiumSpriteTracker {
	private static ReferenceOpenHashSet<TextureAtlasSprite> collecting = new ReferenceOpenHashSet<>();
	private static ReferenceOpenHashSet<TextureAtlasSprite> published = new ReferenceOpenHashSet<>();

	public static void record(TextureAtlasSprite sprite) {
		if (sprite != null && SodiumClientMod.options().performance.animateOnlyVisibleTextures && hasAnimation(sprite)) {
			collecting.add(sprite);
		}
	}

	public static void publish() {
		ReferenceOpenHashSet<TextureAtlasSprite> previous = published;
		previous.clear();
		published = collecting;
		collecting = previous;
	}

	@SuppressWarnings("UnstableApiUsage")
	public static void markSpriteActive(TextureAtlasSprite sprite) {
		SpriteUtil.INSTANCE.markSpriteActive(sprite);
	}

	@SuppressWarnings("UnstableApiUsage")
	public static boolean hasAnimation(TextureAtlasSprite sprite) {
		return SpriteUtil.INSTANCE.hasAnimation(sprite);
	}

	public static void markPublishedSprites() {
		if (!published.isEmpty()) {
			published.forEach(SodiumSpriteTracker::markSpriteActive);
		}
	}

	public static void clear() {
		collecting.clear();
		published.clear();
	}
}
