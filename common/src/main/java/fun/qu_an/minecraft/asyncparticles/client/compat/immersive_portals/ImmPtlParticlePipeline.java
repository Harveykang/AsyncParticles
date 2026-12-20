package fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals;

import fun.qu_an.minecraft.asyncparticles.client.addon.GpuParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.core.backend.Backends;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.*;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl.ParticleTransformFeedbackShader;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl.IGlParticlePipeline;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.vulkan.IVkParticlePipeline;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.vulkan.VkCompParticleRenderer;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.vulkan.VkLayoutResult;
import it.unimi.dsi.fastutil.objects.Object2ReferenceOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ReferenceLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceArrayList;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.vulkanmod.vulkan.Renderer;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.*;
import qouteall.imm_ptl.core.mixin.client.particle.IEParticle;
import qouteall.imm_ptl.core.render.FrontClipping;
import qouteall.q_misc_util.my_util.Plane;

import java.nio.ByteBuffer;
import java.util.Collection;
import java.util.List;
import java.util.Map;

public class ImmPtlParticlePipeline implements IGlParticlePipeline<ImmPtlParticlePipeline.State>,
	IVkParticlePipeline<ImmPtlParticlePipeline.State> {
	private static final float REGION_SIZE = 512.0f;
	private static final ParticleVertexFormat INPUT = ParticleVertexFormats.RAW_PARTICLE.append(ParticleVertexFormats.VEC3F);

	public static Vector4f planeRelativeTo(@Nullable Plane clippingPlane, Vec3 origin, Vector4f equation) {
		if (clippingPlane == null) {
			return equation.set(0, 0, 0, 1);
		}
		Vec3 n = clippingPlane.normal();
		Vec3 p = clippingPlane.pos();
		double w = (origin.x - p.x) * n.x + (origin.y - p.y) * n.y + (origin.z - p.z) * n.z
			+ (ImmPtlEarlyCompat.UPDATED && FrontClipping.isClippingEnabled ? 0.5 : -0.5);
		return equation.set((float) n.x, (float) n.y, (float) n.z, (float) w);
	}

	public static void enablePortalClipping(VkPipelineShaderStageCreateInfo stage, MemoryStack stack) {
		VkSpecializationMapEntry.Buffer entry = VkSpecializationMapEntry.calloc(1, stack)
			.constantID(0).size(Integer.BYTES); // PORTAL_CLIPPING
		stage.pSpecializationInfo(VkSpecializationInfo.calloc(stack).pMapEntries(entry)
			.pData(stack.malloc(Integer.BYTES).putInt(0, VK10.VK_TRUE)));
	}

	@Override
	public ParticleVertexFormat getInputFormat() {
		return INPUT;
	}

	@Override
	public int extractBatch(State state, Collection<? extends TextureSheetParticle> particles, LayerBatch batch,
							long address, long bufferAddress, Vec3 cameraPos, boolean appending) {
		Vec3 origin = positionOrigin(batch, cameraPos);
		long center = address + ParticleVertexFormats.RAW_PARTICLE_BYTES;
		int stride = INPUT.getVertexSize();
		int count = 0;
		for (TextureSheetParticle particle : particles) {
			GpuParticleAddon gpuParticle = (GpuParticleAddon) particle;
			// Appends keep the visibility decision made when queued.
			if (!appending && (!particle.isAlive() || !IParticleRenderer.shouldRenderParticle(gpuParticle, cameraPos))) {
				continue;
			}

			// Preserve getter order: some modded particles depend on it.
			MemoryUtil.memPutFloat(address, (float) (gpuParticle.asyncparticles$getXo() - origin.x));
			MemoryUtil.memPutFloat(address + 4L, (float) (gpuParticle.asyncparticles$getYo() - origin.y));
			MemoryUtil.memPutFloat(address + 8L, (float) (gpuParticle.asyncparticles$getZo() - origin.z));
			MemoryUtil.memPutFloat(address + 12L, (float) (gpuParticle.asyncparticles$getX() - origin.x));
			MemoryUtil.memPutFloat(address + 16L, (float) (gpuParticle.asyncparticles$getY() - origin.y));
			MemoryUtil.memPutFloat(address + 20L, (float) (gpuParticle.asyncparticles$getZ() - origin.z));
			MemoryUtil.memPutFloat(address + 24L, gpuParticle.asyncparticles$getQuadSize(0f));
			int oColor = gpuParticle.asyncparticles$getOColor();
			MemoryUtil.memPutInt(address + 48L, oColor);
			MemoryUtil.memPutFloat(address + 60L, gpuParticle.asyncparticles$getORoll());
			MemoryUtil.memPutInt(address + 56L, appending ? gpuParticle.asyncparticles$getCachedLight()
				: gpuParticle.asyncparticles$getGpuLightCoords(0f));
			MemoryUtil.memPutFloat(address + 32L, gpuParticle.asyncparticles$getU0());
			MemoryUtil.memPutFloat(address + 36L, gpuParticle.asyncparticles$getV0());
			MemoryUtil.memPutFloat(address + 40L, gpuParticle.asyncparticles$getU1());
			MemoryUtil.memPutFloat(address + 44L, gpuParticle.asyncparticles$getV1());
			MemoryUtil.memPutFloat(address + 28L, gpuParticle.asyncparticles$getQuadSize(1f));
			MemoryUtil.memPutInt(address + 52L, gpuParticle.asyncparticles$getColor(oColor));
			MemoryUtil.memPutFloat(address + 64L, gpuParticle.asyncparticles$getRoll());
			gpuParticle.asyncparticles$postTick(address, appending);

			AABB box = particle.getBoundingBox();
			MemoryUtil.memPutFloat(center, (float) ((box.minX + box.maxX) * 0.5 - origin.x));
			MemoryUtil.memPutFloat(center + 4, (float) ((box.minY + box.maxY) * 0.5 - origin.y));
			MemoryUtil.memPutFloat(center + 8, (float) ((box.minZ + box.maxZ) * 0.5 - origin.z));
			MemoryUtil.memCopy(address, bufferAddress, stride);
			bufferAddress += stride;
			count++;
		}
		return count;
	}

	@Override
	public State createGlState() {
		State state = new State();
		state.multiDrawFirst = new int[2];
		state.multiDrawCount = new int[2];
		return state;
	}

	@Override
	public void configureVkShaderStage(VkPipelineShaderStageCreateInfo stage, MemoryStack stack) {
		enablePortalClipping(stage, stack);
	}

	@Override
	public int getVkPushConstantSize() {
		return VK_BASE_PUSH_CONSTANT_BYTES + VK_CLIP_PLANE_BYTES;
	}

	@Override
	public State createVkState() {
		return new State();
	}

	@Override
	public IParticleBatchKey batchKey(TextureSheetParticle particle) {
		// Input key: split each level/layer into regions with separate position origins.
		return new ImmPtlRegionKey(particle.getRenderType(), ((IEParticle) particle).portal_getWorld(),
			region(particle.x), region(particle.y), region(particle.z));
	}

	private static int region(double coordinate) {
		return (int) Math.floor(coordinate / REGION_SIZE);
	}

	private static Vec3 regionOrigin(int x, int y, int z) {
		return new Vec3((x + 0.5) * REGION_SIZE, (y + 0.5) * REGION_SIZE, (z + 0.5) * REGION_SIZE);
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
	public LayerBatch createBatch(IParticleBatchKey key, Vec3 snapshotCamPos) {
		// Input batches only contain ImmPtlRegionKey, created by batchKey(particle).
		ImmPtlRegionKey region = (ImmPtlRegionKey) key;
		return new ImmPtlLayerBatch(key, regionOrigin(region.x(), region.y(), region.z()));
	}

	@Override
	public Vec3 positionOrigin(LayerBatch batch, Vec3 snapshotCamPos) {
		return ((ImmPtlLayerBatch) batch).origin;
	}

	@Override
	public IParticleRenderKey renderKey(ParticleRenderType layer) {
		// Output key: select the current level/layer from the shared slice map, regardless of region.
		return new ImmPtlRenderKey(layer, Minecraft.getInstance().level);
	}

	@Override
	public IComputeReuseCondition prepareView(State state, List<LayerBatch> batches, Camera camera, float partialTicks) {
		state.firstBatch = 0;
		state.endBatch = 0;
		state.targetOffset = 0;
		state.visibleParticleCount = 0;
		ClientLevel level = Minecraft.getInstance().level;
		boolean found = false;
		for (int i = 0; i < batches.size(); i++) {
			LayerBatch batch = batches.get(i);
			// Select the world using the input ImmPtlRegionKey, ImmPtlRenderKey keys only index slices.
			if (((ImmPtlRegionKey) batch.key).level() == level) {
				if (!found) {
					found = true;
					state.firstBatch = i;
					state.targetOffset = batch.targetOffset;
				}
				state.endBatch = i + 1;
				state.visibleParticleCount += batch.count();
			} else if (found) {
				// Batches for the same world are contiguous.
				break;
			}
		}
		if (state.visibleParticleCount == 0) {
			return null;
		}
		ImmPtlComputeReuseCondition view = ImmPtlComputeReuseCondition.of(level, camera, partialTicks);
		state.clippingPlane = view.clippingPlane();
		return view;
	}

	@Override
	public void prepareGlCompute(State state,
								 Camera camera,
								 float partialTicks,
								 Vec3 snapshotCamPos,
								 int particleCount,
								 int transformFeedback,
								 int targetBuffer) {
		ParticleTransformFeedbackShader.getInstance().use();
		long particleBytes = 4L * ParticleVertexFormats.IDENTITY_PARTICLE.getVertexSize();
		Backends.glTf.glBindTransformFeedbackBufferRange(transformFeedback, 0, targetBuffer,
			state.targetOffset * particleBytes, state.visibleParticleCount * particleBytes);
	}

	@Override
	public void drawGlCompute(State state, Camera camera, float partialTicks, Vec3 snapshotCamPos,
							  List<LayerBatch> batches, int particleLimit) {
		Vec3 position = camera.getPosition();
		for (int i = state.firstBatch; i < state.endBatch; i++) {
			ImmPtlLayerBatch batch = (ImmPtlLayerBatch) batches.get(i);
			Vec3 origin = batch.origin;
			Vector4f plane = planeRelativeTo(state.clippingPlane, origin, state.equation);
			GL20C.glUniform4f(ParticleTransformFeedbackShader.getInstance().ImmPtl_PortalPlane, plane.x, plane.y, plane.z, plane.w);
			ParticleTransformFeedbackShader.getInstance().setup(
				partialTicks,
				camera.getLeftVector().x(), camera.getLeftVector().y(), camera.getLeftVector().z(),
				camera.getUpVector().x(), camera.getUpVector().y(), camera.getUpVector().z(),
				(float) (origin.x - position.x),
				(float) (origin.y - position.y),
				(float) (origin.z - position.z));
			if (batch.tickCount > 0 && batch.appendCount > 0) {
				state.multiDrawFirst[0] = batch.tickOffset;
				state.multiDrawCount[0] = batch.tickCount;
				state.multiDrawFirst[1] = particleLimit + batch.appendOffset;
				state.multiDrawCount[1] = batch.appendCount;
				Backends.gl.glMultiDrawArrays(GL11C.GL_POINTS, state.multiDrawFirst, state.multiDrawCount);
			} else if (batch.tickCount > 0) {
				GL11C.glDrawArrays(GL11C.GL_POINTS, batch.tickOffset, batch.tickCount);
			} else if (batch.appendCount > 0) {
				GL11C.glDrawArrays(GL11C.GL_POINTS, particleLimit + batch.appendOffset, batch.appendCount);
			}
		}
	}

	@Override
	public void dispatchVkBatches(State state,
								  long pipelineLayout,
								  ByteBuffer constants,
								  List<LayerBatch> batches,
								  Vec3 snapshotCamPos,
								  Camera camera,
								  float partialTicks,
								  int groupCount) {
		Vec3 position = camera.getPosition();
		VkCommandBuffer commandBuffer = Renderer.getCommandBuffer();
		for (int i = state.firstBatch; i < state.endBatch; i++) {
			ImmPtlLayerBatch batch = (ImmPtlLayerBatch) batches.get(i);
			if (batch.groupCount == 0) {
				continue;
			}
			Vec3 origin = batch.origin;
			IVkParticlePipeline.putVkBatch(constants, origin, position, batch.groupOffset, 0);
			Vector4f plane = planeRelativeTo(state.clippingPlane, origin, state.equation);
			plane.get(VK_BASE_PUSH_CONSTANT_BYTES, constants);
			VK10.vkCmdPushConstants(commandBuffer, pipelineLayout, VK10.VK_SHADER_STAGE_COMPUTE_BIT, 0, constants);
			VK10.vkCmdDispatch(commandBuffer, batch.groupCount, 1, 1);
		}
	}

	@Override
	public ParticleLayout buildGlLayout(State state, List<LayerBatch> batches, int particleLimit) {
		return buildLayout(batches);
	}

	@Override
	public VkLayoutResult buildVkLayout(List<LayerBatch> batches, int particleLimit) {
		ParticleLayout particleLayout = buildLayout(batches);
		int groups = 0;
		for (LayerBatch layerBatch : batches) {
			ImmPtlLayerBatch batch = (ImmPtlLayerBatch) layerBatch;
			batch.groupOffset = groups;
			batch.groupCount = (batch.tickCount + VkCompParticleRenderer.WORKGROUP_SIZE - 1) / VkCompParticleRenderer.WORKGROUP_SIZE
				+ (batch.appendCount + VkCompParticleRenderer.WORKGROUP_SIZE - 1) / VkCompParticleRenderer.WORKGROUP_SIZE;
			groups += batch.groupCount;
		}
		return new VkLayoutResult(particleLayout, groups);
	}

	private ParticleLayout buildLayout(List<LayerBatch> batches) {
		Map<ClientLevel, Map<ParticleRenderType, List<LayerBatch>>> levels = new Object2ReferenceLinkedOpenHashMap<>();
		for (LayerBatch batch : batches) {
			// Batches retain their input ImmPtlRegionKey; merging output slices does not replace it.
			levels.computeIfAbsent(((ImmPtlRegionKey) batch.key).level(), ignored -> new Object2ReferenceLinkedOpenHashMap<>())
				.computeIfAbsent(batch.key.layer(), ignored -> new ReferenceArrayList<>()).add(batch);
		}
		Map<IParticleRenderKey, ParticleLayout.Slice> slices = new Object2ReferenceOpenHashMap<>(batches.size());
		batches.clear();
		int totalCount = 0;
		for (Map.Entry<ClientLevel, Map<ParticleRenderType, List<LayerBatch>>> level : levels.entrySet()) {
			for (Map.Entry<ParticleRenderType, List<LayerBatch>> layer : level.getValue().entrySet()) {
				int start = totalCount;
				for (LayerBatch batch : layer.getValue()) {
					batch.targetOffset = totalCount;
					totalCount += batch.count();
					batches.add(batch);
				}
				if (totalCount > start) {
					// Merge all regions of this level/layer; different levels have separate output ranges.
					slices.put(new ImmPtlRenderKey(layer.getKey(), level.getKey()),
						new ParticleLayout.Slice(layer.getKey(), start, totalCount - start));
				}
			}
		}
		return ParticleLayout.of(totalCount, slices);
	}

	public static class State {
		int firstBatch;
		int endBatch;
		int targetOffset;
		int visibleParticleCount;
		int[] multiDrawFirst;
		int[] multiDrawCount;
		@Nullable Plane clippingPlane;
		final Vector4f equation = new Vector4f();
	}
}
