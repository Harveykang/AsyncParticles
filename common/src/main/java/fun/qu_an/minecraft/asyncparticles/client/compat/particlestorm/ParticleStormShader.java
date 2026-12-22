package fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm;

import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.ShaderCompiler;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl.ParticleTransformFeedbackShader;
import net.minecraft.client.Camera;
import org.joml.Quaternionf;
import org.lwjgl.opengl.GL20C;

import java.util.Objects;

public final class ParticleStormShader {
	private static final String DIRECTORY = "/assets/asyncparticles/compat/particlestorm/";
	private static final ParticleStormShader INSTANCE = ShaderCompiler.tryLink(
		ParticleStormShader::new, ParticleStormDiagnostic::onShaderLinkFailure);

	private final ParticleTransformFeedbackShader commonShader;
	private final ParticleTransformFeedbackShader cameraOnlyShader;

	public static void init() {
	}

	private ParticleStormShader() {
		cameraOnlyShader = new ParticleTransformFeedbackShader(DIRECTORY + "facing_screen_quad.vert", ParticleStormPipeline.INPUT);
		try {
			commonShader = new CommonShader();
		} catch (Throwable exception) {
			GL20C.glDeleteProgram(cameraOnlyShader.programId);
			throw exception;
		}
	}

	public static ParticleTransformFeedbackShader getInstance(boolean cameraOnly) {
		ParticleStormShader shaders = Objects.requireNonNull(INSTANCE);
		ParticleStormCompat.lastGpuComputeShader = cameraOnly
			? "facing_screen_quad.vert (simple)" : "common_quad.vert (complex)";
		return cameraOnly ? shaders.cameraOnlyShader : shaders.commonShader;
	}

	private static class CommonShader extends ParticleTransformFeedbackShader {
		private final int CameraRotation;

		private CommonShader() {
			super(DIRECTORY + "common_quad.vert", ParticleStormPipeline.INPUT);
			try {
				CameraRotation = GL20C.glGetUniformLocation(programId, "CameraRotation");
			} catch (Throwable t) {
				GL20C.glDeleteProgram(programId);
				throw t;
			}
		}

		@Override
		public void setup(Camera camera, float partialTicks) {
			super.setup(camera, partialTicks);

			Quaternionf rotation = camera.rotation();
			GL20C.glUniform4f(CameraRotation, rotation.x, rotation.y, rotation.z, rotation.w);
		}
	}
}
