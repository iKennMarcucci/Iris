package net.irisshaders.iris.dlss;

import com.mojang.renderpearl.backend.vulkan.VulkanFeatureSets;
import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import com.mojang.renderpearl.backend.vulkan.init.VulkanFeature;
import net.irisshaders.iris.mixin.VulkanDeviceAccessor;
import net.irisshaders.iris.platform.IrisPlatformHelpers;
import net.irisshaders.iris.vulkan.VulkanCommandBridge;
import org.lwjgl.vulkan.VK;
import org.lwjgl.vulkan.VkDevice;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

/**
 * Rekteado: NVIDIA DLSS Super Resolution through the rekteado_dlss bridge (NVIDIA RTX GPUs only).
 * <p>
 * The bridge and NVIDIA's nvngx_dlss.dll are not part of Iris (they're under NVIDIA's license); they live in
 * {@code <game dir>/rekteado-dlss/}. Without them, or on other GPUs, everything here stays off.
 */
public final class Dlss {
	/** Device extensions and features NGX asks for (rk_required_extensions); push descriptors are already enabled by the game. */
	public static final FeatureSet FEATURES = new FeatureSet("Rekteado DLSS",
		Set.of("VK_NVX_binary_import", "VK_NVX_image_view_handle"),
		Set.of(new VulkanFeature(VulkanFeatureSets.VK12_FEATURES_STRUCT, "bufferDeviceAddress")));

	public static final int QUALITY_PERFORMANCE = 0;
	public static final int QUALITY_BALANCED = 1;
	public static final int QUALITY_QUALITY = 2;
	public static final int QUALITY_ULTRA_PERFORMANCE = 3;
	public static final int QUALITY_DLAA = 5;

	private static boolean attempted;
	private static boolean available;
	private static Linker linker;
	private static SymbolLookup lookup;
	private static MethodHandle lastError;
	private static MethodHandle optimalSettings;
	private static MethodHandle createFeature;
	private static MethodHandle evaluate;
	private static MethodHandle releaseFeature;

	// NVSDK_NGX_DLSS_Feature_Flags
	private static final int FLAG_IS_HDR = 1, FLAG_MV_LOW_RES = 1 << 1, FLAG_DEPTH_INVERTED = 1 << 3, FLAG_AUTO_EXPOSURE = 1 << 6;

	// Per-frame state (render thread only)
	private static long frameIndex;
	private static float jitterX, jitterY;  // in render pixels
	private static final org.joml.Vector2f JITTER_NDC = new org.joml.Vector2f();
	private static int featureKey;  // render/out size + quality the current feature was made for (0 = none)
	private static boolean resetNext = true;
	private static long lastFrameNanos;

	// Output image the final pass reads (window size)
	private static com.mojang.renderpearl.api.textures.GpuTexture output;
	private static com.mojang.renderpearl.api.textures.GpuTextureView outputView;

	// Test switches: files in rekteado-dlss/ that flip a convention, re-read every second so they can change in game.
	private static boolean flipJitterX, flipJitterY, flipMotionX, flipMotionY;
	private static long lastFlagCheck;

	private Dlss() {
	}

	/** Shader option DLSS_MODE (1 DLAA, 2 Quality, 3 Balanced, 4 Performance) to the NGX quality value. */
	public static int qualityForMode(int mode) {
		return switch (mode) {
			case 1 -> QUALITY_DLAA;
			case 3 -> QUALITY_BALANCED;
			case 4 -> QUALITY_PERFORMANCE;
			default -> QUALITY_QUALITY;
		};
	}

	/** Sub-pixel camera offset for this frame, as an NDC shift for gl_Position (uniform lfx_jitter). */
	public static org.joml.Vector2f jitterNdc() {
		return JITTER_NDC;
	}

	private static float halton(int index, int base) {
		float result = 0.0f, f = 1.0f;
		while (index > 0) {
			f /= base;
			result += f * (index % base);
			index /= base;
		}
		return result;
	}

	private static void readFlags() {
		long now = System.nanoTime();
		if (now - lastFlagCheck < 1_000_000_000L) {
			return;
		}
		lastFlagCheck = now;
		Path dir = directory();
		boolean jx = Files.exists(dir.resolve("flip-jitter-x")), jy = Files.exists(dir.resolve("flip-jitter-y"));
		boolean mx = Files.exists(dir.resolve("flip-motion-x")), my = Files.exists(dir.resolve("flip-motion-y"));
		if (jx != flipJitterX || jy != flipJitterY || mx != flipMotionX || my != flipMotionY) {
			flipJitterX = jx;
			flipJitterY = jy;
			flipMotionX = mx;
			flipMotionY = my;
			resetNext = true;
			log("conventions: flip jitter x=" + jx + " y=" + jy + ", flip motion x=" + mx + " y=" + my);
		}
	}

