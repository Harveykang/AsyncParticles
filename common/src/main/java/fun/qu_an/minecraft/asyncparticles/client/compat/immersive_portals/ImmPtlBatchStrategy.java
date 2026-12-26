package fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals;

import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.backend.Backends;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.*;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl.ParticleTransformFeedbackShader;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.vulkan.IVkParticlePipeline;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.vulkan.VkCompParticleRenderer;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.vulkan.VkLayoutResult;
import it.unimi.dsi.fastutil.ints.Int2ReferenceLinkedOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ReferenceMap;
import it.unimi.dsi.fastutil.objects.Object2ReferenceLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ReferenceOpenHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceArrayList;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.vulkan.*;
import qouteall.imm_ptl.core.mixin.client.particle.IEParticle;
import qouteall.imm_ptl.core.render.FrontClipping;
import qouteall.q_misc_util.my_util.Plane;

import java.nio.ByteBuffer;
import java.util.Collection;
import java.util.List;
import java.util.Map;

public class ImmPtlBatchStrategy implements IParticleBatchStrategy {
	static final float REGION_SIZE = 512.0f;

	private final int[] multiDrawFirst = new int[2];
	private final int[] multiDrawCount = new int[2];
	private ParticleTransformFeedbackShader shader;

	private int firstBatch;
	private int endBatch;
	private int targetOffset;
	private int visibleParticleCount;
	private @Nullable Plane clippingPlane;
	private final Vector4f equation = new Vector4f();

	public static VertexFormat withBoundingBoxCenter(VertexFormat input) {
		VertexFormat.Builder builder = VertexFormat.builder();
		List<VertexFormatElement> elements = input.getElements();
		List<String> names = input.getElementAttributeNames();
		for (int i = 0; i < elements.size(); i++) {
			builder.add(names.get(i), elements.get(i));
		}
		return builder.add("ImmPtl_BBCenter", VertexFormatElement.POSITION).build();
	}

	public static Vector4f planeRelativeTo(@Nullable Plane clippingPlane, Vec3 origin, Vector4f equation) {
		if (clippingPlane == null) {
			return equation.set(0, 0, 0, 1);
		}
		Vec3 n = clippingPlane.normal();
		Vec3 p = clippingPlane.pos();
		double w = (origin.x - p.x) * n.x + (origin.y - p.y) * n.y + (origin.z - p.z) * n.z
			+ (ModListHelper.IMMERSIVE_PORTALS_UPDATED_LOADED && FrontClipping.isClippingEnabled ? 0.5 : -0.5);
		return equation.set((float) n.x, (float) n.y, (float) n.z, (float) w);
	}

	@Override
	public IParticleBatchKey batchKey(TextureSheetParticle particle) {
		return new ImmPtlRegionKey(particle.getRenderType(), ImmPtlCompat.getLevelId(((IEParticle) particle).portal_getWorld()),
			region(particle.x), region(particle.y), region(particle.z));
	}

	private static int region(double coordinate) {
		return (int) Math.floor(coordinate / REGION_SIZE);
	}

	@Override
	public <T extends Collection<TextureSheetParticle>> Map<IParticleBatchKey, Collection<TextureSheetParticle>>
	groupParticles(Map<ParticleRenderType, T> particles) {
		Map<IParticleBatchKey, Collection<TextureSheetParticle>> grouped = new Object2ReferenceOpenHashMap<>(particles.size());
		for (Collection<TextureSheetParticle> layer : particles.values()) {
			for (TextureSheetParticle particle : layer) {
				grouped.computeIfAbsent(batchKey(particle), ignored -> new ReferenceArrayList<>()).add(particle);
			}
		}
		return grouped;
	}

	@Override
	public Map<IParticleBatchKey, List<TextureSheetParticle>> newAppendMap(int expectedBatches) {
		return new Object2ReferenceOpenHashMap<>(expectedBatches);
	}

	@Override
	@Nullable
	public LayerBatch find(List<LayerBatch> batches, IParticleBatchKey key) {
		for (LayerBatch batch : batches) {
			if (batch.key.equals(key)) {
				return batch;
			}
		}
		return null;
	}

	@Override
	public IParticleRenderKey renderKey(ParticleRenderType layer) {
		return new ImmPtlRenderKey(layer, ImmPtlCompat.getLevelId(Minecraft.getInstance().level));
	}

	@Override
	public @Nullable IComputeReuseCondition prepareView(List<LayerBatch> batches, Camera camera, float partialTicks) {
		int firstBatch = 0;
		int endBatch = 0;
		int targetOffset = 0;
		int visibleParticleCount = 0;
		int levelId = ImmPtlCompat.getLevelId(Minecraft.getInstance().level);
		boolean found = false;

		for (int i = 0, size = batches.size(); i < size; i++) {
			LayerBatch batch = batches.get(i);
			// Select the world using the input ImmPtlRegionKey, ImmPtlRenderKey keys only index slices.
			if (((ImmPtlRegionKey) batch.key).levelId() == levelId) {
				if (!found) {
					found = true;
					firstBatch = i;
					targetOffset = batch.targetOffset;
				}
				endBatch = i + 1;
				visibleParticleCount += batch.count();
			} else if (found) {
				// Batches for the same world are contiguous.
				break;
			}
		}

		this.firstBatch = firstBatch;
		this.endBatch = endBatch;
		this.targetOffset = targetOffset;
		this.visibleParticleCount = visibleParticleCount;
		if (visibleParticleCount == 0) {
			return null;
		}

		ImmPtlComputeReuseCondition view = ImmPtlComputeReuseCondition.of(levelId, camera, partialTicks);
		clippingPlane = view.clippingPlane();
		return view;
	}

