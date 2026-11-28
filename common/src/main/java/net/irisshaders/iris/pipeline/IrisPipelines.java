package net.irisshaders.iris.pipeline;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import it.unimi.dsi.fastutil.Function;
import it.unimi.dsi.fastutil.objects.Object2BooleanMap;
import it.unimi.dsi.fastutil.objects.Object2BooleanMaps;
import it.unimi.dsi.fastutil.objects.Object2BooleanOpenHashMap;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.pathways.HandRenderer;
import net.irisshaders.iris.pipeline.programs.ShaderKey;
import net.irisshaders.iris.pipeline.programs.ShaderMap;
import net.irisshaders.iris.pipeline.programs.ShaderOverrides;
import net.irisshaders.iris.shadows.ShadowRenderingState;
import net.irisshaders.iris.targets.WorldRenderTargets;
import net.irisshaders.iris.vertices.IrisVertexFormats;
import net.minecraft.client.renderer.RenderPipelines;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;

public class IrisPipelines {
	private static final Map<RenderPipeline, Function<IrisRenderingPipeline, ShaderKey>> coreShaderMap = new ConcurrentHashMap<>();
	private static final Map<RenderPipeline, Function<IrisRenderingPipeline, ShaderKey>> coreShaderMapShadow = new ConcurrentHashMap<>();
	private static final Map<RenderPipeline, List<ShaderKey>> coreShaderVariants = new ConcurrentHashMap<>();
	private static final Object2BooleanMap<RenderPipeline> sodiumPipelines = Object2BooleanMaps.synchronize(new Object2BooleanOpenHashMap<>());
	private static final Set<RenderPipeline> autoAssignChecked = ConcurrentHashMap.newKeySet();
	private static final Set<RenderPipeline> autoAssigned = ConcurrentHashMap.newKeySet();
	private static final AtomicInteger version = new AtomicInteger();
	private static final Function<IrisRenderingPipeline, ShaderKey> FAKE_FUNCTION = p -> null;

