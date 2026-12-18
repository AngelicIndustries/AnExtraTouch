package industries.angelic.anextratouch.handlers.client.effects.water;

import java.io.IOException;
import java.io.InputStream;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;

import org.apache.commons.io.IOUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL42;
import org.lwjgl.opengl.GL43;

/** Owns a private compute program, a double-buffered wave field and the water sampler. */
final class WakeCompute {

    private static final int STORAGE = GL43.GL_SHADER_STORAGE_BUFFER;
    private final int side;
    private int program, buffer, grid, shift, physics;
    int texture;

    WakeCompute(int side, int inputFloats) {
        this.side = side;
        int previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int previousBuffer = GL11.glGetInteger(GL43.GL_SHADER_STORAGE_BUFFER_BINDING);
        try {
            compile();
            buffer = GL15.glGenBuffers();
            GL15.glBindBuffer(STORAGE, buffer);
            long bytes = inputFloats * 4L + 2L * side * side * 16;
            GL15.glBufferData(STORAGE, bytes, GL15.GL_DYNAMIC_DRAW);
            if (GL15.glGetBufferParameteri(STORAGE, GL15.GL_BUFFER_SIZE) != bytes) {
                throw new IllegalStateException("Could not allocate wake storage");
            }
            texture = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
            GL42.glTexStorage2D(GL11.GL_TEXTURE_2D, 1, GL30.GL_RGBA16F, side, side);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        } catch (RuntimeException | LinkageError failure) {
            close();
            throw failure;
        } finally {
            GL15.glBindBuffer(STORAGE, previousBuffer);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture);
        }
    }

    private void compile() {
        int shader = GL20.glCreateShader(GL43.GL_COMPUTE_SHADER);
        try (
            InputStream stream = WakeCompute.class.getResourceAsStream("/assets/anextratouch/shaders/wake_step.glsl")) {
            if (stream == null) throw new IOException("Missing wake compute shader");
            GL20.glShaderSource(shader, IOUtils.toString(stream, StandardCharsets.US_ASCII));
            GL20.glCompileShader(shader);
            if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == 0) {
                throw new IllegalStateException(GL20.glGetShaderInfoLog(shader, 4096));
            }
            program = GL20.glCreateProgram();
            GL20.glAttachShader(program, shader);
            GL20.glLinkProgram(program);
            if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == 0) {
                throw new IllegalStateException(GL20.glGetProgramInfoLog(program, 4096));
            }
            grid = GL20.glGetUniformLocation(program, "grid");
            shift = GL20.glGetUniformLocation(program, "shift");
            physics = GL20.glGetUniformLocation(program, "physics");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } finally {
            GL20.glDeleteShader(shader);
        }
    }

    void dispatch(FloatBuffer inputs, int density, int pulses, int dx, int dz) {
        int previousProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int previousBuffer = GL11.glGetInteger(GL43.GL_SHADER_STORAGE_BUFFER_BINDING);
        int indexed = GL30.glGetInteger(GL43.GL_SHADER_STORAGE_BUFFER_BINDING, 0);
        long start = indexed == 0 ? 0 : GL30.glGetInteger(GL43.GL_SHADER_STORAGE_BUFFER_START, 0);
        long length = indexed == 0 ? 0 : GL30.glGetInteger(GL43.GL_SHADER_STORAGE_BUFFER_SIZE, 0);
        // Angelica maps the 32-bit indexed queries on both LWJGL versions. Avoid
        // touching an unusually large range if those queries could have saturated.
        if (start == Integer.MAX_VALUE || length == Integer.MAX_VALUE) {
            throw new IllegalStateException("Cannot preserve shader pack buffer range");
        }
        int image = GL30.glGetInteger(GL42.GL_IMAGE_BINDING_NAME, 0);
        int level = GL30.glGetInteger(GL42.GL_IMAGE_BINDING_LEVEL, 0);
        boolean layered = GL30.glGetInteger(GL42.GL_IMAGE_BINDING_LAYERED, 0) != 0;
        int layer = GL30.glGetInteger(GL42.GL_IMAGE_BINDING_LAYER, 0);
        int access = GL30.glGetInteger(GL42.GL_IMAGE_BINDING_ACCESS, 0);
        int format = GL30.glGetInteger(GL42.GL_IMAGE_BINDING_FORMAT, 0);
        try {
            GL30.glBindBufferBase(STORAGE, 0, buffer);
            GL15.glBufferSubData(STORAGE, 0, inputs);
            GL42.glBindImageTexture(0, texture, 0, false, 0, GL15.GL_WRITE_ONLY, GL30.GL_RGBA16F);
            GL20.glUseProgram(program);
            float c = WakeField.WAVE_SPEED * WakeField.STEP * density;
            GL20.glUniform4f(physics, c * c, WakeField.VELOCITY_KEEP, WakeField.HEIGHT_DECAY, WakeField.STEP_SCALE);
            // Only the first pass scrolls and applies impulses. The second publishes the tick pair.
            GL20.glUniform2i(shift, dx, dz);
            GL20.glUniform4i(grid, side, density, pulses, 0);
            GL43.glDispatchCompute(side / 8, side / 8, 1);
            GL42.glMemoryBarrier(GL43.GL_SHADER_STORAGE_BARRIER_BIT);
            GL20.glUniform2i(shift, 0, 0);
            GL20.glUniform4i(grid, side, density, 0, 1);
            GL43.glDispatchCompute(side / 8, side / 8, 1);
            GL42.glMemoryBarrier(
                GL43.GL_SHADER_STORAGE_BARRIER_BIT | GL42.GL_TEXTURE_FETCH_BARRIER_BIT
                    | GL42.GL_SHADER_IMAGE_ACCESS_BARRIER_BIT
                    | GL42.GL_BUFFER_UPDATE_BARRIER_BIT);
        } finally {
            GL20.glUseProgram(previousProgram);
            GL42.glBindImageTexture(0, image, level, layered, layer, access, format);
            if (length > 0) GL30.glBindBufferRange(STORAGE, 0, indexed, start, length);
            else GL30.glBindBufferBase(STORAGE, 0, indexed);
            GL15.glBindBuffer(STORAGE, previousBuffer);
        }
    }

    void close() {
        if (program != 0) GL20.glDeleteProgram(program);
        if (texture != 0) GL11.glDeleteTextures(texture);
        if (buffer != 0) GL15.glDeleteBuffers(buffer);
    }
}
