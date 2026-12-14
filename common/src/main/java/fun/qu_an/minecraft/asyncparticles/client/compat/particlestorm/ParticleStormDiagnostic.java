package fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm;

import fun.qu_an.minecraft.asyncparticles.client.core.backend.Backends;

public class ParticleStormDiagnostic {
	private static boolean temporaryMark_DisableGpuParticles;
	private static String reasonOfDisableGpuParticles;

	public static boolean isTemporaryDisableGpuParticles() {
		return temporaryMark_DisableGpuParticles;
	}

	public static void onLinkFailure(Throwable e) {
		temporaryMark_DisableGpuParticles = true;
		reasonOfDisableGpuParticles = "Shader failure: " + e.getClass().getSimpleName() + ": " + e.getMessage();
	}

	public static String getReasonOfDisableGpuParticles() {
		return reasonOfDisableGpuParticles == null ? "" : reasonOfDisableGpuParticles;
	}

	public static void resetDiagnosticFlag() {
		temporaryMark_DisableGpuParticles = Backends.isGl() && Backends.glTf.isSupported() && ParticleStormShader.isInvalid();
	}
}
