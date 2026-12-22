package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl;

import fun.qu_an.minecraft.asyncparticles.client.core.backend.Backends;
import org.lwjgl.opengl.*;

import java.nio.ByteBuffer;

public class ParticleVertexBuffer {
	public final int vao;
	public final int vbo;
	private ByteBuffer oldBuffer;
	private int size;
	private boolean mapped = false;
	private final int usage;
	private int mapOffset;

	public ParticleVertexBuffer(int usage) {
		this(Backends.gl.glGenVertexArrays(), Backends.gl.glGenBuffers(), usage);
	}

	public ParticleVertexBuffer(int vao, int usage) {
		this(vao, Backends.gl.glGenBuffers(), usage);
	}

	public ParticleVertexBuffer(int vao, int vbo, int usage) {
		this.vao = vao;
		this.vbo = vbo;
		this.usage = usage;
	}

	public static void unbind() {
		GL30C.glBindVertexArray(0);
		GL15C.glBindBuffer(GL15C.GL_ARRAY_BUFFER, 0);
	}

	public void bind() {
		if (vao > 0) {
			GL30C.glBindVertexArray(vao);
		}
		GL15C.glBindBuffer(GL15C.GL_ARRAY_BUFFER, vbo);
	}

	public boolean ensureSize(int size) {
		if (this.size >= size) {
			return false;
		}
		resize(size);
		return true;
	}

	public void resize(int size) {
		Backends.gl.glBufferData(vbo, size, usage);
		this.size = size;
	}

	public ByteBuffer map(int size) {
		return map(size, true);
	}

	public ByteBuffer map(int size, boolean invalidateBufferBit) {
		return mapRange(0, size, invalidateBufferBit);
	}

	public ByteBuffer mapRange(int offset, int size, boolean invalidateBufferBit) {
		if (offset + size > this.size) {
			throw new IllegalArgumentException("Range exceeds buffer size: " + (offset + size) + " > " + this.size);
		}
		if (mapped) {
			throw new IllegalStateException("Buffer is already mapped");
		}
		int flags = GL30C.GL_MAP_WRITE_BIT | GL30C.GL_MAP_FLUSH_EXPLICIT_BIT
			| (invalidateBufferBit ? GL30C.GL_MAP_INVALIDATE_BUFFER_BIT : 0);
		ByteBuffer buf = Backends.gl.glMapBufferRange(vbo, offset, size, flags, oldBuffer);
		if (buf == null) {
			throw MappingFailure.mappingFailure(this, offset, size, flags);
		}
		mapped = true;
		mapOffset = offset;
		return this.oldBuffer = buf;
	}

	public void flush(int size) {
		if (mapOffset + size > this.size) {
			throw new IllegalArgumentException("Flushing more bytes than buffer size: " + (mapOffset + size) + " > " + this.size);
		}
		if (!mapped) {
			throw new IllegalStateException("Buffer is not mapped");
		}
		Backends.gl.glFlushMappedBufferRange(vbo, 0, size);
	}

	public void flush(int offset, int size) {
		if (mapOffset + offset + size > this.size) {
			throw new IllegalArgumentException("Flushing more bytes than buffer size: " + (mapOffset + offset + size) + " > " + this.size);
		}
		if (!mapped) {
			throw new IllegalStateException("Buffer is not mapped");
		}
		Backends.gl.glFlushMappedBufferRange(vbo, offset, size);
	}

	public void unmap() {
		if (!mapped) {
			throw new IllegalStateException("Buffer is not mapped");
		}
		Backends.gl.glUnmapBuffer(vbo);
		mapped = false;
	}

	public void flushAndUnmap(int offset, int size) {
		if (mapOffset + offset + size > this.size) {
			throw new IllegalArgumentException("Unmapping more bytes than buffer size: " + (offset + size) + " > " + this.size);
		}
		if (!mapped) {
			throw new IllegalStateException("Buffer is not mapped");
		}
		Backends.gl.glFlushMappedBufferRange(vbo, offset, size);
		Backends.gl.glUnmapBuffer(vbo);
		mapped = false;
	}

	public void delete() {
		delete(true, true);
	}

	public void delete(boolean deleteVao, boolean deleteVbo) {
		if (mapped) {
			unmap();
		}
		if (deleteVao && vao > 0) {
			GL30C.glDeleteVertexArrays(vao);
		}
		if (deleteVbo && vbo > 0) {
			GL15C.glDeleteBuffers(vbo);
		}
	}

	public int getSize() {
		return size;
	}

	public boolean isMapped() {
		return mapped;
	}

	public ByteBuffer getOldBuffer() {
		return oldBuffer;
	}

	public int getMapOffset() {
		return mapOffset;
	}

	public int getUsage() {
		return usage;
	}
}