	@Override
	public void prepareGlCompute(ParticleTransformFeedbackShader shader, Camera camera, float partialTicks,
								 Vec3 snapshotCamPos, int particleCount, int transformFeedback, int targetBuffer) {
		this.shader = shader;
		shader.setup(camera, partialTicks);

		long particleBytes = 4L * ParticleVertexFormats.IDENTITY_PARTICLE.getVertexSize();
		Backends.glTf.glBindTransformFeedbackBufferRange(transformFeedback, 0, targetBuffer,
			targetOffset * particleBytes, visibleParticleCount * particleBytes);
	}

	@Override
	public void drawGlCompute(Vec3 cameraPos, List<LayerBatch> batches, int particleLimit) {
		for (int i = firstBatch; i < endBatch; i++) {
			LayerBatch batch = batches.get(i);
			Vec3 origin = batch.extraData.origin;
			shader.setPortalPlane(planeRelativeTo(clippingPlane, origin, equation));
			shader.setCameraOffset(origin, cameraPos);

			if (batch.tickCount > 0 && batch.appendCount > 0) {
				multiDrawFirst[0] = batch.tickOffset;
				multiDrawCount[0] = batch.tickCount;
				multiDrawFirst[1] = particleLimit + batch.appendOffset;
				multiDrawCount[1] = batch.appendCount;
				Backends.gl.glMultiDrawArrays(GL11C.GL_POINTS, multiDrawFirst, multiDrawCount);
			} else if (batch.tickCount > 0) {
				GL11C.glDrawArrays(GL11C.GL_POINTS, batch.tickOffset, batch.tickCount);
			} else if (batch.appendCount > 0) {
				GL11C.glDrawArrays(GL11C.GL_POINTS, particleLimit + batch.appendOffset, batch.appendCount);
			}
		}
	}

	@Override
	public void dispatchVkBatches(VkCommandBuffer commandBuffer, long pipelineLayout, ByteBuffer constants,
								  List<LayerBatch> batches, Vec3 snapshotCamPos, Vec3 cameraPos, int groupCount) {
		int planeOffset = constants.limit() - IVkParticlePipeline.VK_CLIP_PLANE_BYTES;
		for (int i = firstBatch; i < endBatch; i++) {
			ImmPtlBatchData batch = (ImmPtlBatchData) batches.get(i).extraData;
			if (batch.groupCount == 0) {
				continue;
			}

			Vec3 origin = batch.origin;
			IVkParticlePipeline.putVkBatch(constants, origin, cameraPos, batch.groupOffset);
			Vector4f plane = planeRelativeTo(clippingPlane, origin, equation);
			plane.get(planeOffset, constants);
			VK10.vkCmdPushConstants(commandBuffer, pipelineLayout, VK10.VK_SHADER_STAGE_COMPUTE_BIT, 0, constants);
			VK10.vkCmdDispatch(commandBuffer, batch.groupCount, 1, 1);
		}
	}

	@Override
	public ParticleLayout buildGlLayout(List<LayerBatch> batches, int particleLimit) {
		return buildLayout(batches);
	}

	@Override
	public VkLayoutResult buildVkLayout(List<LayerBatch> batches) {
		ParticleLayout particleLayout = buildLayout(batches);
		int groups = 0;
		for (LayerBatch layerBatch : batches) {
			ImmPtlBatchData batch = (ImmPtlBatchData) layerBatch.extraData;
			batch.groupOffset = groups;
			batch.groupCount = (layerBatch.tickCount + VkCompParticleRenderer.WORKGROUP_SIZE - 1) / VkCompParticleRenderer.WORKGROUP_SIZE
				+ (layerBatch.appendCount + VkCompParticleRenderer.WORKGROUP_SIZE - 1) / VkCompParticleRenderer.WORKGROUP_SIZE;
			groups += batch.groupCount;
		}
		return new VkLayoutResult(particleLayout, groups);
	}

	private ParticleLayout buildLayout(List<LayerBatch> batches) {
		Int2ReferenceMap<Map<ParticleRenderType, List<LayerBatch>>> levels = new Int2ReferenceLinkedOpenHashMap<>();
		for (LayerBatch batch : batches) {
			// Batches retain their input ImmPtlRegionKey; merging output slices does not replace it.
			levels.computeIfAbsent(((ImmPtlRegionKey) batch.key).levelId(), ignored -> new Object2ReferenceLinkedOpenHashMap<>())
				.computeIfAbsent(batch.key.layer(), ignored -> new ReferenceArrayList<>()).add(batch);
		}

		Map<IParticleRenderKey, ParticleLayout.Slice> slices = new Object2ReferenceOpenHashMap<>(batches.size());
		batches.clear();
		int totalCount = 0;
		for (Int2ReferenceMap.Entry<Map<ParticleRenderType, List<LayerBatch>>> level : levels.int2ReferenceEntrySet()) {
			for (Map.Entry<ParticleRenderType, List<LayerBatch>> layer : level.getValue().entrySet()) {
				int start = totalCount;
				for (LayerBatch batch : layer.getValue()) {
					batch.targetOffset = totalCount;
					totalCount += batch.count();
					batches.add(batch);
				}

				if (totalCount > start) {
					// Merge all regions of this level/layer; different levels have separate output ranges.
					ParticleRenderType key = layer.getKey();
					slices.put(new ImmPtlRenderKey(key, level.getIntKey()),
						new ParticleLayout.Slice(key, start, totalCount - start));
				}
			}
		}

		return ParticleLayout.of(totalCount, slices);
	}
}