	/** Picks this frame's jitter. Call before anything in the world is drawn. */
	public static void beginFrame(int renderWidth, int renderHeight, int outWidth, int outHeight) {
		readFlags();
		frameIndex++;
		float ratio = (float) outWidth / Math.max(1, renderWidth);
		int phases = Math.max(8, (int) Math.ceil(8.0f * ratio * ratio));
		int index = (int) (frameIndex % phases) + 1;
		jitterX = halton(index, 2) - 0.5f;
		jitterY = halton(index, 3) - 0.5f;
		// gl_Position.xy += lfx_jitter * w moves the image by lfx_jitter * size / 2 pixels.
		JITTER_NDC.set(2.0f * jitterX / renderWidth * (flipJitterX ? -1 : 1), 2.0f * jitterY / renderHeight * (flipJitterY ? -1 : 1));
	}

	public static void requestReset() {
		resetNext = true;
	}

	/** The full-size image the final pass samples as lfx_dlssOutput, (re)created for the window size. */
	public static com.mojang.renderpearl.api.textures.GpuTextureView outputView(int outWidth, int outHeight) {
		if (output == null || output.getWidth(0) != outWidth || output.getHeight(0) != outHeight) {
			closeOutput();
			output = com.mojang.blaze3d.systems.RenderSystem.getDevice().createTexture("Rekteado DLSS output",
				com.mojang.renderpearl.api.textures.GpuTexture.USAGE_TEXTURE_BINDING | net.irisshaders.iris.targets.RenderTarget.USAGE_STORAGE
					| com.mojang.renderpearl.api.textures.GpuTexture.USAGE_COPY_SRC | com.mojang.renderpearl.api.textures.GpuTexture.USAGE_COPY_DST,
				com.mojang.renderpearl.api.GpuFormat.RGBA16_FLOAT, outWidth, outHeight, 1, 1);
			outputView = com.mojang.blaze3d.systems.RenderSystem.getDevice().createTextureView(output, 0, 1);
			resetNext = true;
		}
		return outputView;
	}

	private static void closeOutput() {
		if (outputView != null) {
			outputView.close();
			outputView = null;
		}
		if (output != null) {
			output.close();
			output = null;
		}
	}

	/** Releases the DLSS feature and output image (pipeline torn down, e.g. shader reload). */
	public static void releaseResources() {
		if (!available) {
			return;
		}
		if (featureKey != 0) {
			releaseResourcesKeepOutput();
		}
		closeOutput();
		resetNext = true;
	}

	private static void packImage(MemorySegment out, long offset, com.mojang.renderpearl.api.textures.GpuTextureView view) {
		var texture = (com.mojang.renderpearl.backend.vulkan.VulkanGpuTexture) view.texture();
		var format = texture.getFormat();
		out.set(ValueLayout.JAVA_LONG, offset, texture.vkImage());
		out.set(ValueLayout.JAVA_LONG, offset + 8, ((com.mojang.renderpearl.backend.vulkan.VulkanGpuTextureView) view).vkImageView());
		out.set(ValueLayout.JAVA_LONG, offset + 16, com.mojang.renderpearl.backend.vulkan.VulkanConst.toVk(format));
		long aspect = com.mojang.renderpearl.backend.vulkan.VulkanConst.formatAspectMask(format);
		out.set(ValueLayout.JAVA_LONG, offset + 24, (aspect & 2) != 0 ? 2 : aspect);  // depth buffers: depth aspect only
		out.set(ValueLayout.JAVA_LONG, offset + 32, view.getWidth(0));
		out.set(ValueLayout.JAVA_LONG, offset + 40, view.getHeight(0));
	}

