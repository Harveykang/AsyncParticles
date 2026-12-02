package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl;

import com.mojang.renderpearl.backend.opengl.GlConst;
import com.mojang.logging.LogUtils;
import fun.qu_an.minecraft.asyncparticles.client.core.backend.Backend;
import fun.qu_an.minecraft.asyncparticles.client.core.backend.Backends;
import org.apache.commons.io.IOUtils;
import org.lwjgl.opengl.GL20C;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

public class ShaderCompiler {
	public static <T> T tryLink(Supplier<T> factory, Consumer<Throwable> onError) {
		try {
			return factory.get();
		} catch (LinkException e) {
			LogUtils.getLogger().warn("GPU particle shader unavailable for this session.", e);
			onError.accept(e);
			return null;
		}
	}

	private static final class LinkException extends IllegalStateException {
		LinkException(String resource, String log) {
			super("Failed to link " + resource + ": " + log);
		}
	}

	public static int createShaderProgram(int type, String resource) {
		return createShaderProgram(type, resource, _ -> {
		});
	}

	public static int createShaderProgram(int type, String resource, IntConsumer beforeLink) {
		final int programId;
		String source;
		try (InputStream is = ShaderCompiler.class
			.getResourceAsStream(resource)) {
			source = IOUtils.toString(Objects.requireNonNull(is), StandardCharsets.UTF_8);
		} catch (Exception e) {
			throw new IllegalStateException("Failed to load shader '" + resource + "'", e);
		}

		if (type == GlConst.GL_VERTEX_SHADER && Backends.backend == Backend.OPENGL_ON_ES) {
			int bodyStart = source.indexOf('\n') + 1;
			source = source.substring(0, bodyStart) + "#define ASYNCPARTICLES_GL_ON_ES\n" + source.substring(bodyStart);
		}

		int shaderId = GL20C.glCreateShader(type);
		GL20C.glShaderSource(shaderId, source);
		GL20C.glCompileShader(shaderId);

		int compileStatus = GL20C.glGetShaderi(shaderId, GlConst.GL_COMPILE_STATUS);
		if (compileStatus == GlConst.GL_FALSE) {
			String log = GL20C.glGetShaderInfoLog(shaderId);
			GL20C.glDeleteShader(shaderId);
			throw new IllegalStateException("Compile error: " + log);
		}

		programId = GL20C.glCreateProgram();
		GL20C.glAttachShader(programId, shaderId);
		beforeLink.accept(programId);
		GL20C.glLinkProgram(programId);
		GL20C.glDeleteShader(shaderId);

		int linkStatus = GL20C.glGetProgrami(programId, GlConst.GL_LINK_STATUS);
		if (linkStatus == GlConst.GL_FALSE) {
			String log = GL20C.glGetProgramInfoLog(programId, 1024);
			GL20C.glDeleteProgram(programId);
			throw new LinkException(resource, log);
		}
		return programId;
	}
}