	static {
		assignToMain(RenderPipelines.SOLID_BLOCK, p -> ShaderKey.TERRAIN_SOLID);
		assignToMain(RenderPipelines.CUTOUT_BLOCK, p -> ShaderKey.TERRAIN_CUTOUT);
		assignToMain(RenderPipelines.SOLID_TERRAIN, p -> ShaderKey.TERRAIN_SOLID);
		assignToMain(RenderPipelines.CUTOUT_TERRAIN, p -> ShaderKey.TERRAIN_CUTOUT);
		assignToMain(RenderPipelines.TRANSLUCENT_TERRAIN, p -> ShaderKey.TERRAIN_TRANSLUCENT);
		assignToMain(RenderPipelines.TRANSLUCENT_BLOCK, p -> ShaderKey.MOVING_BLOCK);
		assignToMain(RenderPipelines.WORLD_BORDER, p -> ShaderKey.TEXTURED);
		assignToMain(RenderPipelines.ENTITY_CUTOUT, p -> getCutout(p), ShaderKey.BLOCK_ENTITY_DIFFUSE, ShaderKey.HAND_CUTOUT_DIFFUSE, ShaderKey.HAND_WATER_DIFFUSE);
		assignToMain(RenderPipelines.ENTITY_CUTOUT_CULL, p -> getCutout(p), ShaderKey.BLOCK_ENTITY_DIFFUSE, ShaderKey.HAND_CUTOUT_DIFFUSE, ShaderKey.HAND_WATER_DIFFUSE);
		assignToMain(RenderPipelines.ENTITY_CUTOUT_DISSOLVE, p -> getCutout(p), ShaderKey.BLOCK_ENTITY_DIFFUSE, ShaderKey.HAND_CUTOUT_DIFFUSE, ShaderKey.HAND_WATER_DIFFUSE);
		assignToMain(RenderPipelines.ENTITY_TRANSLUCENT_CULL, p -> getTranslucent(p), ShaderKey.BE_TRANSLUCENT, ShaderKey.HAND_CUTOUT_DIFFUSE, ShaderKey.HAND_WATER_DIFFUSE);
		assignToMain(RenderPipelines.ITEM_TRANSLUCENT, p -> getTranslucent(p), ShaderKey.BE_TRANSLUCENT, ShaderKey.HAND_CUTOUT_DIFFUSE, ShaderKey.HAND_WATER_DIFFUSE);
		assignToMain(RenderPipelines.ITEM_CUTOUT, p -> getCutout(p), ShaderKey.BLOCK_ENTITY_DIFFUSE, ShaderKey.HAND_CUTOUT_DIFFUSE, ShaderKey.HAND_WATER_DIFFUSE);
		assignGlint(RenderPipelines.ITEM_CUTOUT_GLINT, ShaderKey.ENTITIES_CUTOUT_GLINT);
		assignGlint(RenderPipelines.ENTITY_SOLID_GLINT, ShaderKey.ENTITIES_SOLID_GLINT);
		assignGlint(RenderPipelines.ITEM_TRANSLUCENT_GLINT, ShaderKey.ENTITIES_TRANSLUCENT_GLINT);
		assignGlint(RenderPipelines.ITEM_TRANSLUCENT_GLINT_SPECIAL, ShaderKey.ENTITIES_TRANSLUCENT_GLINT_SPECIAL);
		assignGlint(RenderPipelines.ITEM_CUTOUT_GLINT_SPECIAL, ShaderKey.ENTITIES_CUTOUT_GLINT_SPECIAL);
		assignToMain(RenderPipelines.ENTITY_TRANSLUCENT, p -> getTranslucent(p), ShaderKey.BE_TRANSLUCENT, ShaderKey.HAND_CUTOUT_DIFFUSE, ShaderKey.HAND_WATER_DIFFUSE);
		assignToMain(RenderPipelines.ENTITY_SHADOW, p -> getTranslucent(p), ShaderKey.BE_TRANSLUCENT, ShaderKey.HAND_CUTOUT_DIFFUSE, ShaderKey.HAND_WATER_DIFFUSE);
		assignToMain(RenderPipelines.LINES, p -> ShaderKey.LINES);
		assignToMain(RenderPipelines.LINES_TRANSLUCENT, p -> ShaderKey.LINES);
		assignToMain(RenderPipelines.LINES_TRANSLUCENT_NO_DEPTH_WRITE, p -> ShaderKey.LINES);
		assignToMain(RenderPipelines.LINES_DEPTH_BIAS, p -> ShaderKey.LINES);
		assignToMain(RenderPipelines.SECONDARY_BLOCK_OUTLINE, p -> ShaderKey.LINES);
		assignToMain(RenderPipelines.DEBUG_FILLED_BOX, p -> ShaderKey.BASIC_COLOR);
		assignToMain(RenderPipelines.DEBUG_QUADS, p -> ShaderKey.BASIC_COLOR);
		assignToMain(RenderPipelines.DEBUG_TRIANGLE_FAN, p -> ShaderKey.BASIC_COLOR);
		assignToMain(RenderPipelines.STARS, p -> ShaderKey.SKY_BASIC);
		assignToMain(RenderPipelines.SUNRISE_SUNSET, p -> ShaderKey.SKY_BASIC_COLOR);
		assignToMain(RenderPipelines.SKY, p -> ShaderKey.SKY_BASIC);
		assignToMain(RenderPipelines.CELESTIAL, p -> ShaderKey.SKY_TEXTURED);
		assignToMain(RenderPipelines.OPAQUE_PARTICLE, p -> ShaderKey.PARTICLES);
		assignToMain(RenderPipelines.TRANSLUCENT_PARTICLE, p -> ShaderKey.PARTICLES_TRANS);
		assignToMain(RenderPipelines.WATER_MASK, p -> ShaderKey.BASIC);
		assignToMain(RenderPipelines.GLINT, p -> ShaderKey.GLINT);
		assignToMain(RenderPipelines.ARMOR_CUTOUT_NO_CULL, p -> getCutout(p), ShaderKey.BLOCK_ENTITY_DIFFUSE, ShaderKey.HAND_CUTOUT_DIFFUSE, ShaderKey.HAND_WATER_DIFFUSE);
		assignGlint(RenderPipelines.ARMOR_CUTOUT_NO_CULL_GLINT, ShaderKey.ENTITIES_CUTOUT_GLINT_ARMOR);
		assignToMain(RenderPipelines.WOLF_ARMOR_CRACKS, p -> getCutout(p), ShaderKey.BLOCK_ENTITY_DIFFUSE, ShaderKey.HAND_CUTOUT_DIFFUSE, ShaderKey.HAND_WATER_DIFFUSE);
		assignToMain(RenderPipelines.EYES, p -> ShaderKey.ENTITIES_EYES);
		assignToMain(RenderPipelines.ENTITY_TRANSLUCENT_EMISSIVE, p -> ShaderKey.ENTITIES_EYES_TRANS);
		assignToMain(RenderPipelines.ARMOR_DECAL_CUTOUT_NO_CULL, p -> getCutout(p), ShaderKey.BLOCK_ENTITY_DIFFUSE, ShaderKey.HAND_CUTOUT_DIFFUSE, ShaderKey.HAND_WATER_DIFFUSE);
		assignToMain(RenderPipelines.BREEZE_WIND, p -> getTranslucent(p), ShaderKey.BE_TRANSLUCENT, ShaderKey.HAND_CUTOUT_DIFFUSE, ShaderKey.HAND_WATER_DIFFUSE);
		assignToMain(RenderPipelines.ENTITY_SOLID, p -> getSolid(p), ShaderKey.BLOCK_ENTITY, ShaderKey.HAND_CUTOUT, ShaderKey.HAND_TRANSLUCENT);
		assignToMain(RenderPipelines.ENTITY_SOLID_Z_OFFSET_FORWARD, p -> getSolid(p), ShaderKey.BLOCK_ENTITY, ShaderKey.HAND_CUTOUT, ShaderKey.HAND_TRANSLUCENT);
		assignToMain(RenderPipelines.END_GATEWAY, p -> ShaderKey.BLOCK_ENTITY);
		assignToMain(RenderPipelines.ENERGY_SWIRL, p -> ShaderKey.ENTITIES_CUTOUT);
		assignToMain(RenderPipelines.END_CRYSTAL_BEAM, p -> ShaderKey.ENTITIES_CUTOUT);
		assignToMain(RenderPipelines.ENTITY_CUTOUT_Z_OFFSET, p -> ShaderKey.ENTITIES_CUTOUT);
		assignToMain(RenderPipelines.LIGHTNING, p -> ShaderKey.LIGHTNING);
		assignToMain(RenderPipelines.DRAGON_RAYS, p -> ShaderKey.LIGHTNING);
		assignToMain(RenderPipelines.BEACON_BEAM_OPAQUE, p -> ShaderKey.BEACON);
		assignToMain(RenderPipelines.BEACON_BEAM_TRANSLUCENT, p -> ShaderKey.BEACON);
		assignToMain(RenderPipelines.END_PORTAL, p -> ShaderKey.BLOCK_ENTITY);
		assignToMain(RenderPipelines.END_SKY, p -> ShaderKey.SKY_TEXTURED);
		assignToMain(RenderPipelines.TEXT, p -> getText(p), ShaderKey.TEXT_BE, ShaderKey.HAND_TEXT, ShaderKey.HAND_TEXT_TRANSLUCENT);
		assignToMain(RenderPipelines.TEXT_POLYGON_OFFSET, p -> getText(p), ShaderKey.TEXT_BE, ShaderKey.HAND_TEXT, ShaderKey.HAND_TEXT_TRANSLUCENT);
		assignToMain(RenderPipelines.TEXT_SEE_THROUGH, p -> getText(p), ShaderKey.TEXT_BE, ShaderKey.HAND_TEXT, ShaderKey.HAND_TEXT_TRANSLUCENT);
		assignToMain(RenderPipelines.TEXT_GRAYSCALE_SEE_THROUGH, p -> getTextIntensity(p), ShaderKey.TEXT_INTENSITY_BE);
		assignToMain(RenderPipelines.TEXT_GRAYSCALE, p -> getTextIntensity(p), ShaderKey.TEXT_INTENSITY_BE);
		assignToMain(RenderPipelines.TEXT_GRAYSCALE_POLYGON_OFFSET, p -> getTextIntensity(p), ShaderKey.TEXT_INTENSITY_BE);
		assignToMain(RenderPipelines.CRUMBLING, p -> ShaderKey.CRUMBLING);
		assignToMain(RenderPipelines.LEASH, p -> ShaderKey.LEASH);
		assignToMain(RenderPipelines.CLOUDS, p -> ShaderKey.CLOUDS);
		assignToMain(RenderPipelines.FLAT_CLOUDS, p -> ShaderKey.CLOUDS);
		assignToMain(RenderPipelines.BANNER_PATTERN, p -> getTranslucent(p), ShaderKey.BE_TRANSLUCENT, ShaderKey.HAND_CUTOUT_DIFFUSE, ShaderKey.HAND_WATER_DIFFUSE);
		assignToMain(RenderPipelines.WEATHER, p -> ShaderKey.WEATHER);

		assignToShadow(RenderPipelines.SOLID_BLOCK, p -> ShaderKey.SHADOW_TERRAIN_CUTOUT);
		assignToShadow(RenderPipelines.SOLID_TERRAIN, p -> ShaderKey.SHADOW_TERRAIN_CUTOUT);
		assignToShadow(RenderPipelines.CUTOUT_TERRAIN, p -> ShaderKey.SHADOW_TERRAIN_CUTOUT);
		assignToShadow(RenderPipelines.TRANSLUCENT_TERRAIN, p -> ShaderKey.SHADOW_TRANSLUCENT);
		assignToShadow(RenderPipelines.CUTOUT_BLOCK, p -> ShaderKey.SHADOW_TERRAIN_CUTOUT);
		assignToShadow(RenderPipelines.TRANSLUCENT_BLOCK, p -> ShaderKey.SHADOW_TRANSLUCENT);
		assignToShadow(RenderPipelines.ENTITY_CUTOUT, p -> ShaderKey.SHADOW_ENTITIES_CUTOUT);
		assignToShadow(RenderPipelines.ARMOR_CUTOUT_NO_CULL, p -> ShaderKey.SHADOW_ENTITIES_CUTOUT);
		assignToShadow(RenderPipelines.ARMOR_CUTOUT_NO_CULL_GLINT, p -> ShaderKey.SHADOW_ENTITIES_CUTOUT);
		assignToShadow(RenderPipelines.ARMOR_DECAL_CUTOUT_NO_CULL, p -> ShaderKey.SHADOW_ENTITIES_CUTOUT);
		assignToShadow(RenderPipelines.WOLF_ARMOR_CRACKS, p -> ShaderKey.SHADOW_ENTITIES_CUTOUT);
		assignToShadow(RenderPipelines.ENTITY_SOLID, p -> ShaderKey.SHADOW_ENTITIES_CUTOUT);
		assignToShadow(RenderPipelines.ENTITY_SOLID_GLINT, p -> ShaderKey.SHADOW_ENTITIES_CUTOUT);
		assignToShadow(RenderPipelines.CRUMBLING, p -> ShaderKey.SHADOW_TEX);
		assignToShadow(RenderPipelines.ENTITY_SOLID_Z_OFFSET_FORWARD, p -> ShaderKey.SHADOW_ENTITIES_CUTOUT);
		assignToShadow(RenderPipelines.ENTITY_CUTOUT_CULL, p -> ShaderKey.SHADOW_ENTITIES_CUTOUT);
		assignToShadow(RenderPipelines.ITEM_CUTOUT, p -> ShaderKey.SHADOW_ENTITIES_CUTOUT);
		assignToShadow(RenderPipelines.ITEM_CUTOUT_GLINT, p -> ShaderKey.SHADOW_ENTITIES_CUTOUT);
		assignToShadow(RenderPipelines.ITEM_CUTOUT_GLINT_SPECIAL, p -> ShaderKey.SHADOW_ENTITIES_CUTOUT);
		assignToShadow(RenderPipelines.ITEM_TRANSLUCENT, p -> ShaderKey.SHADOW_ENTITIES_CUTOUT);
		assignToShadow(RenderPipelines.ITEM_TRANSLUCENT_GLINT, p -> ShaderKey.SHADOW_ENTITIES_CUTOUT);
		assignToShadow(RenderPipelines.ITEM_TRANSLUCENT_GLINT_SPECIAL, p -> ShaderKey.SHADOW_ENTITIES_CUTOUT);
		assignToShadow(RenderPipelines.ENTITY_TRANSLUCENT, p -> ShaderKey.SHADOW_ENTITIES_CUTOUT);
		assignToShadow(RenderPipelines.ENTITY_CUTOUT_DISSOLVE, p -> ShaderKey.SHADOW_ENTITIES_CUTOUT);
		assignToShadow(RenderPipelines.ENTITY_TRANSLUCENT_CULL, p -> ShaderKey.SHADOW_ENTITIES_CUTOUT);
		assignToShadow(RenderPipelines.END_CRYSTAL_BEAM, p -> ShaderKey.SHADOW_ENTITIES_CUTOUT);
		assignToShadow(RenderPipelines.ENTITY_CUTOUT_Z_OFFSET, p -> ShaderKey.SHADOW_ENTITIES_CUTOUT);
		assignToShadow(RenderPipelines.ENTITY_TRANSLUCENT_EMISSIVE, p -> ShaderKey.SHADOW_ENTITIES_CUTOUT);
		assignToShadow(RenderPipelines.BREEZE_WIND, p -> ShaderKey.SHADOW_ENTITIES_CUTOUT);
		assignToShadow(RenderPipelines.EYES, p -> ShaderKey.SHADOW_ENTITIES_CUTOUT);
		assignToShadow(RenderPipelines.BANNER_PATTERN, p -> ShaderKey.SHADOW_ENTITIES_CUTOUT);
		assignToShadow(RenderPipelines.WOLF_ARMOR_CRACKS, p -> ShaderKey.SHADOW_ENTITIES_CUTOUT);

		assignToShadow(RenderPipelines.ENERGY_SWIRL, p -> ShaderKey.SHADOW_ENTITIES_CUTOUT);
		assignToShadow(RenderPipelines.GLINT, p -> ShaderKey.SHADOW_ENTITIES_CUTOUT);
		assignToShadow(RenderPipelines.OPAQUE_PARTICLE, p -> ShaderKey.SHADOW_PARTICLES);
		assignToShadow(RenderPipelines.TRANSLUCENT_PARTICLE, p -> ShaderKey.SHADOW_PARTICLES);
		assignToShadow(RenderPipelines.LINES, p -> ShaderKey.SHADOW_LINES);
		assignToShadow(RenderPipelines.LINES_TRANSLUCENT, p -> ShaderKey.SHADOW_LINES);
		assignToShadow(RenderPipelines.LINES_TRANSLUCENT_NO_DEPTH_WRITE, p -> ShaderKey.SHADOW_LINES);
		assignToShadow(RenderPipelines.LINES_DEPTH_BIAS, p -> ShaderKey.SHADOW_LINES);
		assignToShadow(RenderPipelines.DEBUG_FILLED_BOX, p -> ShaderKey.SHADOW_BASIC_COLOR);
		assignToShadow(RenderPipelines.DEBUG_QUADS, p -> ShaderKey.SHADOW_BASIC_COLOR);
		assignToShadow(RenderPipelines.DEBUG_TRIANGLE_FAN, p -> ShaderKey.SHADOW_BASIC_COLOR);
		assignToShadow(RenderPipelines.LEASH, p -> ShaderKey.SHADOW_LEASH);
		assignToShadow(RenderPipelines.SECONDARY_BLOCK_OUTLINE, p -> ShaderKey.SHADOW_LINES);
		// No shadow mappings for text: signs and name tags never cast shadows in vanilla, and with a mapping they block the sun.
		// Shadow-pass text draws are skipped instead (see MixinWorldUniforms).
		assignToShadow(RenderPipelines.WATER_MASK, p -> ShaderKey.SHADOW_BASIC);
		assignToShadow(RenderPipelines.BEACON_BEAM_OPAQUE, p -> ShaderKey.SHADOW_BEACON_BEAM);
		assignToShadow(RenderPipelines.BEACON_BEAM_TRANSLUCENT, p -> ShaderKey.SHADOW_BEACON_BEAM);
		assignToShadow(RenderPipelines.END_PORTAL, p -> ShaderKey.SHADOW_BLOCK);
		assignToShadow(RenderPipelines.END_GATEWAY, p -> ShaderKey.SHADOW_BLOCK);
		assignToShadow(RenderPipelines.LIGHTNING, p -> ShaderKey.SHADOW_LIGHTNING);
		assignToShadow(RenderPipelines.DRAGON_RAYS, p -> ShaderKey.SHADOW_LIGHTNING);
	}

