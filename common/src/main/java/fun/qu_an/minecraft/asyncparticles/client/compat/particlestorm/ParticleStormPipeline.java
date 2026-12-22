package fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm;

import com.google.common.base.Suppliers;
import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlComputeReuseCondition;
import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlParticlePipeline;
import fun.qu_an.minecraft.asyncparticles.client.core.backend.Backends;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.*;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl.IGlParticlePipeline;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.objects.Object2ReferenceOpenHashMap;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.system.MemoryUtil;
import org.mesdag.particlestorm.data.MathHelper;
import org.mesdag.particlestorm.particle.MolangParticleInstance;
import qouteall.q_misc_util.my_util.Plane;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.ParticleVertexFormats.*;

public final class ParticleStormPipeline implements IGlParticlePipeline<ParticleStormPipeline.Context> {
	public static final ParticleVertexFormat INPUT = new ParticleVertexFormat(
		VEC3F, VEC3F, VEC2F, UV0_2F, UV0_2F, COLOR, UV2_2S, VEC3F, VEC4F, VEC4F);
	private static final Supplier<ParticleVertexFormat> PORTAL_INPUT = Suppliers.memoize(() -> INPUT.append(VEC3F));
	private static final int CAMERA_ROLL_ONLY = 0;
	private static final int CAMERA_XYZ = 1;
	private static final int FIXED_FACING = 6;
	private static final Vector3f X_AXIS = new Vector3f(1, 0, 0);

	@Override
	public Context createGlState() {
		return new Context();
	}

	@Override
	public ParticleVertexFormat getInputFormat() {
		return ImmPtlEarlyCompat.AVAILABLE ? PORTAL_INPUT.get() : INPUT;
	}

	@Override
	public IParticleBatchKey batchKey(TextureSheetParticle particle) {
		return (IParticleBatchKey) particle.getRenderType();
	}

