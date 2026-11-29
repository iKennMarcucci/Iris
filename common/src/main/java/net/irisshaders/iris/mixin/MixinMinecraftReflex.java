package net.irisshaders.iris.mixin;

import net.irisshaders.iris.vulkan.Reflex;
import net.minecraft.client.Minecraft;
import org.lwjgl.vulkan.NVLowLatency2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Rekteado: NVIDIA Reflex frame pacing and markers around the game loop (see {@link Reflex}). */
@Mixin(Minecraft.class)
public class MixinMinecraftReflex {
	@Inject(method = "runTick", at = @At("HEAD"))
	private void iris$reflexSleep(boolean advanceGameTime, CallbackInfo ci) {
		Reflex.beginFrame();
	}

	@Inject(method = "runTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/MouseHandler;handleAccumulatedMovement()V"))
	private void iris$reflexInput(boolean advanceGameTime, CallbackInfo ci) {
		Reflex.marker(NVLowLatency2.VK_LATENCY_MARKER_INPUT_SAMPLE_NV);
	}

	@Inject(method = "runTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;renderFrame(Z)V"))
	private void iris$reflexRenderStart(boolean advanceGameTime, CallbackInfo ci) {
		Reflex.marker(NVLowLatency2.VK_LATENCY_MARKER_SIMULATION_END_NV);
		Reflex.marker(NVLowLatency2.VK_LATENCY_MARKER_RENDERSUBMIT_START_NV);
	}
}