	private static ShaderKey getText(Object p) {
		IrisRenderingPipeline pipeline = (IrisRenderingPipeline) p;

		if (HandRenderer.getInstance().isActive()) {

			return (HandRenderer.getInstance().isRenderingSolid() ? ShaderKey.HAND_TEXT : ShaderKey.HAND_TEXT_TRANSLUCENT);
		} else if (ShaderOverrides.isBlockEntities(pipeline)) {
			return (ShaderKey.TEXT_BE);
		} else {
			return (ShaderKey.TEXT);
		}
	}

	private static ShaderKey getTextIntensity(Object p) {
		IrisRenderingPipeline pipeline = (IrisRenderingPipeline) p;

		if (ShaderOverrides.isBlockEntities(pipeline)) {
			return (ShaderKey.TEXT_INTENSITY_BE);
		} else {
			return (ShaderKey.TEXT_INTENSITY);
		}
	}

	private static void assignToMain(RenderPipeline pipeline, Function<IrisRenderingPipeline, ShaderKey> o, ShaderKey... alternatives) {
		if (coreShaderMap.containsKey(pipeline)) {
			Function<IrisRenderingPipeline, ShaderKey> current = coreShaderMap.get(pipeline);
			ShaderKey currentKey = current.apply(null);
			ShaderKey newKey = o.apply(null);
			if (currentKey != newKey) {
				Iris.logger.warn("Pair already assigned: " + pipeline + " to " + currentKey + " -> " + newKey);
			}
		}

		coreShaderMap.put(pipeline, o);
		coreShaderVariants.put(pipeline, List.of(alternatives));
		version.incrementAndGet();
	}

