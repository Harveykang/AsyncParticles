package fun.qu_an.minecraft.asyncparticles.client.util.concurrent;

import java.util.function.BooleanSupplier;

public final class IntParticleThreadLocal extends ParticleThreadLocal<Integer> {
	private final int initialValue;
	private final ThreadLocal<Integer> fallback;
	private int mainValue;

	public IntParticleThreadLocal(int initialValue) {
		this(ThreadUtil.currentThreadPredicate(), initialValue);
	}

	public IntParticleThreadLocal(BooleanSupplier isMainThread, int initialValue) {
		super(isMainThread, true);
		this.initialValue = initialValue;
		mainValue = initialValue;
		fallback = ThreadLocal.withInitial(() -> initialValue);
	}

	private int getWorker(AsyncParticleWorkerThread worker) {
		// A 0 in the array represents the initial value of this instance,
		// performing a bitwise XOR operation restores any int.
		return worker.getIntSlot(index) ^ initialValue;
	}

	private void setWorker(AsyncParticleWorkerThread worker, int value) {
		worker.setIntSlot(index, value ^ initialValue);
	}

	public int getInt() {
		if (isMainThread.getAsBoolean()) {
			return mainValue;
		} else if (Thread.currentThread() instanceof AsyncParticleWorkerThread worker) {
			return getWorker(worker);
		}
		return fallback.get();
	}

	public boolean getBoolean() {
		return getInt() != 0;
	}

	public void set(boolean value) {
		set(value ? 1 : 0);
	}

	public void set(int value) {
		if (isMainThread.getAsBoolean()) {
			mainValue = value;
		} else if (Thread.currentThread() instanceof AsyncParticleWorkerThread worker) {
			setWorker(worker, value);
		} else {
			fallback.set(value);
		}
	}

	@Override
	protected Integer getMain() {
		return mainValue;
	}

	@Override
	public Integer getUnsafe() {
		return getWorker((AsyncParticleWorkerThread) Thread.currentThread());
	}

	@Override
	public void setUnsafe(Integer value) {
		setWorker((AsyncParticleWorkerThread) Thread.currentThread(), value);
	}

	@Override
	public Integer get() {
		return getInt();
	}

	@Override
	public void set(Integer value) {
		set(value.intValue());
	}

	@Override
	public void remove() {
		if (isMainThread.getAsBoolean()) {
			mainValue = initialValue;
		} else if (Thread.currentThread() instanceof AsyncParticleWorkerThread worker) {
			worker.setIntSlot(index, 0);
		} else {
			fallback.remove();
		}
	}
}
