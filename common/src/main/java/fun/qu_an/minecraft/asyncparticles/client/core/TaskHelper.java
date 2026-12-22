package fun.qu_an.minecraft.asyncparticles.client.core;

import fun.qu_an.minecraft.asyncparticles.client.util.ExceptionUtil;
import it.unimi.dsi.fastutil.objects.ReferenceArrayList;
import org.jetbrains.annotations.NotNull;

import java.util.Collection;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinTask;
import java.util.function.Consumer;

public final class TaskHelper {
	private static final Consumer<Exception> RETHROW = ExceptionUtil::toThrowDirectly;
	private final ForkJoinPool executor;
	private final List<Runnable> groups = new ReferenceArrayList<>();
	private final List<Runnable> tasks = new ReferenceArrayList<>();
	private final List<ForkJoinTask<?>> futures = new ReferenceArrayList<>();

	public TaskHelper(ForkJoinPool executor) {
		this.executor = executor;
	}

	public void addTask(@NotNull Runnable task) {
		tasks.add(task);
	}

	public ForkJoinTask<?> submitPrerequisite(@NotNull Runnable task) {
		ForkJoinTask<?> future = executor.submit(task);
		groups.add(0, future::join);
		return future;
	}

	public void addTasks(Collection<? extends Runnable> tasks) {
		this.tasks.addAll(tasks);
	}

	public void groupTasks(boolean parallel) {
		if (tasks.size() == 1) {
			groups.add(tasks.remove(0));
		} else {
			groupTasks(parallel, RETHROW);
		}
	}

	/**
	 * @param exceptionHandler Provides a handler for exceptions thrown by this group
	 */
	public void groupTasks(boolean parallel, Consumer<Exception> exceptionHandler) {
		if (!tasks.isEmpty()) {
			groups.add(new Group(tasks.toArray(new Runnable[tasks.size()]), parallel, exceptionHandler));
			tasks.clear();
		}
	}

	public void submitImmediately(@NotNull Runnable task) {
		futures.add(executor.submit(task));
	}

	private Runnable takeBatch(Consumer<Exception> exceptionHandler) {
		int size = groups.size();
		if (size == 1) {
			Runnable task = groups.remove(0);
			return exceptionHandler == RETHROW ? task : () -> runTask(task, exceptionHandler);
		}
		Group batch = new Group(groups.toArray(new Runnable[size]), false, exceptionHandler);
		groups.clear();
		return batch;
	}

	/**
	 * @param exceptionHandler Provides a handler for exceptions thrown by any group
	 */
	public void submitAll(Consumer<Exception> exceptionHandler) {
		groupTasks(false);
		if (!groups.isEmpty()) {
			submitImmediately(takeBatch(exceptionHandler));
		}
	}

	public void submitAll() {
		submitAll(RETHROW);
	}

	/**
	 * @param exceptionHandler Provides a handler for exceptions thrown by any group
	 * @param orElse           Runnable to run if there are no groups to submit
	 */
	public void submitAll(Runnable whenStarted, Runnable whenCompleted, Consumer<Exception> exceptionHandler, Runnable orElse) {
		groupTasks(false);
		if (groups.isEmpty()) {
			orElse.run();
			return;
		}

		Runnable batch = takeBatch(exceptionHandler);
		submitImmediately(() -> {
			try {
				whenStarted.run();
				batch.run();
			} finally {
				whenCompleted.run();
			}
		});
	}

	public void waitForCompletion(Consumer<Exception> exceptionHandler) {
		if (futures.isEmpty()) {
			return;
		}
		try {
			awaitTasks(futures, exceptionHandler);
		} finally {
			futures.clear();
		}
	}

	private static void awaitTasks(List<ForkJoinTask<?>> futures, Consumer<Exception> exceptionHandler) {
		try {
			for (ForkJoinTask<?> task : futures) {
				try {
					task.get();
				} catch (InterruptedException | ExecutionException e) {
					task.quietlyJoin(); // An interrupted get can leave this task running.
					exceptionHandler.accept(e);
				}
			}
		} catch (Throwable failure) {
			futures.forEach(ForkJoinTask::quietlyJoin);
			throw failure;
		}
	}

	public ForkJoinPool executor() {
		return executor;
	}

	public boolean isRunning() {
		return !futures.isEmpty();
	}

	public void runAllTasks() {
		if (!groups.isEmpty()) {
			for (Runnable task : groups) {
				if (task instanceof Group group) {
					group.runAll();
				} else {
					task.run();
				}
			}
			groups.clear();
		}
		if (!tasks.isEmpty()) {
			tasks.forEach(Runnable::run);
			tasks.clear();
		}
	}

	public void disposeTasks() {
		tasks.clear();
		groups.clear();
	}

	public int taskCount() {
		return tasks.size();
	}

	private static void runTask(Runnable task, Consumer<Exception> exceptionHandler) {
		try {
			task.run();
		} catch (Exception e) {
			exceptionHandler.accept(e);
		}
	}

	private final class Group implements Runnable {
		private final Runnable[] tasks;
		private final boolean parallel;
		private final Consumer<Exception> exceptionHandler;

		private Group(Runnable[] tasks, boolean parallel, Consumer<Exception> exceptionHandler) {
			this.tasks = tasks;
			this.parallel = parallel;
			this.exceptionHandler = exceptionHandler;
		}

		private void runAll() {
			for (Runnable task : tasks) {
				runTask(task, exceptionHandler);
			}
		}

		@Override
		public void run() {
			if (!parallel) {
				runAll();
				return;
			}
			List<ForkJoinTask<?>> groupFutures = new ReferenceArrayList<>(tasks.length);
			try {
				for (Runnable task : tasks) {
					groupFutures.add(executor.submit(task));
				}
			} catch (Throwable failure) {
				groupFutures.forEach(ForkJoinTask::quietlyJoin);
				throw failure;
			}
			awaitTasks(groupFutures, exceptionHandler);
		}
	}
}
