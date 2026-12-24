package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl;

import com.mojang.blaze3d.vertex.VertexFormat;
import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.Diagnostic;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.ParticlePipeline;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.ShaderCompiler;
import fun.qu_an.minecraft.asyncparticles.client.util.GameUtil;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL20C;

import java.util.Objects;

public class ParticleTransformFeedbackShader {
	private static final ParticleTransformFeedbackShader INSTANCE = ShaderCompiler.tryLink(
		() -> new ParticleTransformFeedbackShader("/assets/asyncparticles/particle_gpu_acceleration/gl_particle_transformfeedback.vert",
			ParticlePipeline.INPUT), Diagnostic::onShaderLinkFailure);

	public static void init() {
	}

	public final int programId;
	// Uniforms
	public final int PartialTick;
	public final int CameraLeft;
	public final int CameraUp;
	public final int CameraOffset;
	public final int ImmPtl_PortalPlane;

	public ParticleTransformFeedbackShader(String resource, VertexFormat inputFormat) {
		programId = ShaderCompiler.createParticleProgram(resource, inputFormat);
		try {
			int loc = GL20C.glGetAttribLocation(programId, "Light");
			if (loc != 8) {
				throw new ShaderCompiler.ShaderException("Expected Light at attribute location 8, got " + loc);
			}

			// Uniforms
			PartialTick = GL20C.glGetUniformLocation(programId, "PartialTick");
			CameraLeft = GL20C.glGetUniformLocation(programId, "CameraLeft");
			CameraUp = GL20C.glGetUniformLocation(programId, "CameraUp");
			CameraOffset = GL20C.glGetUniformLocation(programId, "CameraOffset");
			ImmPtl_PortalPlane = GL20C.glGetUniformLocation(programId, "ImmPtl_PortalPlane");
		} catch (Throwable t) {
			GL20C.glDeleteProgram(programId);
			throw t;
		}
	}

	public static ParticleTransformFeedbackShader getInstance() {
		return Objects.requireNonNull(INSTANCE);
	}

	public void setup(Camera camera, float partialTicks) {
		GL20C.glUseProgram(programId);
		GL20C.glUniform1f(PartialTick, partialTicks);

		// ImmPtl Updated uses -X for transformed cameras, but 1.20.1 particle quads use +X.
		Vector3fc left = ModListHelper.IMMERSIVE_PORTALS_UPDATED_LOADED
			? camera.rotation().transformPositiveX(GameUtil.SHARED_VEC3F.get())
			: camera.getLeftVector();
		Vector3fc up = camera.getUpVector();
		GL20C.glUniform3f(CameraLeft, left.x(), left.y(), left.z());
		GL20C.glUniform3f(CameraUp, up.x(), up.y(), up.z());
	}

	public void setCameraOffset(Vec3 origin, Vec3 cameraPos) {
		GL20C.glUniform3f(CameraOffset,
			(float) (origin.x - cameraPos.x),
			(float) (origin.y - cameraPos.y),
			(float) (origin.z - cameraPos.z));
	}

	public void setPortalPlane(Vector4f plane) {
		GL20C.glUniform4f(ImmPtl_PortalPlane, plane.x, plane.y, plane.z, plane.w);
	}
}
