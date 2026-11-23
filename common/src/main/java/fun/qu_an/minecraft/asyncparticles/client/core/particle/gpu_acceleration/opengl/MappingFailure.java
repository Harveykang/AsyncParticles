package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl;

import com.mojang.blaze3d.platform.GlDebug;
import com.mojang.blaze3d.systems.RenderSystem;
import fun.qu_an.minecraft.asyncparticles.client.core.backend.Backends;
import net.minecraft.CrashReportCategory;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWNativeWGL;
import org.lwjgl.opengl.*;
import org.lwjgl.system.FunctionProvider;
import org.lwjgl.system.Platform;

/**
 * For wtf unknown reason the mapping can fail.
 */
public final class MappingFailure extends RuntimeException {
	public final boolean canReleaseGlResources;

	MappingFailure(String message, boolean canReleaseGlResources) {
		super(message);
		this.canReleaseGlResources = canReleaseGlResources;
	}

	static MappingFailure mappingFailure(ParticleVertexBuffer buffer, int offset, int length, int flags) {
		CrashReportCategory details = new CrashReportCategory("AsyncParticles OpenGL mapping");
		details.setDetail("Backend", Backends.gl);
		details.setDetail("Transform feedback backend", Backends.glTf);
		details.setDetail("Thread", Thread.currentThread().getName());
		details.setDetail("Render thread", () -> Boolean.toString(RenderSystem.isOnRenderThread()));
		details.setDetail("VAO / VBO", buffer.vao + " / " + buffer.vbo);
		details.setDetail("Tracked buffer size (bytes)", buffer.getSize());
		details.setDetail("Requested offset / length (bytes)", offset + " / " + length);
		details.setDetail("Mapping flags / buffer usage", "0x" + Integer.toHexString(flags) + " / 0x" + Integer.toHexString(buffer.getUsage()));
		details.setDetail("Tracked mapped / last map offset", buffer.isMapped() + " / " + buffer.getMapOffset());
		details.setDetail("Previous ByteBuffer capacity", buffer.getOldBuffer() == null ? "none" : buffer.getOldBuffer().capacity());
		details.setDetail("Minecraft window", () -> Long.toHexString(Minecraft.getInstance().getWindow().getWindow()));
		details.setDetail("GL debug output enabled", () -> Boolean.toString(GlDebug.isDebugEnabled()));
		details.setDetail("Recent driver messages", () -> String.join("\n", GlDebug.getLastOpenGlDebugMessages()));

		boolean canQueryGl = false;
		try {
			long context = GLFW.glfwGetCurrentContext();
			details.setDetail("GLFW context", Long.toHexString(context));
			if (context != 0L) {
				boolean current = true;
				int api = GLFW.glfwGetWindowAttrib(context, GLFW.GLFW_CONTEXT_CREATION_API);
				details.setDetail("GLFW context creation API", Integer.toHexString(api));
				if (Platform.get() == Platform.WINDOWS && api == GLFW.GLFW_NATIVE_CONTEXT_API) {
					long proc = 0;
					FunctionProvider provider = GL.getFunctionProvider();
					if (provider != null) {
						proc = provider.getFunctionAddress("wglGetCurrentContext");
					}
					long wgl = proc == 0L ? 0L : WGL.nwglGetCurrentContext(proc);
					long expected = GLFWNativeWGL.glfwGetWGLContext(context);
					details.setDetail("WGL current / GLFW window context", Long.toHexString(wgl) + " / " + Long.toHexString(expected));
					current = wgl != 0L && wgl == expected;
				}
				GLCapabilities caps = GL.getCapabilities();
				canQueryGl = current && caps != null && caps.OpenGL15;
				if (canQueryGl) {
					addGlDetails(buffer, details, caps);
				}
			}
		} catch (Throwable e) {
			details.setDetail("GL diagnostics failed", e);
		} finally {
			if (canQueryGl) {
				details.setDetail("GL errors during diagnostics", MappingFailure::readGlErrors);
			} else {
				details.setDetail("GL errors during diagnostics", "Unavailable: no usable current GL context");
			}
		}
		StringBuilder message = new StringBuilder("glMapBufferRange returned null\n");
		details.getDetails(message);
		return new MappingFailure(message.toString(), canQueryGl);
	}

