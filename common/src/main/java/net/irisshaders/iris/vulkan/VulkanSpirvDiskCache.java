package net.irisshaders.iris.vulkan;

import com.google.common.hash.HashCode;
import com.google.common.hash.Hashing;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.pipeline.transform.PatchShaderType;
import net.irisshaders.iris.platform.IrisPlatformHelpers;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Keeps compiled SPIR-V on disk, keyed by stage and source hash, so a pack does not have to go through shaderc again on
 * every launch. Entries live under a folder named after the Iris version and compiler settings, so a different build
 * never reads binaries it did not produce. Any I/O problem just falls back to compiling.
 */
public final class VulkanSpirvDiskCache {
	// Bump when the shaderc options in VulkanShaderCompiler change.
	private static final int FORMAT = 1;
	private static final int SPIRV_MAGIC = 0x07230203;

	private static final AtomicLong hits = new AtomicLong();
	private static final AtomicLong misses = new AtomicLong();
	private static final AtomicLong compileNanos = new AtomicLong();
	private static volatile Path directory;

	private VulkanSpirvDiskCache() {
	}

	private static Path directory() {
		Path dir = directory;
		if (dir == null) {
			boolean debug = Iris.getIrisConfig().areDebugOptionsEnabled();
			String variant = Hashing.sha256().hashString(Iris.getVersion() + "|" + FORMAT + "|debug=" + debug, StandardCharsets.UTF_8)
				.toString().substring(0, 16);
			dir = IrisPlatformHelpers.getInstance().getGameDir().resolve(".iris-cache").resolve("spirv-" + variant);
			directory = dir;
		}
		return dir;
	}

	private static Path file(PatchShaderType stage, HashCode source) {
		return directory().resolve(stage.name().toLowerCase() + "-" + source + ".spv");
	}

	/**
	 * @return a buffer allocated with {@link MemoryUtil#memAlloc}, owned by the caller, or null when not cached
	 */
	public static @Nullable ByteBuffer load(PatchShaderType stage, HashCode source) {
		try {
			Path path = file(stage, source);
			if (!Files.isRegularFile(path)) {
				misses.incrementAndGet();
				return null;
			}
			byte[] bytes = Files.readAllBytes(path);
			if (bytes.length < 20 || bytes.length % 4 != 0 || ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt() != SPIRV_MAGIC) {
				Files.deleteIfExists(path);
				misses.incrementAndGet();
				return null;
			}
			hits.incrementAndGet();
			return MemoryUtil.memAlloc(bytes.length).put(bytes).flip();
		} catch (IOException | RuntimeException failure) {
			misses.incrementAndGet();
			return null;
		}
	}

	public static void store(PatchShaderType stage, HashCode source, ByteBuffer spirv) {
		try {
			Path path = file(stage, source);
			Files.createDirectories(path.getParent());
			byte[] bytes = new byte[spirv.remaining()];
			spirv.get(spirv.position(), bytes);
			Path temp = Files.createTempFile(path.getParent(), "spv", ".tmp");
			Files.write(temp, bytes);
			Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException | RuntimeException failure) {
			Iris.logger.warn("Could not write SPIR-V cache entry", failure);
		}
	}

	public static void recordCompile(long nanos) {
		compileNanos.addAndGet(nanos);
	}

	/**
	 * Returns and resets the counters, for the pipeline creation timing line.
	 */
	public static String takeSummary() {
		long hit = hits.getAndSet(0);
		long miss = misses.getAndSet(0);
		long compile = compileNanos.getAndSet(0);
		return "spirv disk cache hits=" + hit + " misses=" + miss + " shaderc=" + compile / 1_000_000 + "ms (summed over threads)";
	}
}
