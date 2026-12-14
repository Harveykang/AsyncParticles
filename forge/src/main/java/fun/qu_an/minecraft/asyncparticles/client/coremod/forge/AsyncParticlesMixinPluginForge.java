package fun.qu_an.minecraft.asyncparticles.client.coremod.forge;

import fun.qu_an.minecraft.asyncparticles.client.AsyncParticlesClient;
import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.config.MixinConfigHelper;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

import static fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper.*;

public class AsyncParticlesMixinPluginForge implements IMixinConfigPlugin {
	@Override
	public void onLoad(String mixinPackage) {
	}

	@Override
	public String getRefMapperConfig() {
		return null;
	}

	//	private static final int L = "fun.qu_an.minecraft.asyncparticles.client.mixin.".length();
	private static final int PACKAGE_LENGTH = AsyncParticlesClient.class.getPackage().getName().length() +
		".mixin.".length();

	@Override
	public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
		if (!IS_CLIENT) {
			return false;
		}
		String mixinPackageName = mixinClassName.substring(PACKAGE_LENGTH);
		String[] split = mixinPackageName.split("\\.");
		return switch (split[0]) {
			case "forge" -> IS_FORGE;
			case "conditional" -> switch (split[2]) {
				case "MixinClientLevel_SafeEntityAccess_On" -> MixinConfigHelper.isSafeEntityAccess();
				case "MixinClientLevel_SafeEntityAccess_Off" -> !MixinConfigHelper.isSafeEntityAccess();
				default -> throw new IllegalArgumentException("Unknown forge conditional mixin: " + mixinClassName);
			};
			case "compat" -> "forge".equals(split[1]) && switch (split[2]) {
				case "particlestorm" -> FORGE_PARTICLE_STORM_LOADED && ParticleStormEarlyCompat.AVAILABLE
					&& switch (split[3]) {
						case "v1_4_x" -> !FORGE_PARTICLE_STORM_LATER_THAN_1_5_0;
						case "v1_5_0" -> FORGE_PARTICLE_STORM_LATER_THAN_1_5_0 && !FORGE_PARTICLE_STORM_LATER_THAN_1_5_4;
						case "MixinMolangParticleEngine" -> !FORGE_PARTICLE_STORM_LATER_THAN_1_5_4;
						case "MixinMolangParticleManager" -> FORGE_PARTICLE_STORM_LATER_THAN_1_5_4;
						default -> true;
					};
				case "create" -> FORGE_CREATE_LOADED;
				case "flerovium" -> FORGE_FLEROVIUM_LOADED;
				case "embeddium" -> FORGE_EMBEDDIUM_LOADED;
				case "epicacg" -> FORGE_EPICACG_LOADED;
				case "gateways" -> FORGE_GATEWAYS_LOADED;
				case "subtle_effects" -> FORGE_SUBTLE_EFFECTS_LOADED;
				case "weather2" -> FORGE_WEATHER2_LOADED;
				case "weather2_vs" -> FORGE_WEATHER2_LOADED && VS_LOADED;
				case "weather2_create" -> FORGE_WEATHER2_LOADED && CREATE_LOADED;
				case "particular" -> FORGE_PARTICULAR_LOADED;
				case "iris_like" -> FORGE_IRIS_LIKE_LOADED;
				case "iris_like_else" -> !FORGE_IRIS_LIKE_LOADED;
				case "fluffy_fur" -> FORGE_FLUFFY_FUR_LOADED;
				case "prettyrain" -> FORGE_PRETTY_RAIN_LOADED;
				default -> throw new IllegalArgumentException("Unknown forge compat mixin: " + mixinClassName);
			};
			default -> throw new IllegalArgumentException("Unknown forge mixin: " + mixinClassName);
		};
	}

	@Override
	public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {

	}

	@Override
	public List<String> getMixins() {
		return null;
	}

	@Override
	public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {

	}

	@Override
	public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {

	}
}
