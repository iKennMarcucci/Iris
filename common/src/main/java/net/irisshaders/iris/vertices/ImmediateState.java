package net.irisshaders.iris.vertices;

/**
 * Some annoying global state needed for rendering.
 */
public class ImmediateState {
	public static final ThreadLocal<Boolean> skipExtension = ThreadLocal.withInitial(() -> false);
	public static boolean isRenderingLevel = false;
	public static boolean usingTessellation = false;
	public static boolean renderWithExtendedVertexFormat = true;
	public static boolean bypass;
	public static boolean temporarilyIgnorePass;
	public static boolean safeToMultiply;
	public static boolean isRenderingBEs;
	// Whether any program the active pack uses for entity/text buffers (resp. terrain buffers) reads at_tangent. When none
	// does, BufferBuilder skips the per-vertex tangent math, the most expensive part of extending entity vertices.
	public static volatile boolean entityTangentsUsed = true;
	public static volatile boolean terrainTangentsUsed = true;
}