	/**
	 * Records DLSS into the current command buffer: color, depth and motion vectors at render size in, the window-size image
	 * out. Returns false (and logs once) when it can't run, so the caller can fall back.
	 */
	public static boolean evaluate(com.mojang.renderpearl.api.textures.GpuTextureView color, com.mojang.renderpearl.api.textures.GpuTextureView depth,
		com.mojang.renderpearl.api.textures.GpuTextureView motion, int renderWidth, int renderHeight, int outWidth, int outHeight, int quality) {
		if (!available) {
			return false;
		}
		try (Arena arena = Arena.ofConfined()) {
			var commandBuffer = VulkanCommandBridge.commandBuffer();
			var outputImage = outputView(outWidth, outHeight);

			int key = java.util.Objects.hash(renderWidth, renderHeight, outWidth, outHeight, quality) | 1;
			if (key != featureKey) {
				if (featureKey != 0) {
					releaseResourcesKeepOutput();
				}
				int flags = FLAG_IS_HDR | FLAG_MV_LOW_RES | FLAG_DEPTH_INVERTED | FLAG_AUTO_EXPOSURE;
				int result = (int) createFeature.invokeExact(MemorySegment.ofAddress(VulkanCommandBridge.getDevice().vkDevice().address()),
					MemorySegment.ofAddress(commandBuffer.address()), renderWidth, renderHeight, outWidth, outHeight, quality, flags);
				if (result != 0) {
					log("could not create the DLSS feature: " + error() + "; DLSS off");
					available = false;
					return false;
				}
				featureKey = key;
				resetNext = true;
				log("DLSS feature created: " + renderWidth + "x" + renderHeight + " -> " + outWidth + "x" + outHeight + " (quality " + quality + ")");
			}

			MemorySegment images = arena.allocate(4 * 48L, 8);
			packImage(images, 0, color);
			packImage(images, 48, depth);
			packImage(images, 96, motion);
			packImage(images, 144, outputImage);

			long now = System.nanoTime();
			float frameMs = lastFrameNanos == 0 ? 16.0f : (now - lastFrameNanos) / 1_000_000.0f;
			lastFrameNanos = now;

			// Motion vectors arrive in UV (current -> previous); DLSS wants render pixels.
			float mvScaleX = renderWidth * (flipMotionX ? -1 : 1), mvScaleY = renderHeight * (flipMotionY ? -1 : 1);
			float jx = flipJitterX ? -jitterX : jitterX, jy = flipJitterY ? -jitterY : jitterY;

			// Make the composite passes' writes visible to DLSS's compute work, and DLSS's writes to the final pass.
			net.irisshaders.iris.Iris.getRenderBackend().sync(org.lwjgl.vulkan.KHRSynchronization2.VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT_KHR,
				org.lwjgl.vulkan.KHRSynchronization2.VK_ACCESS_2_SHADER_READ_BIT_KHR, org.lwjgl.vulkan.KHRSynchronization2.VK_ACCESS_2_SHADER_WRITE_BIT_KHR);

			int result = (int) evaluate.invokeExact(MemorySegment.ofAddress(commandBuffer.address()), images, images.asSlice(48),
				images.asSlice(96), images.asSlice(144), MemorySegment.NULL, jx, jy, mvScaleX, mvScaleY, resetNext ? 1 : 0,
				renderWidth, renderHeight, frameMs);
			resetNext = false;
			if (result != 0) {
				log("DLSS evaluate failed: " + error() + "; DLSS off");
				available = false;
				return false;
			}
			return true;
		} catch (Throwable t) {
			log("DLSS evaluate failed: " + t + "; DLSS off");
			available = false;
			return false;
		}
	}

	private static void releaseResourcesKeepOutput() {
		// One feature at a time in the bridge; resizes and mode changes are rare, so just wait for the GPU.
		org.lwjgl.vulkan.VK10.vkDeviceWaitIdle(VulkanCommandBridge.getDevice().vkDevice());
		try {
			releaseFeature.invokeExact();
		} catch (Throwable ignored) {
		}
		featureKey = 0;
	}

	public static boolean isAvailable() {
		return available;
	}

	private static void log(String message) {
		// Lunar keeps stdout from the render thread, which is where this runs.
		System.out.println("[Rekteado-DLSS] " + message);
	}

	private static Path directory() {
		return IrisPlatformHelpers.getInstance().getGameDir().resolve("rekteado-dlss");
	}

