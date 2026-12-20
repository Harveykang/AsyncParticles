package fun.qu_an.minecraft.asyncparticles.client.util;

import com.mojang.blaze3d.vertex.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;

public class FakeBufferBuilder extends BufferBuilder {
	public static final FakeBufferBuilder INSTANCE = new FakeBufferBuilder();

	protected FakeBufferBuilder() {
		super(0);
	}

	public void begin(@NotNull VertexFormat.Mode mode, @NotNull VertexFormat format) {
	}

	@Override
	public void setQuadSorting(VertexSorting quadSorting) {
	}

	@Override
	public void restoreSortState(SortState sortState) {
	}

	@Override
	public void putByte(int index, byte byteValue) {
	}

	@Override
	public void putShort(int index, short shortValue) {
	}

	@Override
	public void putFloat(int index, float floatValue) {
	}

	@Override
	public void endVertex() {
	}

	@Override
	public void nextElement() {
	}

	@Override
	public void vertex(
		float x,
		float y,
		float z,
		float red,
		float green,
		float blue,
		float alpha,
		float texU,
		float texV,
		int overlayUV,
		int lightmapUV,
		float normalX,
		float normalY,
		float normalZ
	) {
	}

	public void clear() {
	}

	public void discard() {
	}

	public SortState getSortState() {
		throw new UnsupportedOperationException("Cannot get sort state of a " + this.getClass().getSimpleName());
	}

	public boolean isCurrentBatchEmpty() {
		return true;
	}

	@Override
	@Nullable
	public RenderedBuffer endOrDiscardIfEmpty() {
		return null;
	}

	@Override
	public RenderedBuffer end() {
		return FakeRenderedBuffer.INSTANCE;
	}

	@Override
	public VertexConsumer color(int red, int green, int blue, int alpha) {
		throw new UnsupportedOperationException("Cannot set color in a " + this.getClass().getSimpleName());
	}

	@Override
	public VertexFormatElement currentElement() {
		throw new UnsupportedOperationException("Cannot get the current element in a " + this.getClass().getSimpleName());
	}

	public boolean building() {
		return false;
	}

	private static final class FakeRenderedBuffer extends RenderedBuffer {
		private static final ByteBuffer EMPTY = ByteBuffer.allocateDirect(0);
		private static final FakeRenderedBuffer INSTANCE = new FakeRenderedBuffer();

		private FakeRenderedBuffer() {
			FakeBufferBuilder.INSTANCE.super(0, new DrawState(DefaultVertexFormat.PARTICLE, 0, 0,
				VertexFormat.Mode.QUADS, VertexFormat.IndexType.SHORT, false, true));
		}

		@Override
		public ByteBuffer vertexBuffer() {
			return EMPTY;
		}

		@Override
		public ByteBuffer indexBuffer() {
			return EMPTY;
		}

		@Override
		public void release() {
		}
	}
}
