package net.irisshaders.iris.vulkan;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Diagnostic sampling profiler for the render thread: takes its stack every few milliseconds for a fixed time and prints
 * the methods that were on the stack most often (inclusive) and at the top (self). Started by {@link VulkanFrameStats}
 * when frames look CPU-bound with many draws, or when a {@code .iris-cache/profile-now} file exists. Diagnostic only.
 */
public final class RenderThreadSampler {
	private static final long INTERVAL_MILLIS = 2;
	private static volatile boolean running;

	private RenderThreadSampler() {
	}

	public static boolean isRunning() {
		return running;
	}

	public static void start(Thread target, int seconds, String reason) {
		if (running) {
			return;
		}
		running = true;
		System.out.println("[Iris-profile] started (" + reason + "), sampling " + target.getName() + " for " + seconds + "s");
		Thread sampler = new Thread(() -> {
			try {
				sample(target, seconds, reason);
			} catch (Throwable failure) {
				pending = "[Iris-profile] sampler failed: " + failure;
				running = false;
			}
		}, "Iris render thread sampler");
		sampler.setDaemon(true);
		sampler.start();
	}

	// Some launchers (Lunar) only keep stdout written from certain threads, so the report is handed to the render thread.
	private static volatile String pending;

	/**
	 * Prints a finished report from the calling (render) thread, one line at a time.
	 */
	public static void flushPending() {
		String report = pending;
		if (report != null) {
			pending = null;
			report.lines().forEach(System.out::println);
		}
	}

	private static void sample(Thread target, int seconds, String reason) {
		Map<String, Integer> inclusive = new HashMap<>();
		Map<String, Integer> self = new HashMap<>();
		Map<String, Integer> packages = new HashMap<>();
		int samples = 0;
		long end = System.nanoTime() + seconds * 1_000_000_000L;
		try {
			while (System.nanoTime() < end && target.isAlive()) {
				StackTraceElement[] stack = target.getStackTrace();
				if (stack.length > 0) {
					samples++;
					self.merge(frame(stack[0]), 1, Integer::sum);
					Set<String> seen = new HashSet<>();
					Set<String> seenPackages = new HashSet<>();
					for (StackTraceElement element : stack) {
						String name = frame(element);
						if (seen.add(name)) {
							inclusive.merge(name, 1, Integer::sum);
						}
						String owner = owner(element.getClassName());
						if (seenPackages.add(owner)) {
							packages.merge(owner, 1, Integer::sum);
						}
					}
				}
				Thread.sleep(INTERVAL_MILLIS);
			}
		} catch (InterruptedException ignored) {
			Thread.currentThread().interrupt();
		}

		int total = Math.max(samples, 1);
		StringBuilder out = new StringBuilder();
		out.append("[Iris-profile] ").append(reason).append(": ").append(samples).append(" samples of ").append(target.getName())
			.append(" over ").append(seconds).append("s\n");
		out.append("[Iris-profile] -- by owner (inclusive) --\n").append(top(packages, total, 12));
		out.append("[Iris-profile] -- inclusive --\n").append(top(inclusive, total, 45));
		out.append("[Iris-profile] -- self --\n").append(top(self, total, 25));
		try {
			var dir = net.irisshaders.iris.platform.IrisPlatformHelpers.getInstance().getGameDir().resolve(".iris-cache");
			java.nio.file.Files.createDirectories(dir);
			var file = dir.resolve("profile-" + java.time.LocalTime.now().toString().replace(':', '-').substring(0, 8) + ".txt");
			java.nio.file.Files.writeString(file, out);
			out.append("[Iris-profile] saved to ").append(file).append('\n');
		} catch (java.io.IOException | RuntimeException failure) {
			out.append("[Iris-profile] could not save report: ").append(failure).append('\n');
		}
		pending = out.toString();
		running = false;
	}

	private static String frame(StackTraceElement element) {
		return element.getClassName() + "." + element.getMethodName();
	}

	private static String owner(String className) {
		if (className.startsWith("net.irisshaders.")) return "iris";
		if (className.startsWith("net.caffeinemc.")) return "sodium";
		if (className.startsWith("com.moonsworth.")) return "lunar";
		if (className.startsWith("com.mojang.renderpearl.")) return "minecraft-renderpearl";
		if (className.startsWith("com.mojang.blaze3d.")) return "minecraft-blaze3d";
		if (className.startsWith("net.minecraft.")) return "minecraft";
		if (className.startsWith("org.lwjgl.")) return "lwjgl";
		if (className.startsWith("java.") || className.startsWith("jdk.") || className.startsWith("sun.")) return "jdk";
		int dot = className.indexOf('.', className.indexOf('.') + 1);
		return dot > 0 ? className.substring(0, dot) : className;
	}

	private static String top(Map<String, Integer> counts, int total, int limit) {
		return counts.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(limit)
			.map(entry -> String.format("[Iris-profile] %5.1f%%  %s%n", entry.getValue() * 100.0 / total, entry.getKey()))
			.collect(Collectors.joining());
	}
}
