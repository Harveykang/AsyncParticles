package fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals;

import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.config.MixinConfigHelper;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;

import java.io.IOException;
import java.io.InputStream;

public final class ImmPtlEarlyCompat {
	public static final boolean SEPARATE_ENGINES = ModListHelper.IMMERSIVE_PORTALS_LOADED && hasSeparateEngines();
	public static final boolean AVAILABLE = ModListHelper.IMMERSIVE_PORTALS_LOADED && !SEPARATE_ENGINES
		&& MixinConfigHelper.isImmersivePortalsMixinEnabled();

	private static boolean hasSeparateEngines() {
		try (InputStream in = ImmPtlEarlyCompat.class.getClassLoader().getResourceAsStream("qouteall/imm_ptl/core/ClientWorldLoader.class")) {
			if (in == null) {
				return false;
			}
			ClassNode loader = new ClassNode();
			new ClassReader(in).accept(loader, ClassReader.SKIP_CODE);
			return loader.fields.stream().anyMatch(f -> f.name.equals("PARTICLE_ENGINE_MAP") && f.desc.equals("Ljava/util/Map;"))
				&& loader.methods.stream().anyMatch(m -> m.name.equals("getParticleEngineOfRenderer"))
				&& loader.fields.stream().anyMatch(f -> f.name.equals("isClientRemoteTicking") && f.desc.equals("Z"));
		} catch (IOException ignored) {
			return false;
		}
	}
}
