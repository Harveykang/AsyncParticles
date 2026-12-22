package fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm;

public class ParticleStormDiagnostic {
	private static boolean temporaryMark_DisableGpuParticles;
	private static String reasonOfDisableGpuParticles = "";

	public static boolean isTemporaryDisableGpuParticles() {
		return temporaryMark_DisableGpuParticles;
	}

	public static String getReasonOfDisableGpuParticles() {
		return reasonOfDisableGpuParticles;
	}

	public static void onShaderLinkFailure(Throwable e) {
		reasonOfDisableGpuParticles = "Shader failure: " + e;
		temporaryMark_DisableGpuParticles = true;
	}
}