	private static void assignToShadow(RenderPipeline pipeline, Function<IrisRenderingPipeline, ShaderKey> o) {
		if (coreShaderMapShadow.containsKey(pipeline)) {
			Iris.logger.warn("Pair already assigned: " + pipeline);
		}

		coreShaderMapShadow.put(pipeline, o);
		version.incrementAndGet();
	}

	private static void assignGlint(RenderPipeline pipeline, ShaderKey key) {
		assignToMain(pipeline, p -> getGlint(key), getGlint(key, true), getGlint(key, false));
	}

	private static ShaderKey getGlint(ShaderKey key) {
		if (!HandRenderer.getInstance().isActive()) {
			return key;
		}

		return getGlint(key, HandRenderer.getInstance().isRenderingSolid());
	}

	private static ShaderKey getGlint(ShaderKey key, boolean solid) {
		return switch (key) {
			case ENTITIES_CUTOUT_GLINT_SPECIAL, ENTITIES_TRANSLUCENT_GLINT_SPECIAL ->
				solid ? ShaderKey.HAND_CUTOUT_GLINT_SPECIAL : ShaderKey.HAND_TRANSLUCENT_GLINT_SPECIAL;
			case ENTITIES_CUTOUT_GLINT_ARMOR -> solid ? ShaderKey.HAND_CUTOUT_GLINT_ARMOR : ShaderKey.HAND_TRANSLUCENT_GLINT_ARMOR;
			case ENTITIES_SOLID_GLINT -> solid ? ShaderKey.HAND_CUTOUT_GLINT : ShaderKey.HAND_TRANSLUCENT_GLINT;
			default -> solid ? ShaderKey.HAND_CUTOUT_GLINT_DIFFUSE : ShaderKey.HAND_TRANSLUCENT_GLINT_DIFFUSE;
		};
	}

