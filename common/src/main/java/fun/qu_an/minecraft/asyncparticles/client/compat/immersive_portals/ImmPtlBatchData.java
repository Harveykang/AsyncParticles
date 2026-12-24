package fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals;

import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.LayerBatch;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.system.MemoryUtil;

public class ImmPtlBatchData extends LayerBatch.ExtraData {
	public int groupOffset;
	public int groupCount;

	public ImmPtlBatchData(Vec3 origin) {
		super(origin, 3 * Float.BYTES);
	}

	@Override
	public void extract(TextureSheetParticle particle, long address) {
		AABB box = particle.getBoundingBox();
		MemoryUtil.memPutFloat(address, (float) ((box.minX + box.maxX) * 0.5 - origin.x));
		MemoryUtil.memPutFloat(address + 4, (float) ((box.minY + box.maxY) * 0.5 - origin.y));
		MemoryUtil.memPutFloat(address + 8, (float) ((box.minZ + box.maxZ) * 0.5 - origin.z));
	}
}
