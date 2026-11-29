package net.irisshaders.iris.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuSurface;
import net.irisshaders.iris.vulkan.Reflex;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkAllocationCallbacks;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkPresentInfoKHR;
import org.lwjgl.vulkan.VkQueue;
import org.lwjgl.vulkan.VkSwapchainCreateInfoKHR;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.LongBuffer;

/** Rekteado: NVIDIA Reflex hooks on the game's swapchain (see {@link Reflex}). */
@Mixin(VulkanGpuSurface.class)
public class MixinVulkanGpuSurfaceReflex {
	@Shadow
	private long swapchain;

	@Shadow
	@org.spongepowered.asm.mixin.Final
	private com.mojang.renderpearl.backend.vulkan.VulkanDevice device;

	@WrapOperation(method = "configure", at = @At(value = "INVOKE", target = "Lorg/lwjgl/vulkan/KHRSwapchain;vkCreateSwapchainKHR(Lorg/lwjgl/vulkan/VkDevice;Lorg/lwjgl/vulkan/VkSwapchainCreateInfoKHR;Lorg/lwjgl/vulkan/VkAllocationCallbacks;Ljava/nio/LongBuffer;)I"))
	private int iris$reflexSwapchain(VkDevice device, VkSwapchainCreateInfoKHR info, VkAllocationCallbacks allocator, LongBuffer handle,
		Operation<Integer> original) {
		try (var stack = MemoryStack.stackPush()) {
			Reflex.chainSwapchainCreate(this.device, info, stack);
			int result = original.call(device, info, allocator, handle);
			if (result == 0) {
				Reflex.onSwapchainCreated(handle.get(handle.position()));
			}
			return result;
		}
	}

	@Inject(method = "destroySwapchain", at = @At("HEAD"))
	private void iris$reflexForgetSwapchain(CallbackInfo ci) {
		Reflex.onSwapchainDestroyed(this.swapchain);
	}

	@WrapOperation(method = "present", at = @At(value = "INVOKE", target = "Lorg/lwjgl/vulkan/KHRSwapchain;vkQueuePresentKHR(Lorg/lwjgl/vulkan/VkQueue;Lorg/lwjgl/vulkan/VkPresentInfoKHR;)I"))
	private int iris$reflexPresent(VkQueue queue, VkPresentInfoKHR info, Operation<Integer> original) {
		try (var stack = MemoryStack.stackPush()) {
			Reflex.beforePresent(info, stack);
			int result = original.call(queue, info);
			Reflex.afterPresent();
			return result;
		}
	}
}
