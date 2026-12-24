package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration;

import com.mojang.blaze3d.platform.GlConst;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import fun.qu_an.minecraft.asyncparticles.client.core.backend.Backend;
import fun.qu_an.minecraft.asyncparticles.client.core.backend.Backends;
import org.apache.commons.io.IOUtils;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30C;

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
		} catch (ShaderException e) {
			LogUtils.getLogger().warn("GPU particle shader unavailable for this session.", e);
			onError.accept(e);
			return null;
		}
	}

	public static final class ShaderException extends IllegalStateException {
		public ShaderException(String message) {
			super(message);
		}
	}

	private static String readSource(String resource) {
		try (InputStream is = ShaderCompiler.class.getResourceAsStream(resource)) {
			return IOUtils.toString(Objects.requireNonNull(is), StandardCharsets.UTF_8);
		} catch (Exception e) {
			throw new IllegalStateException("Failed to load shader '" + resource + "'", e);
		}
	}

	public static int createParticleProgram(String resource, VertexFormat inputFormat) {
		return createShaderProgram(GL20C.GL_VERTEX_SHADER, resource,
			new String[]{
				Backends.backend == Backend.OPENGL_ON_ES ? "#define ASYNCPARTICLES_GL_ON_ES" : null,
				inputFormat.getElementAttributeNames().contains("ImmPtl_BBCenter") ? "#define IMM_PTL_CLIPPING 1" : null
			},
			id -> {
				int index = 0;
				for (String name : inputFormat.getElementAttributeNames()) {
					GL20C.glBindAttribLocation(id, index++, name);
				}
				Backends.glTf.glTransformFeedbackVaryings(id, new String[]{
					"Position_0", "UV0_0", "Color_0", "UV2_0",
					"Position_1", "UV0_1", "Color_1", "UV2_1",
					"Position_2", "UV0_2", "Color_2", "UV2_2",
					"Position_3", "UV0_3", "Color_3", "UV2_3"
				}, GL30C.GL_INTERLEAVED_ATTRIBS);
			});
	}

	public static int createShaderProgram(int type, String resource, String[] defines, IntConsumer beforeLink) {
		String source = readSource(resource);
		StringBuilder header = new StringBuilder();
		for (String define : defines) {
			if (define != null) {
				header.append(define).append('\n');
			}
		}
		int bodyStart = source.indexOf('\n') + 1;
		source = source.substring(0, bodyStart) + header + source.substring(bodyStart);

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
		} catch (Throwable exception) {
			if (programId != 0) {
				GL20C.glDeleteProgram(programId);
			}
			throw exception;
		} finally {
			GL20C.glDeleteShader(shaderId);
		}
	}
}
