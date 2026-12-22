package fun.qu_an.minecraft.asyncparticles.client.util.concurrent;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;

public class ReentrantSpinLock implements SpinLock {
	private static final VarHandle OWNER;

	static {
		try {
			OWNER = MethodHandles.lookup()
				.findVarHandle(ReentrantSpinLock.class, "owner", Thread.class);
		} catch (ReflectiveOperationException e) {
			throw new ExceptionInInitializerError(e);
		}
	}

	@SuppressWarnings("unused")
	private volatile Thread owner;
	private int reentrantHolds;

	@Override
	public void lock() {
		Thread currentThread = Thread.currentThread();
		if (owner == currentThread) {
			++reentrantHolds;
		} else if (!OWNER.compareAndSet(this, null, currentThread)) {
			lockContended(currentThread);
		}
	}

	private void lockContended(Thread currentThread) {
		int spins = 0;
		do {
			if (spins < 50) {
				Thread.onSpinWait();
				++spins;
			} else {
				Thread.yield();
			}
		} while (owner != null || !OWNER.compareAndSet(this, null, currentThread));
	}

	@Override
	public void unlock() {
		if (Thread.currentThread() != owner) {
			throw new IllegalMonitorStateException("Attempt to unlock a lock held by another thread!");
		}
		if (reentrantHolds == 0) {
			OWNER.setRelease(this, null);
		} else {
			--reentrantHolds;
		}
	}
}
