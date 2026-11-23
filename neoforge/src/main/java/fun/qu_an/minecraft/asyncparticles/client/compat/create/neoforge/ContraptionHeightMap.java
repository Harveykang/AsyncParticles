package fun.qu_an.minecraft.asyncparticles.client.compat.create.neoforge;

import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.HeightMap;
import it.unimi.dsi.fastutil.longs.Long2ByteMap;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;

public class ContraptionHeightMap extends HeightMap {
	public static final byte DEFAULT_MOVING = -1;
	private Long2ByteMap movingMap, pendingMovingMap;
	private final byte defaultMoving;

	public ContraptionHeightMap() {
		this(DEFAULT_MOVING);
	}

	public ContraptionHeightMap(byte defaultMoving) {
		super();
		this.defaultMoving = defaultMoving;
		this.movingMap = newMovingMap(defaultMoving);
		this.pendingMovingMap = newMovingMap(defaultMoving);
		HeightMap.State state = super.state;
		super.state = new State(state, movingMap);
	}

	public ContraptionHeightMap(float defaultHeight, byte defaultMoving) {
		super(defaultHeight);
		this.defaultMoving = defaultMoving;
		this.movingMap = newMovingMap(defaultMoving);
		this.pendingMovingMap = newMovingMap(defaultMoving);
		HeightMap.State state = super.state;
		super.state = new State(state, movingMap);
	}

	private static Long2ByteMap newMovingMap(byte defaultMoving) {
		Long2ByteMap map = new Long2ByteOpenHashMap();
		map.defaultReturnValue(defaultMoving);
		return map;
	}

	@Override
	public void beginUpdate(int centerX, int centerZ, int range) {
		super.beginUpdate(centerX, centerZ, range);
		pendingMovingMap.clear();
	}

	@Override
	protected void swapMaps() {
		super.swapMaps();
		Long2ByteMap oldMap = movingMap;
		movingMap = pendingMovingMap;
		pendingMovingMap = oldMap;
	}

	@Override
	protected State createSnapshot() {
		return new State(super.createSnapshot(), pendingMovingMap);
	}

	public void setMoving(int x, int z, boolean moving) {
		if (!isUpdating()) {
			throw new IllegalStateException("Must call beginUpdate before setMoving");
		}
		pendingMovingMap.put(asLong(x, z), moving ? (byte) 1 : (byte) 0);
	}

	public void setMoving(long xz, boolean moving) {
		if (!isUpdating()) {
			throw new IllegalStateException("Must call beginUpdate before setMoving");
		}
		pendingMovingMap.put(xz, moving ? (byte) 1 : (byte) 0);
	}

	public byte getPendingMoving(int x, int z) {
		if (!isUpdating()) {
			throw new IllegalStateException("Must call beginUpdate before getPendingMoving");
		}
		return getPendingMoving0(asLong(x, z));
	}

	public byte getPendingMoving(long xz) {
		if (!isUpdating()) {
			throw new IllegalStateException("Must call beginUpdate before getPendingMoving");
		}
		return getPendingMoving0(xz);
	}

	private byte getPendingMoving0(long xz) {
		return pendingMovingMap.get(xz);
	}

	@Override
	public State getState() {
		return (State) super.getState();
	}

	public byte getDefaultMoving() {
		return defaultMoving;
	}

	public static class State extends HeightMap.State {
		private final Long2ByteMap movingMap;

		public State(HeightMap.State parent, Long2ByteMap movingMap) {
			super(parent);
			this.movingMap = movingMap;
		}

		public byte isMoving(int x, int z) {
			return movingMap.get(asLong(x, z));
		}
	}
}
