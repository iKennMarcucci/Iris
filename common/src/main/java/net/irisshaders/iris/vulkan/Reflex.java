package net.irisshaders.iris.vulkan;

import com.mojang.renderpearl.backend.vulkan.VulkanFeatureSets;
import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import com.mojang.renderpearl.backend.vulkan.init.VulkanFeature;
import com.mojang.renderpearl.backend.vulkan.init.VulkanPNextStruct;
import net.irisshaders.iris.mixin.VulkanDeviceAccessor;
import net.irisshaders.iris.platform.IrisPlatformHelpers;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.KHRPresentId;
import org.lwjgl.vulkan.NVLowLatency2;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkLatencySleepInfoNV;
import org.lwjgl.vulkan.VkLatencySleepModeInfoNV;
import org.lwjgl.vulkan.VkPhysicalDevicePresentIdFeaturesKHR;
import org.lwjgl.vulkan.VkPresentIdKHR;
import org.lwjgl.vulkan.VkPresentInfoKHR;
import org.lwjgl.vulkan.VkSemaphoreCreateInfo;
import org.lwjgl.vulkan.VkSemaphoreTypeCreateInfo;
import org.lwjgl.vulkan.VkSemaphoreWaitInfo;
import org.lwjgl.vulkan.VkSetLatencyMarkerInfoNV;
import org.lwjgl.vulkan.VkSwapchainCreateInfoKHR;
import org.lwjgl.vulkan.VkSwapchainLatencyCreateInfoNV;

import java.nio.file.Files;
import java.util.Set;

/**
 * Rekteado: NVIDIA Reflex low latency through VK_NV_low_latency2 (NVIDIA GPUs with a recent driver).
 * <p>
 * Each frame starts with the driver's latency sleep, which holds the game until the right moment so the frame samples the
 * newest mouse input and doesn't queue up behind the GPU. Markers tell the driver where simulation, rendering and
 * presentation happen. Turn it off by creating a file named {@code rekteado-reflex-off} in the game folder.
 */
public final class Reflex {
	public static final FeatureSet FEATURES = new FeatureSet("Rekteado Reflex",
		Set.of(NVLowLatency2.VK_NV_LOW_LATENCY_2_EXTENSION_NAME, KHRPresentId.VK_KHR_PRESENT_ID_EXTENSION_NAME),
		Set.of(new VulkanFeature(new VulkanPNextStruct(VkPhysicalDevicePresentIdFeaturesKHR.class), "presentId"),
			new VulkanFeature(VulkanFeatureSets.VK12_FEATURES_STRUCT, "timelineSemaphore")));

	private static Boolean enabled;
	private static com.mojang.renderpearl.backend.vulkan.VulkanDevice device;
	private static long swapchain;
	private static long semaphore;
	private static long semaphoreValue;
	private static long frameId;
	private static boolean loggedFailure;

	private Reflex() {
	}

	private static void log(String message) {
		System.out.println("[Rekteado-Reflex] " + message);
	}

	private static boolean enabled() {
		if (enabled == null) {
			boolean off = Files.exists(IrisPlatformHelpers.getInstance().getGameDir().resolve("rekteado-reflex-off"));
			boolean supported = device != null && ((VulkanDeviceAccessor) device).iris$getEnabledFeatures().contains(FEATURES);
			enabled = supported && !off;
			log(enabled ? "on (low latency mode + boost)" : off ? "off (rekteado-reflex-off exists)" : "not available on this GPU/driver");
		}
		return enabled;
	}

	private static void disable(String why, Throwable t) {
		enabled = false;
		if (!loggedFailure) {
			loggedFailure = true;
			log("turned off: " + why + (t == null ? "" : " (" + t + ")"));
		}
	}

	/** Adds the latency create info to a swapchain about to be created. */
	public static void chainSwapchainCreate(com.mojang.renderpearl.backend.vulkan.VulkanDevice owner, VkSwapchainCreateInfoKHR info, MemoryStack stack) {
		if (device == null) {
			device = owner;
		}
		if (!enabled()) {
			return;
		}
		var latency = VkSwapchainLatencyCreateInfoNV.calloc(stack).sType$Default().latencyModeEnable(true);
		latency.pNext(info.pNext());
		info.pNext(latency.address());
	}