	private static void addGlDetails(ParticleVertexBuffer buffer, CrashReportCategory details, GLCapabilities caps) {
		details.setDetail("Pending GL errors (may predate mapping)", MappingFailure::readGlErrors);
		details.setDetail("GL vendor", () -> GL11C.glGetString(GL11C.GL_VENDOR));
		details.setDetail("GL renderer", () -> GL11C.glGetString(GL11C.GL_RENDERER));
		details.setDetail("GL version", () -> GL11C.glGetString(GL11C.GL_VERSION));
		if (caps.OpenGL30) {
			details.setDetail("GL context flags", () -> Integer.toHexString(GL11C.glGetInteger(GL30C.GL_CONTEXT_FLAGS)));
			details.setDetail("Bound VAO", () -> Integer.toString(GL11C.glGetInteger(GL30C.GL_VERTEX_ARRAY_BINDING)));
		}
		if (caps.OpenGL40 || caps.GL_ARB_transform_feedback2) {
			details.setDetail("Transform feedback binding", () -> Integer.toString(GL11C.glGetInteger(GL40C.GL_TRANSFORM_FEEDBACK_BINDING)));
			details.setDetail("Transform feedback active", () -> Boolean.toString(GL11C.glGetBoolean(GL40C.GL_TRANSFORM_FEEDBACK_BUFFER_ACTIVE)));
			details.setDetail("Transform feedback paused", () -> Boolean.toString(GL11C.glGetBoolean(GL40C.GL_TRANSFORM_FEEDBACK_BUFFER_PAUSED)));
		}
		if (caps.OpenGL45 || caps.GL_KHR_robustness || caps.GL_ARB_robustness) {
			details.setDetail("Graphics reset status", () -> Integer.toHexString(caps.OpenGL45 ? GL45C.glGetGraphicsResetStatus()
				: caps.GL_KHR_robustness ? KHRRobustness.glGetGraphicsResetStatus() : ARBRobustness.glGetGraphicsResetStatusARB()));
			details.setDetail("Reset notification strategy", () -> Integer.toHexString(GL11C.glGetInteger(GL45C.GL_RESET_NOTIFICATION_STRATEGY)));
		}
		if (caps.GL_NVX_gpu_memory_info) {
			details.setDetail("Available GPU memory (KiB)", () -> Integer.toString(GL11C.glGetInteger(NVXGPUMemoryInfo.GL_GPU_MEMORY_INFO_CURRENT_AVAILABLE_VIDMEM_NVX)));
		}
		addBufferDetails(buffer.vbo, details, caps);
	}

	private static void addBufferDetails(int vbo, CrashReportCategory details, GLCapabilities caps) {
		int previous = GL11C.glGetInteger(GL15C.GL_ARRAY_BUFFER_BINDING);
		details.setDetail("Bound array buffer", previous);
		boolean exists = GL15C.glIsBuffer(vbo);
		details.setDetail("Buffer exists", exists);
		if (!exists) {
			return;
		}
		try {
			GL15C.glBindBuffer(GL15C.GL_ARRAY_BUFFER, vbo);
			if (GL11C.glGetInteger(GL15C.GL_ARRAY_BUFFER_BINDING) != vbo) {
				details.setDetail("Buffer state query", "Could not bind requested VBO");
				return;
			}
			details.setDetail("Actual buffer size (bytes)", () -> bufferParameter(GL15C.GL_BUFFER_SIZE));
			details.setDetail("Driver mapped", () -> bufferParameter(GL15C.GL_BUFFER_MAPPED));
			details.setDetail("Driver buffer usage", () -> bufferParameter(GL15C.GL_BUFFER_USAGE));
			if (caps.OpenGL30) {
				details.setDetail("Driver access flags", () -> bufferParameter(GL30C.GL_BUFFER_ACCESS_FLAGS));
			}
			if (caps.OpenGL32) {
				details.setDetail("Driver map offset (bytes)", () -> Long.toString(GL32C.glGetBufferParameteri64(GL15C.GL_ARRAY_BUFFER, GL30C.GL_BUFFER_MAP_OFFSET)));
				details.setDetail("Driver map length (bytes)", () -> Long.toString(GL32C.glGetBufferParameteri64(GL15C.GL_ARRAY_BUFFER, GL30C.GL_BUFFER_MAP_LENGTH)));
			}
			if (caps.OpenGL44 || caps.GL_ARB_buffer_storage) {
				details.setDetail("Immutable storage", () -> bufferParameter(GL44C.GL_BUFFER_IMMUTABLE_STORAGE));
				details.setDetail("Buffer storage flags", () -> bufferParameter(GL44C.GL_BUFFER_STORAGE_FLAGS));
			}
		} finally {
			GL15C.glBindBuffer(GL15C.GL_ARRAY_BUFFER, previous);
		}
	}

	private static String bufferParameter(int parameter) {
		return Integer.toString(GL15C.glGetBufferParameteri(GL15C.GL_ARRAY_BUFFER, parameter));
	}

	private static String readGlErrors() {
		StringBuilder errors = new StringBuilder();
		for (int i = 0; i < 16; i++) {
			int error = GL11C.glGetError();
			if (error == GL11C.GL_NO_ERROR) {
				return errors.isEmpty() ? "none" : errors.toString();
			}
			if (!errors.isEmpty()) {
				errors.append(", ");
			}
			errors.append("0x").append(Integer.toHexString(error));
		}
		return errors.append(" (limit reached)").toString();
	}
}
