package fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm;

import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import fun.qu_an.minecraft.asyncparticles.client.compat.iris.IrisCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.iris.IrisEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.GpuParticlePipelines;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.IParticleBatchStrategy;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.IParticleRenderer;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.LayerBatch;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.ShaderCompiler;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl.IGlParticlePipeline;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl.ParticleTransformFeedbackShader;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.vulkan.IVkParticlePipeline;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.AsyncTickBehavior;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryUtil;
import org.mesdag.particlestorm.api.IMolangParticleInstance;
import org.mesdag.particlestorm.data.MathHelper;
import org.mesdag.particlestorm.particle.ParticleEmitter;

import java.nio.ByteBuffer;
import java.util.Collection;

public class ParticleStormPipeline implements IGlParticlePipeline<ParticleStormPipeline.Context>,
	IVkParticlePipeline<ParticleStormPipeline.Context> {
	private static final VertexFormat BASE_INPUT = GpuParticlePipelines.rawParticleBuilder()
		.add("Rotations", GpuParticlePipelines.IDENTITY_COLOR)
		.add("Facing", GpuParticlePipelines.IDENTITY_COLOR)
		.add("FacingMode", new VertexFormatElement(6, 0, VertexFormatElement.Type.INT, VertexFormatElement.Usage.GENERIC, 1))
		.build();
	static final VertexFormat INPUT = IParticleBatchStrategy.inputFormat(BASE_INPUT);
	private static final VertexFormat IRIS_INPUT = IrisEarlyCompat.PARTICLE_ID_SUPPORTED ? IrisCompat.withParticleId(INPUT) : null;
	private static final int VK_CAMERA_ROTATION_BYTES = 4 * Float.BYTES;
	private static final double Y_OFFSET = 1.0E-4;
	private static final float SIZE_EPSILON = 1.0E-4f;
	private static final int FACING_ROLL_ONLY = 0;
	private static final int FACING_ROTATE_XYZ = 1;
	private static final int FACING_ROTATE_Y = 2;
	private static final int FACING_LOOKAT_XYZ = 3;
	private static final int FACING_LOOKAT_Y = 4;
	private static final int FACING_LOOKAT_DIRECTION = 5;
	private static final int FACING_FIXED = 6;
	private static final Vector3f X_AXIS = new Vector3f(1, 0, 0);

	@Override
	public Context createContext() {
		return new Context();
	}

	@Override
	public byte[] getSpirv() {
		return ShaderCompiler.compileSpirv("/assets/asyncparticles/compat/particlestorm/vk_quad.comp");
	}

	@Override
	public VertexFormat getInputFormat() {
		return IrisEarlyCompat.PARTICLE_ID_SUPPORTED && IrisCompat.isShaderPackInUse() ? IRIS_INPUT : INPUT;
	}

	@Override
	public boolean updateInputFormat(Context context) {
		if (!IrisEarlyCompat.PARTICLE_ID_SUPPORTED) {
			return false;
		}
		boolean needsParticleId = IrisCompat.isShaderPackInUse();
		if (needsParticleId == context.needsParticleId) {
			return false;
		}
		AsyncTickBehavior.getInstance().awaitParticleTasks();
		context.needsParticleId = needsParticleId;
		return true;
	}

	@Override
	public int getVkPushConstantSize() {
		return IVkParticlePipeline.super.getVkPushConstantSize() + VK_CAMERA_ROTATION_BYTES;
	}

	@Override
	public int extractBatch(Context context,
							Collection<? extends SingleQuadParticle> particles,
							LayerBatch batch,
							long address,
							long bufferAddress,
							Vec3 cameraPos,
							boolean appending) {
		Quaternionf facing = context.facing;
		boolean needsParticleId = IrisEarlyCompat.PARTICLE_ID_SUPPORTED && context.needsParticleId;
		int vertexSize = (needsParticleId ? IRIS_INPUT : INPUT).getVertexSize();
		LayerBatch.ExtraData extra = batch.extraData;
		int baseSize = extra == null ? vertexSize : vertexSize - extra.size;
		long extraData = address + (needsParticleId ? IrisCompat.IRIS_RAW_PARTICLE : GpuParticlePipelines.RAW_PARTICLE).getVertexSize();
		int count = 0;
		boolean cameraOnly = true; // Looks 2D on screen only.
		Vec3 origin = batch.positionOrigin(cameraPos);
		final double cx = origin.x;
		final double cz = origin.z;

		for (SingleQuadParticle quad : particles) {
			ParticleStormParticle snapshot = (ParticleStormParticle) quad;
			if (!appending && (!quad.isAlive() || !IParticleRenderer.shouldRenderParticle(snapshot, cameraPos))) {
				continue;
			}

			IMolangParticleInstance particle = (IMolangParticleInstance) quad;
			int mode = switch (particle.getPreset().facingCameraMode) {
				case ROTATE_XYZ -> FACING_ROTATE_XYZ;
				case ROTATE_Y -> FACING_ROTATE_Y;
				case LOOKAT_XYZ -> FACING_LOOKAT_XYZ;
				case LOOKAT_Y -> FACING_LOOKAT_Y;
				case LOOKAT_DIRECTION -> FACING_LOOKAT_DIRECTION;
				default -> FACING_FIXED;
			};
			facing.identity();
			if (mode == FACING_FIXED) {
				particle.getPreset().facingCameraMode.setRotation(particle, facing, null, 0f);
			} else if (mode == FACING_LOOKAT_DIRECTION) {
				MathHelper.setFromUnitVectors(X_AXIS, particle.getFacingDirection(), facing);
			}
			ParticleEmitter emitter = particle.getEmitter();
			double cy = emitter != null && emitter.isLocalSpace() ? origin.y : origin.y - Y_OFFSET;
			MemoryUtil.memPutFloat(address, (float) (snapshot.asyncparticles$getXo() - cx));
			MemoryUtil.memPutFloat(address + 4L, (float) (snapshot.asyncparticles$getYo() - cy));
			MemoryUtil.memPutFloat(address + 8L, (float) (snapshot.asyncparticles$getZo() - cz));
			MemoryUtil.memPutFloat(address + 12L, (float) (snapshot.asyncparticles$getX() - cx));
			MemoryUtil.memPutFloat(address + 16L, (float) (snapshot.asyncparticles$getY() - cy));
			MemoryUtil.memPutFloat(address + 20L, (float) (snapshot.asyncparticles$getZ() - cz));

			float[] size = snapshot.asyncparticles$getBillboardSize();
			boolean valid = size != null && size.length >= 2;
			float width = valid ? Math.abs(size[0]) : 0f;
			float height = valid ? Math.abs(size[1]) : 0f;
			if (width <= SIZE_EPSILON || height <= SIZE_EPSILON || Math.abs(width - height) <= SIZE_EPSILON) {
				width = height = snapshot.asyncparticles$getQuadSize(0f);
			}

			MemoryUtil.memPutFloat(address + 24, width);
			MemoryUtil.memPutFloat(address + 28, height);
			MemoryUtil.memPutFloat(address + 32, snapshot.asyncparticles$getU0());
			MemoryUtil.memPutFloat(address + 36, snapshot.asyncparticles$getV0());
			MemoryUtil.memPutFloat(address + 40, snapshot.asyncparticles$getU1());
			MemoryUtil.memPutFloat(address + 44, snapshot.asyncparticles$getV1());
			int color = snapshot.asyncparticles$getOColor();
			MemoryUtil.memPutInt(address + 48, color);
			MemoryUtil.memPutInt(address + 52, color);
			MemoryUtil.memPutFloat(address + 56, snapshot.asyncparticles$getORoll());
			MemoryUtil.memPutFloat(address + 60, snapshot.asyncparticles$getRoll());
			MemoryUtil.memPutInt(address + 64, snapshot.asyncparticles$getParticleStormLight(0f));
			if (needsParticleId) {
				MemoryUtil.memPutInt(address + 68, IrisCompat.getParticleId(quad));
			}

			float xRotO = snapshot.asyncparticles$getXRotO();
			MemoryUtil.memPutFloat(extraData, xRotO);
			float yRotO = snapshot.asyncparticles$getYRotO();
			MemoryUtil.memPutFloat(extraData + 4, yRotO);
			float xRot = snapshot.asyncparticles$getXRot();
			MemoryUtil.memPutFloat(extraData + 8, xRot);
			float yRot = snapshot.asyncparticles$getYRot();
			MemoryUtil.memPutFloat(extraData + 12, yRot);
			if (mode == FACING_ROTATE_XYZ && xRotO == 0.0f && yRotO == 0.0f && xRot == 0.0f && yRot == 0.0f) {
				mode = FACING_ROLL_ONLY;
			}
			cameraOnly &= mode == FACING_ROLL_ONLY;
			MemoryUtil.memPutFloat(extraData + 16, facing.x);
			MemoryUtil.memPutFloat(extraData + 20, facing.y);
			MemoryUtil.memPutFloat(extraData + 24, facing.z);
			MemoryUtil.memPutFloat(extraData + 28, facing.w);
			MemoryUtil.memPutInt(extraData + 32, mode);
			if (extra != null) {
				extra.extract(quad, address + baseSize);
			}

			snapshot.asyncparticles$postTick(address, appending);

			MemoryUtil.memCopy(address, bufferAddress, vertexSize);
			bufferAddress += vertexSize;
			count++;
		}

		if (!cameraOnly) {
			context.lastComplexGeneration = ParticleStormCompat.generation;
		}
		return count;
	}

	@Override
	public ParticleTransformFeedbackShader getGlShader(Context context) {
		return ParticleStormShader.getInstance(context.lastComplexGeneration != ParticleStormCompat.generation);
	}

	@Override
	public void prepareVkShader(Context context, ByteBuffer constants, Camera camera) {
		ParticleStormCompat.lastGpuComputeShader = "vk_quad.comp (Vulkan)";
		Quaternionf rotation = camera.rotation();
		constants.position(VK_BASE_PUSH_CONSTANT_BYTES).putFloat(rotation.x).putFloat(rotation.y)
			.putFloat(rotation.z).putFloat(rotation.w).position(0);
	}

	public static class Context {
		private boolean needsParticleId = IrisEarlyCompat.PARTICLE_ID_SUPPORTED && IrisCompat.isShaderPackInUse();
		private int lastComplexGeneration;
		final Quaternionf facing = new Quaternionf();
	}
}