	private static ShaderKey getCutout(Object p) {
		IrisRenderingPipeline pipeline = (IrisRenderingPipeline) p;

		if (HandRenderer.getInstance().isActive()) {
			return (HandRenderer.getInstance().isRenderingSolid() ? ShaderKey.HAND_CUTOUT_DIFFUSE : ShaderKey.HAND_WATER_DIFFUSE);
		} else if (ShaderOverrides.isBlockEntities(pipeline)) {
			return (ShaderKey.BLOCK_ENTITY_DIFFUSE);
		} else {
			return (ShaderKey.ENTITIES_CUTOUT_DIFFUSE);
		}
	}

	private static ShaderKey getSolid(Object p) {
		IrisRenderingPipeline pipeline = (IrisRenderingPipeline) p;

		if (HandRenderer.getInstance().isActive()) {
			return (HandRenderer.getInstance().isRenderingSolid() ? ShaderKey.HAND_CUTOUT : ShaderKey.HAND_TRANSLUCENT);
		} else if (ShaderOverrides.isBlockEntities(pipeline)) {
			return (ShaderKey.BLOCK_ENTITY);
		} else {
			return (ShaderKey.ENTITIES_SOLID);
		}
	}

	private static ShaderKey getTranslucent(Object p) {
		IrisRenderingPipeline pipeline = (IrisRenderingPipeline) p;

		if (HandRenderer.getInstance().isActive()) {
			return (HandRenderer.getInstance().isRenderingSolid() ? ShaderKey.HAND_CUTOUT_DIFFUSE : ShaderKey.HAND_WATER_DIFFUSE);
		} else if (ShaderOverrides.isBlockEntities(pipeline)) {
			return (ShaderKey.BE_TRANSLUCENT);
		} else {
			return (ShaderKey.ENTITIES_TRANSLUCENT);
		}
	}

