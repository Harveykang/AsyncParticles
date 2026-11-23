package fun.qu_an.minecraft.asyncparticles.client.util;

import com.mojang.blaze3d.systems.RenderSystem;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ParticleThreadLocal;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import org.lwjgl.system.MemoryStack;

public class MemStackUtil {
	private static final ParticleThreadLocal<MemoryStack> MEMORY_STACKS = ParticleThreadLocal.withInitial(ThreadUtil::isOnMainThread, MemoryStack::create);

	@SuppressWarnings("resource")
	public static MemoryStack stackPush() {
		return stackGet().push();
	}

	public static MemoryStack stackGet() {
		return MEMORY_STACKS.getSafe(MemoryStack::stackGet);
	}
}
