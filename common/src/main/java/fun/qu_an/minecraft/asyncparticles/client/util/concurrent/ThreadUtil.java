package fun.qu_an.minecraft.asyncparticles.client.util.concurrent;

import com.mojang.blaze3d.systems.RenderSystem;
import com.sun.jna.Platform;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.AsyncTickerThread;
import net.minecraft.client.Minecraft;

import java.util.function.BooleanSupplier;

public class ThreadUtil {
	public static final boolean X86 = Platform.isIntel();
	public static final boolean AARCH64 = Platform.isARM() && Platform.is64Bit();

	public static void assertNotParticleThread() {
		if (isOnParticleThread()) {
			throw new IllegalStateException("Cannot call this method from particle thread");
		}
	}

	public static boolean isOnParticleThread() {
		Class<? extends Thread> tClass = Thread.currentThread().getClass();
		return tClass == AsyncTickerThread.class;
	}

	public static boolean isOnClientTickThread() {
		return isOnMainThread() || isOnParticleThread();
	}

	public static void runOnClient(Runnable runnable) {
		Minecraft.getInstance().execute(runnable);
	}

	public static void enqueueClientTask(Runnable runnable) {
		Minecraft.getInstance().pendingRunnables.add(runnable);
	}

	public static boolean isOnMainThread() {
		return RenderSystem.isOnRenderThread();
	}

	public static void assertOnMainThread() {
		RenderSystem.assertOnRenderThread();
	}

	public static BooleanSupplier currentThreadPredicate() {
		Thread thread = Thread.currentThread();
		return () -> Thread.currentThread() == thread;
	}
}