	@Nullable
	public static ShaderKey getPipeline(IrisRenderingPipeline pipeline, RenderPipeline shader) {
		return getPipeline(pipeline, shader, ShadowRenderingState.areShadowsCurrentlyBeingRendered()
			? WorldRenderTargets.Phase.SHADOW : WorldRenderTargets.Phase.OPAQUE);
	}

	@Nullable
	public static ShaderKey getPipeline(IrisRenderingPipeline pipeline, RenderPipeline shader, WorldRenderTargets.Phase phase) {
		boolean shadow = phase == WorldRenderTargets.Phase.SHADOW;
		if (shader.getLocation().getNamespace().contains("sodium")) {
			return sodiumPipeline(shader, shadow);
		}
		if (shadow) {
			return coreShaderMapShadow.getOrDefault(shader, FAKE_FUNCTION).apply(pipeline);
		} else {
			return coreShaderMap.getOrDefault(shader, FAKE_FUNCTION).apply(pipeline);
		}
	}

	/**
	 * Pipelines built outside Iris's table (by other mods, or by clients like Lunar, which draws cosmetics and 3D skin layers with
	 * its own pipelines, some reusing vanilla shader names) have no Iris mapping, and world passes skip draws without one. Give them
	 * a program chosen from their vertex format, the same way the vanilla pipelines sharing that format are mapped, so they render
	 * through the pack instead of vanishing. Only called for draws that would otherwise be skipped.
	 *
	 * @return whether a mapping was added
	 */
	public static boolean autoAssignUnmappedPipeline(RenderPipeline shader) {
		if (shader.getLocation().getNamespace().contains("sodium") || !autoAssignChecked.add(shader)) {
			return false;
		}

		var formats = shader.getVertexFormatBindings();
		if (formats.isEmpty() || formats.getFirst() == null) {
			return false;
		}

		VertexFormat format = formats.getFirst();
		boolean blended = shader.getColorTargetStates().stream().anyMatch(target -> target != null && target.blendFunction().isPresent());
		boolean main = !coreShaderMap.containsKey(shader);
		boolean shadow = !coreShaderMapShadow.containsKey(shader);
		ShaderKey assigned = null;

		if (format.equals(DefaultVertexFormat.ENTITY) || format.equals(IrisVertexFormats.ENTITY)) {
			if (main) {
				if (blended) {
					assignToMain(shader, p -> getTranslucent(p), ShaderKey.BE_TRANSLUCENT, ShaderKey.HAND_CUTOUT_DIFFUSE, ShaderKey.HAND_WATER_DIFFUSE);
					assigned = ShaderKey.ENTITIES_TRANSLUCENT;
				} else {
					assignToMain(shader, p -> getCutout(p), ShaderKey.BLOCK_ENTITY_DIFFUSE, ShaderKey.HAND_CUTOUT_DIFFUSE, ShaderKey.HAND_WATER_DIFFUSE);
					assigned = ShaderKey.ENTITIES_CUTOUT_DIFFUSE;
				}
			}
			if (shadow) {
				assignToShadow(shader, p -> ShaderKey.SHADOW_ENTITIES_CUTOUT);
			}
		} else if (format.equals(DefaultVertexFormat.POSITION_TEX_LIGHTMAP_COLOR) || format.equals(IrisVertexFormats.GLYPH)) {
			if (main) {
				assignToMain(shader, p -> getText(p), ShaderKey.TEXT_BE, ShaderKey.HAND_TEXT, ShaderKey.HAND_TEXT_TRANSLUCENT);
				assigned = ShaderKey.TEXT;
			}
		} else if (format.equals(DefaultVertexFormat.PARTICLE)) {
			if (main) {
				assigned = blended ? ShaderKey.PARTICLES_TRANS : ShaderKey.PARTICLES;
				ShaderKey key = assigned;
				assignToMain(shader, p -> key);
			}
			if (shadow) {
				assignToShadow(shader, p -> ShaderKey.SHADOW_PARTICLES);
			}
		} else if (format.equals(DefaultVertexFormat.POSITION_COLOR_NORMAL_LINE_WIDTH)) {
			if (main) {
				assignToMain(shader, p -> ShaderKey.LINES);
				assigned = ShaderKey.LINES;
			}
			if (shadow) {
				assignToShadow(shader, p -> ShaderKey.SHADOW_LINES);
			}
		} else if (format.equals(DefaultVertexFormat.POSITION_COLOR)) {
			if (main) {
				assignToMain(shader, p -> ShaderKey.BASIC_COLOR);
				assigned = ShaderKey.BASIC_COLOR;
			}
			if (shadow) {
				assignToShadow(shader, p -> ShaderKey.SHADOW_BASIC_COLOR);
			}
		} else if (format.equals(DefaultVertexFormat.POSITION_TEX_COLOR)) {
			if (main) {
				assignToMain(shader, p -> ShaderKey.TEXTURED_COLOR);
				assigned = ShaderKey.TEXTURED_COLOR;
			}
		} else if (format.equals(DefaultVertexFormat.POSITION_TEX)) {
			if (main) {
				assignToMain(shader, p -> ShaderKey.TEXTURED);
				assigned = ShaderKey.TEXTURED;
			}
			if (shadow) {
				assignToShadow(shader, p -> ShaderKey.SHADOW_TEX);
			}
		} else {
			// Non-standard formats (Lunar's cosmetic shaders use Position, UV0, Normal): pick the closest program by attributes.
			// Entity programs would read missing Color/UV1/UV2 as zero and draw nothing, so stay with the textured/basic ones.
			var attributes = format.getElements().stream().map(element -> element.name()).toList();
			boolean textured = attributes.contains("UV0");
			boolean colored = attributes.contains("Color");
			if (textured) {
				if (main) {
					assigned = colored ? ShaderKey.TEXTURED_COLOR : ShaderKey.TEXTURED;
					ShaderKey key = assigned;
					assignToMain(shader, p -> key);
				}
				if (shadow) {
					assignToShadow(shader, p -> ShaderKey.SHADOW_TEX);
				}
			} else if (colored) {
				if (main) {
					assignToMain(shader, p -> ShaderKey.BASIC_COLOR);
					assigned = ShaderKey.BASIC_COLOR;
				}
				if (shadow) {
					assignToShadow(shader, p -> ShaderKey.SHADOW_BASIC_COLOR);
				}
			}
		}

		// Iris's own logger is not captured by every launcher, so report on stdout as well.
		String message = assigned != null
			? "[Iris] Auto-assigned unmapped pipeline " + shader.getLocation() + " " + format + " (" + (blended ? "blended" : "opaque") + ") to " + assigned
			: "[Iris] No automatic program for unmapped pipeline " + shader.getLocation() + " with vertex format " + format;
		Iris.logger.info(message);
		System.out.println(message);
		boolean changed = (main && coreShaderMap.containsKey(shader)) || (shadow && coreShaderMapShadow.containsKey(shader));
		if (changed) {
			autoAssigned.add(shader);
		}
		return changed;
	}

