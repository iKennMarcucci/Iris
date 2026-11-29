package net.irisshaders.iris.vulkan;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.minecraft.client.Minecraft;

import java.util.Comparator;
import java.util.stream.Collectors;

/**
 * Per-frame counters for the Vulkan backend, printed every few seconds so render pass breaks and barriers can be measured
 * in a running game. Only touched from the render thread.
 */
public final class VulkanFrameStats {
	private static final long REPORT_INTERVAL_NANOS = 5_000_000_000L;

	/**
	 * Off by default: the reports, the per-switch bookkeeping and the automatic render-thread profiler cost CPU every
	 * frame (and the profiler pauses the render thread while it samples). Launch with -Diris.rekteado.stats=true to use them.
	 */
	public static final boolean ENABLED = Boolean.getBoolean("iris.rekteado.stats");

	public static long barriers;
	public static long renderPassBegins;
	public static long attachmentSwitches;
	public static long worldDraws;
	private static final Object2IntMap<String> switches = new Object2IntOpenHashMap<>();

	private static long frames;
	private static long windowStart = System.nanoTime();

	private VulkanFrameStats() {
	}

	private static int slowWindows;
	private static boolean autoProfiled;

	// Profiles the render thread once per session when two windows in a row are busy and slow (the crowded-lobby case),
	// or whenever .iris-cache/profile-now exists (the file is removed when the profile starts).
	private static void maybeStartProfiler(int fps, double drawsPerFrame) {
		if (RenderThreadSampler.isRunning()) {
			return;
		}
		var flag = net.irisshaders.iris.platform.IrisPlatformHelpers.getInstance().getGameDir().resolve(".iris-cache").resolve("profile-now");
		try {
			if (java.nio.file.Files.deleteIfExists(flag)) {
				RenderThreadSampler.start(Thread.currentThread(), 20, "requested, fps=" + fps + " draws=" + Math.round(drawsPerFrame));
				return;
			}
		} catch (java.io.IOException ignored) {
		}
		boolean slow = fps > 20 && fps < 170 && drawsPerFrame > 180;
		slowWindows = slow ? slowWindows + 1 : 0;
		if (!autoProfiled && slowWindows >= 2) {
			autoProfiled = true;
			RenderThreadSampler.start(Thread.currentThread(), 20, "auto, fps=" + fps + " draws=" + Math.round(drawsPerFrame));
		}
	}

	public static void attachmentSwitch(String from, String to) {
		if (!ENABLED) {
			return;
		}
		attachmentSwitches++;
		switches.mergeInt(from + " -> " + to, 1, Integer::sum);
	}

	public static void endFrame() {
		if (!ENABLED) {
			return;
		}
		RenderThreadSampler.flushPending();
		frames++;
		long now = System.nanoTime();
		if (now - windowStart < REPORT_INTERVAL_NANOS) {
			return;
		}

		double perFrame = Math.max(frames, 1);
		String top = switches.object2IntEntrySet().stream()
			.sorted(Comparator.comparingInt(Object2IntMap.Entry<String>::getIntValue).reversed()).limit(8)
			.map(entry -> entry.getKey() + " x" + String.format("%.1f", entry.getIntValue() / perFrame))
			.collect(Collectors.joining(", "));
		System.out.printf("[Iris-stats] fps=%d frames=%d per-frame: barriers=%.1f renderPassBegins=%.1f attachmentSwitches=%.1f worldDraws=%.1f | top switches: %s%n",
			Minecraft.getInstance().getFps(), frames, barriers / perFrame, renderPassBegins / perFrame, attachmentSwitches / perFrame,
			worldDraws / perFrame, top);

		maybeStartProfiler(Minecraft.getInstance().getFps(), worldDraws / perFrame);

		frames = 0;
		barriers = 0;
		renderPassBegins = 0;
		attachmentSwitches = 0;
		worldDraws = 0;
		switches.clear();
		windowStart = now;
	}
}
