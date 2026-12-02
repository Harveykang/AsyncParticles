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
	private final ForkJoinPool executor;
	private final List<Group> groups = new ReferenceArrayList<>();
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
		groups.add(0, new SequentialGroup(List.of(future::join)));
		return future;
	}

	public void addTasks(Collection<? extends Runnable> tasks) {
		this.tasks.addAll(tasks);
	}

	public void groupTasks(boolean parallel) {
		if (tasks.isEmpty()) {
			return;
		}
		List<Runnable> taskSnapshot = new ReferenceArrayList<>(this.tasks);
		this.tasks.clear();
		groups.add(parallel ? new ParallelGroup(taskSnapshot) : new SequentialGroup(taskSnapshot));
	}

	/**
	 * @param exceptionHandler Provides a handler for exceptions thrown by this group
	 */
	public void groupTasks(boolean parallel, Consumer<Exception> exceptionHandler) {
		if (tasks.isEmpty()) {
			return;
		}
		List<Runnable> taskSnapshot = new ReferenceArrayList<>(this.tasks);
		this.tasks.clear();
		groups.add(parallel ? new ParallelGroup(taskSnapshot, exceptionHandler) : new SequentialGroup(taskSnapshot, exceptionHandler));
	}

	public void submitImmediately(@NotNull Runnable task) {
		futures.add(executor.submit(task));
	}

	/**
	 * @param exceptionHandler Provides a handler for exceptions thrown by any group
	 */
	public void submitAll(Consumer<Exception> exceptionHandler) {
		groupTasks(false);
		if (groups.isEmpty()) {
			return;
		}

		if (groups.size() == 1) {
			Group group = groups.remove(0);
			ForkJoinTask<?> task = executor.submit(() -> {
				try {
					group.run();
				} catch (Exception e) {
					exceptionHandler.accept(e);
				}
			});
			futures.add(task);
			return;
		}

		List<Runnable> groupsSnapshot = new ReferenceArrayList<>(groups);
		groups.clear();

		ForkJoinTask<?> compoundFuture = executor.submit(() -> {
			for (Runnable group : groupsSnapshot) {
				try {
					group.run();
				} catch (Exception e) {
					exceptionHandler.accept(e);
				}
			}
		});
		futures.add(compoundFuture);
	}

	public void submitAll() {
		submitAll(ExceptionUtil::toThrowDirectly);
	}

	/**
	 * @param exceptionHandler Provides a handler for exceptions thrown by any group
	 * @param orElse           Runnable to run if there are no groups to submit
	 */
	public void submitAll(Runnable whenStarted, Runnable whenCompleted, Consumer<Exception> exceptionHandler, Runnable orElse) {
		if (!tasks.isEmpty()) {
			groupTasks(false);
		}
		if (groups.isEmpty()) {
			orElse.run();
			return;
		}

		if (groups.size() == 1) {
			Group group = groups.remove(0);
			ForkJoinTask<?> task = executor.submit(() -> {
				try {
					whenStarted.run();
					try {
						group.run();
					} catch (Exception e) {
						exceptionHandler.accept(e);
					}
				} finally {
					whenCompleted.run();
				}
			});
			futures.add(task);
			return;
		}

		List<Runnable> groupsSnapshot = new ReferenceArrayList<>(groups);
		groups.clear();

		ForkJoinTask<?> compoundFuture = executor.submit(() -> {
			try {
				whenStarted.run();
				for (Runnable group : groupsSnapshot) {
					try {
						group.run();
					} catch (Exception e) {
						exceptionHandler.accept(e);
					}
				}
			} finally {
				whenCompleted.run();
			}
		});
		futures.add(compoundFuture);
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
			groups.forEach(Group::runAll);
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

	private static sealed abstract class Group implements Runnable permits ParallelGroup, SequentialGroup {
		protected final List<Runnable> tasks;
		protected final Consumer<Exception> exceptionHandler;

		private Group(List<Runnable> tasks) {
			this(tasks, ExceptionUtil::toThrowDirectly);
		}

		public Group(List<Runnable> tasks, Consumer<Exception> exceptionHandler) {
			this.tasks = tasks;
			this.exceptionHandler = exceptionHandler;
		}

		protected void runAll() {
			for (Runnable task : tasks) {
				try {
					task.run();
				} catch (Exception e) {
					exceptionHandler.accept(e);
				}
			}
		}
	}

	private final class ParallelGroup extends Group implements Runnable {
		public ParallelGroup(List<Runnable> tasks) {
			super(tasks);
		}

		public ParallelGroup(List<Runnable> tasks, Consumer<Exception> exceptionHandler) {
			super(tasks, exceptionHandler);
		}

		@Override
		public void run() {
			List<ForkJoinTask<?>> groupFutures = new ReferenceArrayList<>(tasks.size());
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

	private static final class SequentialGroup extends Group implements Runnable {
		private SequentialGroup(List<Runnable> tasks) {
			super(tasks);
		}

		public SequentialGroup(List<Runnable> tasks, Consumer<Exception> exceptionHandler) {
			super(tasks, exceptionHandler);
		}

		@Override
		public void run() {
			runAll();
		}
	}
}