	public static boolean isAutoAssigned(RenderPipeline shader) {
		return autoAssigned.contains(shader);
	}

	private static ShaderKey sodiumPipeline(RenderPipeline shader, boolean shadow) {
		if (shader.getColorTargetStates().getFirst().blendFunction().isPresent()) {
			return shadow ? ShaderKey.SHADOW_SODIUM_TERRAIN_TRANSLUCENT : ShaderKey.SODIUM_TERRAIN_TRANSLUCENT;
		} else if (shader.getShaderDefines().asSourceDirectives().contains("CUTOUT")) {
			return shadow ? ShaderKey.SHADOW_SODIUM_TERRAIN_CUTOUT : ShaderKey.SODIUM_TERRAIN_CUTOUT;
		} else {
			return shadow ? ShaderKey.SHADOW_SODIUM_TERRAIN_SOLID : ShaderKey.SODIUM_TERRAIN_SOLID;
		}
	}

	private static void forEachMapping(IrisRenderingPipeline pipeline, BiConsumer<RenderPipeline, ShaderKey> consumer) {
		for (var assignments : List.of(coreShaderMap, coreShaderMapShadow)) {
			assignments.forEach((draw, keySupplier) -> {
				var key = keySupplier.apply(pipeline);
				if (key != null) {
					consumer.accept(draw, key);
				}
			});
		}
		coreShaderVariants.forEach((draw, keys) -> keys.forEach(key -> consumer.accept(draw, key)));
		for (var draw : sodiumPipelines.keySet().toArray(RenderPipeline[]::new)) {
			consumer.accept(draw, sodiumPipeline(draw, false));
			consumer.accept(draw, sodiumPipeline(draw, true));
		}
	}

