package fun.qu_an.minecraft.asyncparticles.client.config;

import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormDiagnostic;
import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.core.Diagnostic;
import fun.qu_an.minecraft.asyncparticles.client.core.backend.Backend;
import fun.qu_an.minecraft.asyncparticles.client.core.backend.Backends;
import fun.qu_an.minecraft.asyncparticles.client.core.backend.GlCommands;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.GpuParticleBehavior;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.AsyncTickBehavior;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;

public class DevRuntimeDebug {
	public static boolean syncAllParticles = false;
	public static TransformFeedbackGlCommand transformFeedbackGlCommand = TransformFeedbackGlCommand.AUTO;
	public static TriState directStateAccess = TriState.DEFAULT;
	private static boolean changed = false;

	public static boolean isSyncAllParticles() {
		return syncAllParticles;
	}

	public static void apply() {
		if (changed || transformFeedbackGlCommand != TransformFeedbackGlCommand.AUTO || directStateAccess != TriState.DEFAULT) {
			if (!Backends.isGl()) {
				transformFeedbackGlCommand = TransformFeedbackGlCommand.AUTO;
				directStateAccess = TriState.DEFAULT;
				changed = false;
			} else {
				Backends.glTf = switch (transformFeedbackGlCommand) {
					case AUTO -> Backends.getGlTf(GL.getCapabilities());
					case GL30 -> new GlCommands.TransformFeedback.GL30();
					case ARB2 -> new GlCommands.TransformFeedback.ARB2();
					case GL45 -> new GlCommands.TransformFeedback.GL45();
				};
				Backends.gl = switch (directStateAccess) {
					case TRUE ->
						Backends.getGl(Backends.backend == Backend.OPENGL_ON_ES, true, Backends.gl.vertexAttribBinding());
					case FALSE ->
						Backends.getGl(Backends.backend == Backend.OPENGL_ON_ES, false, Backends.gl.vertexAttribBinding());
					case DEFAULT -> {
						GLCapabilities glCapabilities = GL.getCapabilities();
						yield Backends.getGl(Backends.backend == Backend.OPENGL_ON_ES, glCapabilities.GL_ARB_direct_state_access, Backends.gl.vertexAttribBinding());
					}
				};
				GpuParticleBehavior.getInstance().close();
				changed = transformFeedbackGlCommand != TransformFeedbackGlCommand.AUTO || directStateAccess != TriState.DEFAULT;
			}
		}
	}

	public static void debugAllDiagnostics() {
		ThreadUtil.assertOnMainThread();
		AsyncTickBehavior ticks = AsyncTickBehavior.getInstance();
		ticks.awaitParticleTasks();
		Diagnostic.reset();
		AsyncParticlesConfig.LOGGER.info("[AsyncParticles] Triggering all diagnostics for testing.");

		// Entity lifecycle and GPU tick failures each disable async ticking.
		ticks.getTickTaskManager().submitImmediately(Diagnostic::onWorkerEntityLifecycle);
		ticks.awaitParticleTasks();
		Diagnostic.reset();

		Exception error = new IllegalStateException("AsyncParticles diagnostic test");
		ParticleAsyncMode mode = AsyncParticlesConfig.tick$particleAsyncMode;
		boolean gpuOnly = AsyncParticlesConfig.tick$gpuOnlyAsyncParticleTick;
		try {
			AsyncParticlesConfig.tick$particleAsyncMode = ParticleAsyncMode.SEQUENTIAL;
			AsyncParticlesConfig.tick$gpuOnlyAsyncParticleTick = false;
			Diagnostic.errorParticleRenderOnMainThread(error);
			ticks.getTickTaskManager().submitImmediately(() -> {
				Diagnostic.illegalEntityStorageAccess();
				Diagnostic.illegalBlockEntityStorageAccess();
				Diagnostic.onWorkerLegacyRandomAccess();
				Diagnostic.errorAsyncAnimateTick(error);
				Diagnostic.errorAsyncWeatherTick(error);
				Diagnostic.errorAsyncParticleTick(error);
				Diagnostic.errorAsyncGpuParticleTick(error);
			});
			ticks.awaitParticleTasks();
		} finally {
			AsyncParticlesConfig.tick$particleAsyncMode = mode;
			AsyncParticlesConfig.tick$gpuOnlyAsyncParticleTick = gpuOnly;
		}
		Diagnostic.onLinkFailure(error);
		if (ParticleStormEarlyCompat.AVAILABLE) {
			ParticleStormDiagnostic.onLinkFailure(error);
		}
	}

	public enum TransformFeedbackGlCommand {
		AUTO,
		GL30,
		ARB2,
		GL45
	}

	public enum TriState {
		TRUE,
		FALSE,
		DEFAULT;
	}
}