	/** Loads the bridge and starts NGX once. Call on the render thread after the Vulkan device exists. */
	public static synchronized void tryInit() {
		if (attempted) {
			return;
		}
		attempted = true;

		try {
			Path dir = directory();
			Path bridge = dir.resolve("rekteado_dlss.dll");
			if (!Files.exists(bridge) || !Files.exists(dir.resolve("nvngx_dlss.dll"))) {
				log("not installed (" + dir + " needs rekteado_dlss.dll and nvngx_dlss.dll); DLSS off");
				return;
			}

			var device = VulkanCommandBridge.getDevice();
			if (!((VulkanDeviceAccessor) device).iris$getEnabledFeatures().contains(FEATURES)) {
				log("the GPU or driver doesn't offer the Vulkan extensions DLSS needs (NVIDIA RTX only); DLSS off");
				return;
			}

			System.load(bridge.toAbsolutePath().toString());
			linker = Linker.nativeLinker();
			lookup = SymbolLookup.loaderLookup();
			lastError = handle("rk_last_error", FunctionDescriptor.of(ValueLayout.ADDRESS));
			optimalSettings = handle("rk_optimal_settings", FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT,
				ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
			createFeature = handle("rk_create_feature", FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS,
				ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT));
			evaluate = handle("rk_evaluate", FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS,
				ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_FLOAT, ValueLayout.JAVA_FLOAT,
				ValueLayout.JAVA_FLOAT, ValueLayout.JAVA_FLOAT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_FLOAT));
			releaseFeature = handle("rk_release_feature", FunctionDescriptor.ofVoid());
			MethodHandle init = handle("rk_init", FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS,
				ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));

			VkDevice vkDevice = device.vkDevice();
			var physical = vkDevice.getPhysicalDevice();
			var instance = physical.getInstance();
			long gipa = VK.getFunctionProvider().getFunctionAddress("vkGetInstanceProcAddr");
			long gdpa = 0L;  // NGX looks it up through vkGetInstanceProcAddr

			Path dataDir = dir.resolve("logs");
			Files.createDirectories(dataDir);

			int result;
			try (Arena arena = Arena.ofConfined()) {
				result = (int) init.invokeExact(MemorySegment.ofAddress(instance.address()), MemorySegment.ofAddress(physical.address()),
					MemorySegment.ofAddress(vkDevice.address()), MemorySegment.ofAddress(gipa), MemorySegment.ofAddress(gdpa),
					wide(arena, dataDir.toAbsolutePath().toString()), wide(arena, dir.toAbsolutePath().toString()));
			}

			if (result != 0) {
				log("NGX init returned " + result + ": " + error() + "; DLSS off");
				return;
			}

			available = true;
			log("ready on " + physical.address() + " (NGX started, DLSS Super Resolution available)");
		} catch (Throwable t) {
			log("failed to start: " + t + "; DLSS off");
			available = false;
		}
	}

	/** Render size DLSS wants for a window size and quality mode, or null when unavailable. */
	public static int[] optimalRenderSize(int outWidth, int outHeight, int quality) {
		if (!available) {
			return null;
		}
		try (Arena arena = Arena.ofConfined()) {
			MemorySegment w = arena.allocate(ValueLayout.JAVA_INT), h = arena.allocate(ValueLayout.JAVA_INT);
			int result = (int) optimalSettings.invokeExact(outWidth, outHeight, quality, w, h);
			if (result != 0) {
				log("optimal settings failed: " + error());
				return null;
			}
			return new int[]{w.get(ValueLayout.JAVA_INT, 0), h.get(ValueLayout.JAVA_INT, 0)};
		} catch (Throwable t) {
			log("optimal settings failed: " + t);
			return null;
		}
	}

	public static void logModes(int outWidth, int outHeight) {
		int[][] modes = {{QUALITY_QUALITY, 0}, {QUALITY_BALANCED, 0}, {QUALITY_PERFORMANCE, 0}, {QUALITY_ULTRA_PERFORMANCE, 0}, {QUALITY_DLAA, 0}};
		String[] names = {"Quality", "Balanced", "Performance", "Ultra Performance", "DLAA"};
		StringBuilder line = new StringBuilder("render sizes for " + outWidth + "x" + outHeight + ":");
		for (int i = 0; i < modes.length; i++) {
			int[] size = optimalRenderSize(outWidth, outHeight, modes[i][0]);
			line.append(' ').append(names[i]).append('=').append(size == null ? "n/a" : size[0] + "x" + size[1]);
		}
		log(line.toString());
	}

	private static MethodHandle handle(String name, FunctionDescriptor descriptor) {
		return linker.downcallHandle(lookup.find(name).orElseThrow(() -> new IllegalStateException("missing " + name)), descriptor);
	}

	private static String error() {
		try {
			return ((MemorySegment) lastError.invokeExact()).reinterpret(1024).getString(0);
		} catch (Throwable t) {
			return "?";
		}
	}

	/** NUL-terminated UTF-16 string, which is what wchar_t* is on Windows. */
	private static MemorySegment wide(Arena arena, String value) {
		byte[] bytes = (value + "\0").getBytes(StandardCharsets.UTF_16LE);
		MemorySegment segment = arena.allocate(bytes.length, 2);
		segment.copyFrom(MemorySegment.ofArray(bytes));
		return segment;
	}
}