	public static void preparePrograms(IrisRenderingPipeline pipeline, ShaderMap shaders) {
		forEachMapping(pipeline, (draw, key) -> {
			var program = shaders.getShader(key);
			if (program != null) {
				program.prepare(IrisVertexFormats.getExtendedFormats(draw));
			}
		});
	}

	public static void preparePipelines(IrisRenderingPipeline pipeline, ShaderMap shaders) {
		forEachMapping(pipeline, (draw, key) -> {
			var program = shaders.getShader(key);
			if (program != null) {
				try {
					program.preparePipelines(draw);
				} catch (RuntimeException failure) {
					Iris.logger.warn("Failed to prepare render pipeline {} for {}", draw.getLocation(), key, failure);
				}
			}
		});
	}

	public static int getVersion() {
		return version.get();
	}

	public static void registerPipeline(RenderPipeline pipeline) {
		if (pipeline.getLocation().getNamespace().contains("sodium") && !sodiumPipelines.putIfAbsent(pipeline, true)) {
			version.incrementAndGet();
		}
	}

	public static void assignPipeline(RenderPipeline pipeline, ShaderKey programId) {
		if (programId.isShadow()) {
			throw new IllegalArgumentException("Cannot assign shadow shader " + programId + " to main pipeline " + pipeline.getLocation());
		}

		if (coreShaderMap.containsKey(pipeline)) {
			throw new IllegalStateException("Shader already assigned: " + pipeline.getLocation() + ": " + programId);
		} else {
			assignToMain(pipeline, p -> programId);
		}
	}

	public static void assignPipelineShadow(RenderPipeline pipeline, ShaderKey programId) {
		// old versions of shoulder surfing did this, triggering a very vague error
		if (!programId.isShadow()) {
			throw new IllegalArgumentException("Cannot assign non-shadow shader " + programId + " to shadow pipeline " + pipeline.getLocation());
		}

		if (coreShaderMapShadow.containsKey(pipeline)) {
			throw new IllegalStateException("Shadow shader already assigned: " + pipeline.getLocation() + ": " + programId);
		} else {
			assignToShadow(pipeline, p -> programId);
		}
	}

	public static void copyPipeline(RenderPipeline pipelineToCopy, RenderPipeline returnValue) {
		if (coreShaderMap.containsKey(pipelineToCopy)) {
			coreShaderMap.put(returnValue, coreShaderMap.get(pipelineToCopy));
			coreShaderVariants.put(returnValue, coreShaderVariants.getOrDefault(pipelineToCopy, List.of()));
			version.incrementAndGet();
		}

		if (coreShaderMapShadow.containsKey(pipelineToCopy)) {
			coreShaderMapShadow.put(returnValue, coreShaderMapShadow.get(pipelineToCopy));
			version.incrementAndGet();
		}
	}
}
