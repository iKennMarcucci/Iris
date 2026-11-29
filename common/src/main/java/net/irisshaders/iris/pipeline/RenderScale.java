package net.irisshaders.iris.pipeline;

import net.irisshaders.iris.dlss.Dlss;
import net.minecraft.client.Minecraft;

/**
 * Rekteado: world render size. Either a pack-chosen fraction of the window ({@code const float lfxRenderScale}) or, with
 * DLSS on, the exact size DLSS asks for. The world (gbuffers, deferred and composite passes) is drawn at that size and the
 * final pass brings it to the window (with DLSS's output, or by upscaling), while the HUD, chat and crosshair keep drawing
 * at full resolution.
 */
public final class RenderScale {
	private static float factor = 1.0f;
	private static int dlssQuality = -1;
	private static int cachedOutWidth = -1, cachedOutHeight = -1, cachedWidth, cachedHeight;

	private RenderScale() {
	}

	public static float factor() {
		var main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
		return main.width == 0 ? 1.0f : (float) width(main.width, main.height) / main.width;
	}

	public static void set(float value) {
		factor = Math.max(0.25f, Math.min(1.0f, value));
		dlssQuality = -1;
		cachedOutWidth = -1;
	}

	/** Use the render size DLSS picks for this quality mode. */
	public static void setDlss(int quality) {
		factor = 1.0f;
		dlssQuality = quality;
		cachedOutWidth = -1;
	}

	public static int dlssQuality() {
		return dlssQuality;
	}

	private static void update(int outWidth, int outHeight) {
		if (outWidth == cachedOutWidth && outHeight == cachedOutHeight) {
			return;
		}
		cachedOutWidth = outWidth;
		cachedOutHeight = outHeight;
		int[] size = dlssQuality >= 0 ? Dlss.optimalRenderSize(outWidth, outHeight, dlssQuality) : null;
		if (size != null && size[0] > 0 && size[1] > 0) {
			cachedWidth = size[0];
			cachedHeight = size[1];
		} else {
			cachedWidth = scale(outWidth);
			cachedHeight = scale(outHeight);
		}
	}

	private static int scale(int size) {
		return factor < 0.999f ? Math.max(1, Math.round(size * factor)) : size;
	}

	public static int width(int outWidth, int outHeight) {
		update(outWidth, outHeight);
		return cachedWidth;
	}

	public static int height(int outWidth, int outHeight) {
		update(outWidth, outHeight);
		return cachedHeight;
	}

	/** World size for the current window. */
	public static int worldWidth() {
		var main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
		return width(main.width, main.height);
	}

	public static int worldHeight() {
		var main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
		return height(main.width, main.height);
	}

	/** True when the world is drawn at a different size than the window (it then needs its own depth buffer). */
	public static boolean active() {
		var main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
		return width(main.width, main.height) != main.width || height(main.width, main.height) != main.height;
	}
}
