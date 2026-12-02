package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl;

import com.mojang.blaze3d.platform.GlConst;
import com.mojang.logging.LogUtils;
import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.core.backend.Backend;
import fun.qu_an.minecraft.asyncparticles.client.core.backend.Backends;
import org.apache.commons.io.IOUtils;
import org.lwjgl.opengl.GL20C;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

public class ShaderCompiler {
	public static <T> T tryLink(Supplier<T> factory, Consumer<Throwable> onError) {
		try {
			return factory.get();
		} catch (ShaderException e) {
			LogUtils.getLogger().warn("GPU particle shader unavailable for this session.", e);
			onError.accept(e);
			return null;
		}
	}

	static final class ShaderException extends IllegalStateException {
		ShaderException(String message) {
			super(message);
		}
	}

	public static byte[] readSpirv(String resource) {
		try (InputStream is = ShaderCompiler.class.getResourceAsStream(resource)) {
			if (is == null) {
				throw new IllegalStateException("Compute shader not found: " + resource);
			}
			return is.readAllBytes();
		} catch (IOException e) {
			throw new UncheckedIOException("Failed to load SPIR-V: " + resource, e);
		}
	}

	public static int createShaderProgram(int type, String resource) {
		return createShaderProgram(type, resource, ignored -> {
		});
	}

	public static int createShaderProgram(int type, String resource, IntConsumer beforeLink) {
		String source;
		try (InputStream is = ShaderCompiler.class
			.getResourceAsStream(resource)) {
			source = IOUtils.toString(Objects.requireNonNull(is), StandardCharsets.UTF_8);
		} catch (Exception e) {
			throw new IllegalStateException("Failed to load shader '" + resource + "'", e);
		}

		String defines = "";
		if (type == GlConst.GL_VERTEX_SHADER && Backends.backend == Backend.OPENGL_ON_ES) {
			defines += "#define ASYNCPARTICLES_GL_ON_ES\n";
		}
		if (ImmPtlEarlyCompat.AVAILABLE) {
			defines += "#define IMM_PTL_CLIPPING 1\n";
		}
		int bodyStart = source.indexOf('\n') + 1;
		source = source.substring(0, bodyStart) + defines + source.substring(bodyStart);

		int shaderId = GL20C.glCreateShader(type);
		int programId = 0;
		try {
			GL20C.glShaderSource(shaderId, source);
			GL20C.glCompileShader(shaderId);

			int compileStatus = GL20C.glGetShaderi(shaderId, GlConst.GL_COMPILE_STATUS);
			if (compileStatus == GlConst.GL_FALSE) {
				String log = GL20C.glGetShaderInfoLog(shaderId);
				throw new ShaderException("Failed to compile " + resource + ": " + log);
			}

			programId = GL20C.glCreateProgram();
			GL20C.glAttachShader(programId, shaderId);
			beforeLink.accept(programId);
			GL20C.glLinkProgram(programId);

			int linkStatus = GL20C.glGetProgrami(programId, GlConst.GL_LINK_STATUS);
			if (linkStatus == GlConst.GL_FALSE) {
				String log = GL20C.glGetProgramInfoLog(programId);
				throw new ShaderException("Failed to link " + resource + ": " + log);
			}
			return programId;
		} catch (RuntimeException | Error exception) {
			if (programId != 0) {
				GL20C.glDeleteProgram(programId);
			}
			throw exception;
		} finally {
			GL20C.glDeleteShader(shaderId);
		}
	}
}