	public static void onSwapchainCreated(long handle) {
		if (!enabled()) {
			return;
		}
		swapchain = handle;
		var vk = device.vkDevice();
		try (var stack = MemoryStack.stackPush()) {
			if (semaphore == 0) {
				var type = VkSemaphoreTypeCreateInfo.calloc(stack).sType$Default().semaphoreType(VK12.VK_SEMAPHORE_TYPE_TIMELINE).initialValue(0);
				var pointer = stack.mallocLong(1);
				int result = VK10.vkCreateSemaphore(vk, VkSemaphoreCreateInfo.calloc(stack).sType$Default().pNext(type), null, pointer);
				if (result != VK10.VK_SUCCESS) {
					disable("timeline semaphore " + result, null);
					return;
				}
				semaphore = pointer.get(0);
			}
			int result = NVLowLatency2.vkSetLatencySleepModeNV(vk, swapchain,
				VkLatencySleepModeInfoNV.calloc(stack).sType$Default().lowLatencyMode(true).lowLatencyBoost(true).minimumIntervalUs(0));
			if (result != VK10.VK_SUCCESS) {
				disable("vkSetLatencySleepModeNV " + result, null);
			}
		} catch (Throwable t) {
			disable("setup failed", t);
		}
	}

	public static void onSwapchainDestroyed(long handle) {
		if (handle == swapchain) {
			swapchain = 0;
		}
	}

	private static boolean ready() {
		return enabled != null && enabled && swapchain != 0 && semaphore != 0;
	}

	/** Start of a frame: wait for the driver's latency sleep, then mark the start of the simulation. */
	public static void beginFrame() {
		if (!ready()) {
			return;
		}
		var vk = device.vkDevice();
		try (var stack = MemoryStack.stackPush()) {
			frameId++;
			semaphoreValue++;
			NVLowLatency2.vkLatencySleepNV(vk, swapchain,
				VkLatencySleepInfoNV.calloc(stack).sType$Default().signalSemaphore(semaphore).value(semaphoreValue));
			// Never block for long: 100 ms is far more than any sleep Reflex asks for.
			VK12.vkWaitSemaphores(vk, VkSemaphoreWaitInfo.calloc(stack).sType$Default().semaphoreCount(1)
				.pSemaphores(stack.longs(semaphore)).pValues(stack.longs(semaphoreValue)), 100_000_000L);
			marker(stack, NVLowLatency2.VK_LATENCY_MARKER_SIMULATION_START_NV);
		} catch (Throwable t) {
			disable("sleep failed", t);
		}
	}

	public static void marker(int marker) {
		if (!ready()) {
			return;
		}
		try (var stack = MemoryStack.stackPush()) {
			marker(stack, marker);
		} catch (Throwable t) {
			disable("marker failed", t);
		}
	}

	private static void marker(MemoryStack stack, int marker) {
		NVLowLatency2.vkSetLatencyMarkerNV(device.vkDevice(), swapchain,
			VkSetLatencyMarkerInfoNV.calloc(stack).sType$Default().presentID(frameId).marker(marker));
	}

	/** Before vkQueuePresentKHR: tags the present with this frame's id and marks the end of rendering. */
	public static void beforePresent(VkPresentInfoKHR info, MemoryStack stack) {
		if (!ready() || frameId == 0) {
			return;
		}
		try {
			marker(stack, NVLowLatency2.VK_LATENCY_MARKER_RENDERSUBMIT_END_NV);
			marker(stack, NVLowLatency2.VK_LATENCY_MARKER_PRESENT_START_NV);
			var presentId = VkPresentIdKHR.calloc(stack).sType$Default().swapchainCount(1).pPresentIds(stack.longs(frameId));
			presentId.pNext(info.pNext());
			info.pNext(presentId.address());
		} catch (Throwable t) {
			disable("present tagging failed", t);
		}
	}

	public static void afterPresent() {
		marker(NVLowLatency2.VK_LATENCY_MARKER_PRESENT_END_NV);
	}
}