	@Override
	public IParticleRenderKey renderKey(ParticleRenderType layer) {
		return (IParticleRenderKey) layer;
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	@Override
	public <T extends Collection<TextureSheetParticle>> Map<IParticleBatchKey, Collection<TextureSheetParticle>>
	groupParticles(Map<ParticleRenderType, T> particles) {
		return (Map) particles;
	}

	@Override
	public LayerBatch createBatch(IParticleBatchKey key, Vec3 snapshotCamPos) {
		return new Batch(key);
	}

	@Override
	public Vec3 positionOrigin(LayerBatch batch, Vec3 snapshotCamPos) {
		return snapshotCamPos;
	}

	@Override
	public IComputeReuseCondition prepareView(Context context, List<LayerBatch> batches, Camera camera, float partialTicks) {
		if (ImmPtlEarlyCompat.AVAILABLE) {
			ImmPtlComputeReuseCondition view = ImmPtlComputeReuseCondition.of(Minecraft.getInstance().level, camera, partialTicks);
			context.clippingPlane = view.clippingPlane();
			return view;
		}
		return IComputeReuseCondition.DUMMY;
	}

	@Override
	public int extractBatch(Context context,
							Collection<? extends TextureSheetParticle> particles,
							LayerBatch layerBatch,
							long address,
							long bufferAddress,
							Vec3 cameraPos,
							boolean appending) {
		Batch batch = (Batch) layerBatch;
		Quaternionf facing = context.facing;
		int vertexSize = getInputFormat().getVertexSize();
		int count = 0;
		boolean cameraOnlyLayer = batch.cameraOnly;
		Vec3 origin = positionOrigin(batch, cameraPos);
		final double cx = origin.x;
		final double cy = origin.y;
		final double cz = origin.z;
		for (TextureSheetParticle textureParticle : particles) {
			ParticleStormParticle snapshot = (ParticleStormParticle) textureParticle;
			if (!appending && (!textureParticle.isAlive() || !IParticleRenderer.shouldRenderParticle(snapshot, cameraPos))) {
				continue;
			}
			MolangParticleInstance particle = (MolangParticleInstance) textureParticle;
			int mode = switch (particle.getFacingCameraMode()) {
				case ROTATE_XYZ -> CAMERA_XYZ;
				case ROTATE_Y -> 2;
				case LOOKAT_XYZ -> 3;
				case LOOKAT_Y -> 4;
				case LOOKAT_DIRECTION -> 5;
				default -> FIXED_FACING;
			};
			facing.identity();
			if (mode == FIXED_FACING) {
				particle.getFacingCameraMode().setRotation(particle, facing, null, 0f);
			} else if (mode == 5) {
				MathHelper.setFromUnitVectors(X_AXIS, particle.getFacingDirection(), facing);
			}
			MemoryUtil.memPutFloat(address, (float) (snapshot.asyncparticles$getXo() - cx));
			MemoryUtil.memPutFloat(address + 4L, (float) (snapshot.asyncparticles$getYo() - cy));
			MemoryUtil.memPutFloat(address + 8L, (float) (snapshot.asyncparticles$getZo() - cz));
			MemoryUtil.memPutFloat(address + 12L, (float) (snapshot.asyncparticles$getX() - cx));
			MemoryUtil.memPutFloat(address + 16L, (float) (snapshot.asyncparticles$getY() - cy));
			MemoryUtil.memPutFloat(address + 20L, (float) (snapshot.asyncparticles$getZ() - cz));
			float[] size = snapshot.asyncparticles$getBillboardSize();
			float width;
			float height;
			if (ParticleStormEarlyCompat.VANILLA_ENGINE) {
				width = size == null || size.length < 2 ? particle.getQuadSize(0f) : Math.abs(size[0]);
				height = size == null || size.length < 2 ? particle.getQuadSize(0f) : Math.abs(size[1]);
				if (width <= 1.0e-4f || height <= 1.0e-4f) {
					width = height = Math.max(width, height);
					if (width <= 1.0e-4f) {
						width = height = particle.getQuadSize(0f);
					}
				}
			} else {
				float scale = ModListHelper.FABRIC_PARTICLE_STORM_LOADED || ModListHelper.FORGE_PARTICLE_STORM_LATER_THAN_1_6_0
					? snapshot.asyncparticles$getQuadSize(0f) : 1f;
				width = size[0] * scale;
				height = size[1] * scale;
			}
			MemoryUtil.memPutFloat(address + 24, ParticleStormEarlyCompat.FLIP_X ? -width : width);
			MemoryUtil.memPutFloat(address + 28, height);
			MemoryUtil.memPutFloat(address + 32, snapshot.asyncparticles$getU0());
			MemoryUtil.memPutFloat(address + 36, snapshot.asyncparticles$getV0());
			MemoryUtil.memPutFloat(address + 40, snapshot.asyncparticles$getU1());
			MemoryUtil.memPutFloat(address + 44, snapshot.asyncparticles$getV1());
			MemoryUtil.memPutInt(address + 48, snapshot.asyncparticles$getOColor());
			MemoryUtil.memPutInt(address + 52, snapshot.asyncparticles$getParticleStormLight(0f));
			float xRotO = snapshot.asyncparticles$getXRotO();
			MemoryUtil.memPutFloat(address + 56, xRotO);
			float yRotO = snapshot.asyncparticles$getYRotO();
			MemoryUtil.memPutFloat(address + 60, yRotO);
			MemoryUtil.memPutFloat(address + 64, snapshot.asyncparticles$getORoll());
			float xRot = snapshot.asyncparticles$getXRot();
			MemoryUtil.memPutFloat(address + 68, xRot);
			float yRot = snapshot.asyncparticles$getYRot();
			MemoryUtil.memPutFloat(address + 72, yRot);
			MemoryUtil.memPutFloat(address + 76, snapshot.asyncparticles$getRoll());
			if (mode == CAMERA_XYZ && xRotO == 0.0f && yRotO == 0.0f && xRot == 0.0f && yRot == 0.0f) {
				mode = CAMERA_ROLL_ONLY;
			}
			cameraOnlyLayer &= mode == CAMERA_ROLL_ONLY;
			MemoryUtil.memPutFloat(address + 80, mode);
			MemoryUtil.memPutFloat(address + 84, facing.x);
			MemoryUtil.memPutFloat(address + 88, facing.y);
			MemoryUtil.memPutFloat(address + 92, facing.z);
			MemoryUtil.memPutFloat(address + 96, facing.w);
			if (ImmPtlEarlyCompat.AVAILABLE) {
				AABB box = textureParticle.getBoundingBox(); // fix Fabric mappings
				long center = address + INPUT.getVertexSize();
				MemoryUtil.memPutFloat(center, (float) ((box.minX + box.maxX) * 0.5 - cx));
				MemoryUtil.memPutFloat(center + 4, (float) ((box.minY + box.maxY) * 0.5 - cy));
				MemoryUtil.memPutFloat(center + 8, (float) ((box.minZ + box.maxZ) * 0.5 - cz));
			}
			MemoryUtil.memCopy(address, bufferAddress, vertexSize);
			bufferAddress += vertexSize;
			count++;
		}
		batch.cameraOnly = cameraOnlyLayer;
		return count;
	}

	@Override
	public void prepareGlCompute(Context context, Camera camera, float partialTicks, Vec3 snapshotCameraPos,
								int particleCount, int transformFeedback, int targetBuffer) {
		ParticleStormShader.getInstance().setup(context.renderCameraOnly, camera, partialTicks, snapshotCameraPos,
			ImmPtlEarlyCompat.AVAILABLE ? ImmPtlParticlePipeline.planeRelativeTo((Plane) context.clippingPlane, snapshotCameraPos, context.equation) : null);
		if (transformFeedback == 0) {
			long particleBytes = 4L * IDENTITY_PARTICLE.getVertexSize();
			Backends.glTf.glBindTransformFeedbackBufferRange(0, 0, targetBuffer, 0L, particleCount * particleBytes);
		}
	}

	@Override
	public ParticleLayout buildGlLayout(Context context, List<LayerBatch> batches, int particleLimit) {
		int size = batches.size();
		Map<IParticleRenderKey, ParticleLayout.Slice> slices = new Object2ReferenceOpenHashMap<>(size);
		IntArrayList first = new IntArrayList(size * 2);
		IntArrayList count = new IntArrayList(size * 2);
		int totalCount = 0;
		context.renderCameraOnly = true;
		for (LayerBatch batch : batches) {
			context.renderCameraOnly &= ((Batch) batch).cameraOnly;
			int tickCount = batch.tickCount;
			int appendCount = batch.appendCount;
			if (tickCount > 0) {
				first.add(batch.tickOffset);
				count.add(tickCount);
			}
			if (appendCount > 0) {
				first.add(particleLimit + batch.appendOffset);
				count.add(appendCount);
			}
			batch.targetOffset = totalCount;
			int batchCount = tickCount + appendCount;
			if (batchCount > 0) {
				slices.put((IParticleRenderKey) batch.key, new ParticleLayout.Slice(batch.key.layer(), totalCount, batchCount));
				totalCount += batchCount;
			}
		}
		context.multiDrawFirst = first.toIntArray();
		context.multiDrawCount = count.toIntArray();
		return ParticleLayout.of(totalCount, slices);
	}

	@Override
	public void drawGlCompute(Context context,
							  Camera camera,
							  float partialTicks,
							  Vec3 snapshotCamPos,
							  List<LayerBatch> batches,
							  int particleLimit) {
		Backends.gl.glMultiDrawArrays(GL11C.GL_POINTS, context.multiDrawFirst, context.multiDrawCount);
		ParticleStormCompat.lastGpuComputeShader = context.renderCameraOnly
			? "facing_screen_quad.vert (simple)" : "common_quad.vert (complex)";
	}

	private static final class Batch extends LayerBatch {
		boolean cameraOnly = true; // Looks 2D on screen only.

		Batch(IParticleBatchKey key) {
			super(key);
		}
	}

	public static class Context {
		@Nullable Object clippingPlane; // Plane
		final Vector4f equation = new Vector4f();
		final Quaternionf facing = new Quaternionf();
		boolean renderCameraOnly;
		int[] multiDrawFirst;
		int[] multiDrawCount;
	}
}
