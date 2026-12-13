"""Render the Kailash storm in Blender. Run from the repository root:

    blender -b --python-exit-code 1 --python tools/shiva_storm.py
    .venv/bin/python tools/pack_shiva_storm.py

Set SHIVA_STORM_STILLS=1 to render only the visual checkpoints.
Set SHIVA_STORM_FRAMES to use a separate frame directory for a revision.
"""

import json
import math
import os
from pathlib import Path
import sys

import bpy
from mathutils import Vector
import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
from shiva_snow_volume import airborne_snow, connect
from shared_numbers import kailash


OUT = Path(os.environ.get("SHIVA_STORM_FRAMES", "build/artwork/shiva-continuous-storm/blender")).resolve()
ORIGIN = (30, 0)
WIDTH, HEIGHT = 964, 1072
SUMMIT = tuple(kailash()["summit"])            # canvas px, as the app's (kailash.json)
UNITS = 10 / kailash()["canvas"][1]
FPS, FRAMES = 30, 560
DRUM_LEAD = 7.0
END = FRAMES / FPS - DRUM_LEAD
STILLS = os.environ.get("SHIVA_STORM_STILLS") == "1"
# Seconds from the first “sh”. The vowel's upper harmonics open at 1.13 and 5.80 s.
GUSTS = ((0.10, 1.95, 2.42, 3.84, 270),
         (4.73, 6.72, 7.28, 9.65, 465))
STEP = 1 / (3 * FPS)
START = -DRUM_LEAD - 3.2
# The miniature scene is measured in painting pixels. 19 px/m gives a shared gravity for every grain.
GRAVITY = 19 * 9.81
MOON = np.array((-0.54, 0.76, 0.36))
MOON /= np.linalg.norm(MOON)
HALF_VECTOR = MOON + np.array((0, 0, 1))
HALF_VECTOR /= np.linalg.norm(HALF_VECTOR)
# Canvas coordinates of the lit topknot, hair, and shoulders in the current Shiva painting.
PAINTED_RIM = (
    np.array([(515, 228), (484, 236), (467, 249), (455, 274), (449, 302),
              (427, 316), (421, 332), (424, 346), (403, 368), (398, 402),
              (391, 425), (371, 453), (335, 479), (300, 511), (267, 540)]),
    np.array([(515, 228), (542, 232), (561, 245), (564, 270), (576, 288),
              (582, 318), (599, 348), (616, 374), (621, 404), (634, 429),
              (646, 452), (666, 477), (712, 510), (751, 536)]),
)


def drum_cues():
    timings = json.loads(Path("shared/chant-assets/shiva-loop.json").read_text())
    drums = timings["drums"]
    offset = drums["start"] - timings["chant"][0][0]
    cues = [(offset + period + hit, strength)
            for period in (drums["period"], 2 * drums["period"]) for hit, strength in drums["hits"]
            if -DRUM_LEAD - 0.7 < offset + period + hit < END]
    return np.array(cues).T


DRUMS, HITS = drum_cues()
# The strongest returning drum just after the first word. The two recorded patterns share this accent.
RETURN_ACCENT = DRUMS[np.argmax(np.where((DRUMS > 2) & (DRUMS < 5), HITS, 0))]


def ease(x, a, b):
    s = np.clip((x - a) / (b - a), 0, 1)
    return s * s * (3 - 2 * s)


def point(x, y, z):
    """World position relative to the summit, with positive y upward."""
    return Vector(((SUMMIT[0] + x - ORIGIN[0] - WIDTH / 2) * UNITS,
                   (ORIGIN[1] + HEIGHT / 2 - SUMMIT[1] + y) * UNITS, z * UNITS))


def ridge_profile():
    mountain = bpy.data.images.load(str(Path("shared/chant-assets/kailash-mountain.png").resolve()))
    width, height = mountain.size
    pixels = np.empty(width * height * 4, dtype=np.float32)
    mountain.pixels.foreach_get(pixels)
    matte = pixels.reshape(height, width, 4)[::-1, :, 3] > 0.55
    edge = SUMMIT[1] - matte.argmax(axis=0)
    bpy.data.images.remove(mountain)
    x = np.arange(width) - SUMMIT[0]
    smooth = np.convolve(np.pad(edge, 6, mode="edge"), np.ones(13) / 13, mode="valid")
    return x, smooth, np.gradient(smooth)


def ridge_height(x):
    return np.interp(x, RIDGE_X, RIDGE_Y)


def bell(value):
    return np.exp(-0.5 * value ** 2)


def moonlight_during_reveal(t):
    """The first reveal lights the snow, and the returning gust carries more light."""
    first = ease(t, 0.30, 1.64) * (1 - 0.62 * ease(t, 2.20, 3.95))
    second = ease(t, 4.16, 6.22)
    return (0.63 * first * (1 - second) + second) * (1 - ease(t, 7.35, 11.10))


def vowel_highlight(t):
    """Light the ice most strongly over the crest of the second held vowel."""
    return ease(t, 5.0, 6.30) * (1 - ease(t, 7.12, 8.28))


def settling(t):
    """Let loft and turbulence die away while snow keeps moving out with the wind."""
    return ease(t, 7.45, 10.70)


def snow_cooldown(t):
    """Soften grains and windborne snow as the wind settles, then fade them out at the cycle join."""
    return (1 - 0.32 * settling(t)) * (1 - ease(t, END - 1.45, END))


def rim_distance_squared(x, y):
    """Find how close the ice is to the painted contour in the camera view."""
    canvas_x, canvas_y = SUMMIT[0] + x, SUMMIT[1] - y
    distance = np.full_like(x, np.inf)
    for edge in PAINTED_RIM:
        for (ax, ay), (bx, by) in zip(edge, edge[1:]):
            dx, dy = bx - ax, by - ay
            relative_x, relative_y = canvas_x - ax, canvas_y - ay
            along = np.clip((relative_x * dx + relative_y * dy) / (dx * dx + dy * dy), 0, 1)
            across = (relative_x - along * dx) ** 2 + (relative_y - along * dy) ** 2
            distance = np.minimum(distance, across)
    return distance


def gathering_wind(t):
    """Several drum strokes build one gust. Its momentum carries through the gaps."""
    age = np.asarray(t)[..., None] - DRUMS
    response = ease(age, 0.06, 0.62) * (1 - ease(age, 0.95, 2.10))
    rhythm = np.minimum(1, np.sum(HITS ** 2 * response, axis=-1) / 1.30)
    return rhythm * (1 - settling(t))


def gust_push(t):
    lower = ease(t, -4.85, 0.85) * (1 - ease(t, 2.15, 3.55))
    drum_return = ease(t, RETURN_ACCENT, RETURN_ACCENT + 0.85)
    upper = (0.37 * drum_return + 0.63 * ease(t, 4.76, 6.67)) * (1 - ease(t, 7.18, 9.90))
    return lower, upper


# Temporary crosswinds near the reveal. These act on whichever airborne grains happen to reach them.
# Each entry gives the time, center, direction, reach along/across the wind, and peak speed.
RIM_CURRENTS = (
    (1.94, -139, 167, 0.55, 0.84, 71, 28, 140),
    (2.42, 147, 162, -0.53, 0.85, 69, 29, 123),
    (5.92, -117, 182, 0.71, 0.71, 78, 33, 148),
    (6.36, 126, 185, -0.83, 0.56, 72, 30, 127),
    (6.88, -75, 256, 0.59, 0.81, 83, 29, 171),
    (7.29, 78, 284, -0.54, 0.84, 73, 28, 152),
)


def wind(position, t, gathering):
    """Mountain airflow with drifting updrafts, crosswind shear, and rolling eddies."""
    x, y, z = position.T
    surface = ridge_height(x)
    above = np.maximum(y - surface, 0)
    lower, upper = gust_push(t - above / 440)
    calm = settling(t)
    gust = 0.22 * (1 - 0.87 * calm) + 0.56 * lower + 0.78 * upper
    low = 1 - ease(above, 9, 110)

    # Different slopes release snow at different moments. The channels lean, wander, and exchange strength.
    shear = np.sin(0.66 * t + y / 113 + z / 107)
    left = -113 + 59 * np.sin(0.87 * t + y / 90) + 0.12 * y + 0.24 * z
    right = 107 + 66 * np.sin(0.73 * t - y / 125 + 2.0) - 0.08 * y - 0.17 * z
    crossing = 67 * np.sin(1.08 * t + z / 92 + y / 128) + 0.11 * y
    billow = (0.65 + 0.35 * np.sin(1.93 * t + z / 52 - y / 140))
    fresh = bell((x - left) / 84) * bell((z + 41) / 128)
    lee = bell((x - right) / 99) * bell((z - 46) / 145)
    crest = bell((x - crossing) / 83) * bell(z / 132)
    rising = 173 * fresh * billow + 185 * lee * (1.30 - billow)
    rising += 100 * crest * (1 - 0.55 * ease(y, 65, 255))
    loft = rising * (gust + 0.27 * gathering) * np.exp(-np.maximum(y, 0) / (219 + 160 * upper))
    # As the updraft lets go, gravity takes over while the grains are still visible.
    loft *= 1 - 0.82 * calm

    sweep = 31 * np.sin(0.56 * t + 0.48) + 47 * shear + 25 * gust
    turn = 1.38 * t + z / 129 - x / 136
    vx = sweep * (1 - 0.68 * calm) + 12 * calm + low * (-0.08 * x + 32 * np.sin(z / 102 + 0.83 * t)
                                                       + 46 * gathering * np.sin(turn))
    vz = (1 - 0.55 * calm) * (37 * np.cos(0.63 * t + x / 93 - y / 121) - 0.34 * z)
    vz += 25 * low * gathering * np.cos(turn)
    slope = np.interp(x, RIDGE_X, RIDGE_SLOPE)
    vy = loft + low * (1 - 0.82 * calm) * (25 + 41 * gathering + 0.72 * slope * vx) - 10 - 8 * calm

    # Overlapping rolls have different scales and travel at different speeds through the gust.
    for scale, strength, speed, phase in ((116, 71, 0.94, 0.4), (61, 52, 1.71, 2.8), (29, 22, 2.54, 5.1)):
        a = (x + 0.34 * z) / scale - speed * t + phase
        b = (y - 0.18 * z) / (0.81 * scale) - 0.72 * speed * t + phase
        amplitude = strength * (0.38 + 0.62 * gust) * (1 - 0.73 * calm)
        vx += amplitude * np.sin(a) * np.cos(b)
        vy -= 0.81 * amplitude * np.cos(a) * np.sin(b)
        vz += 0.39 * amplitude * np.sin(a - b)

    # Brief eddies brush the figure in passing; the same drag and gravity govern their snow.
    for when, cx, cy, ux, uy, span, width, speed in RIM_CURRENTS:
        age = t - when
        if abs(age) >= 0.79:
            continue
        dx = x - cx - 39 * age * ux + 0.16 * z
        dy = y - cy - 39 * age * uy
        along, across = dx * ux + dy * uy, -dx * uy + dy * ux
        pulse = 1 - ease(abs(age), 0.10, 0.79)
        pocket = (1 - 0.85 * calm) * pulse * bell(along / span) * bell(across / width) * bell(z / 116)
        vx += pocket * (speed * ux - 0.38 * dy)
        vy += pocket * (speed * uy + 0.38 * dx)
        vz += pocket * (29 + 38 * np.sin(z / 91 + 2.7 * t))

    return np.column_stack((vx, vy, vz))


def advance(position, velocity, air, dt, drag):
    """Split gravity and quadratic air resistance over a short step, then advance in 3D."""
    half_fall = 0.5 * GRAVITY * dt
    velocity[:, 1] -= half_fall
    relative = velocity - air
    speed = np.sqrt(np.einsum("ij,ij->i", relative, relative))
    velocity[:] = air + relative / (1 + (drag * speed * dt)[:, None])
    velocity[:, 1] -= half_fall
    position += velocity * dt[:, None]


def integrate_snow(t, position, velocity, birth, drag):
    gathering = gathering_wind(t)
    for substep in range(2, -1, -1):
        now = t - substep * STEP
        dt = np.clip(now - birth, 0, STEP)
        advance(position, velocity, wind(position, now, gathering), dt, drag)


def ice_optics(rng, count, facets):
    """Projected aspect and moonlight response of tumbling ice faces."""
    phase = rng.uniform(0, math.tau, count)
    roll = rng.uniform(0, math.tau, count)
    tumble = rng.uniform(2.1, 6.3, count)
    precess = rng.uniform(-2.7, 2.7, count)
    tilt_range = rng.uniform(0.51, 1.02, count)
    polish = facets * rng.uniform(0.21, 1.0, count)

    def at(t, x, y, z):
        tangent = phase + t * precess
        nz = tilt_range * np.cos(roll + t * tumble)
        side = np.sqrt(1 - np.minimum(nz * nz, 1))
        nx, ny = side * np.cos(tangent), side * np.sin(tangent)
        diffuse = abs(nx * MOON[0] + ny * MOON[1] + nz * MOON[2])
        specular = abs(nx * HALF_VECTOR[0] + ny * HALF_VECTOR[1] + nz * HALF_VECTOR[2])

        # The mountain shelters the lee. One still sees faint blue skylight in its shadow.
        shadow = ease(x - 0.35 * z - 0.23 * y, -88, 149) * (1 - ease(y, 31, 315))
        moonlight = (0.92 + 0.08 * ease(-x + 0.3 * z, -141, 174)) * (1 - 0.25 * shadow)
        sheen = 0.29 + 0.59 * diffuse ** 0.75
        highlight = (0.32 * specular ** 8 + 1.36 * specular ** 21) * polish
        return 0.46 + 0.54 * abs(nz), moonlight * (sheen + highlight), specular ** 16

    return at


def math_node(tree, operation, a, b=0):
    node = tree.nodes.new("ShaderNodeMath")
    node.operation = operation
    connect(tree, a, node.inputs[0])
    connect(tree, b, node.inputs[1])
    return node.outputs[0]


def setup():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    scene = bpy.context.scene
    scene.render.engine = "BLENDER_EEVEE"
    scene.eevee.taa_render_samples = 20 if STILLS else 12
    scene.render.resolution_x, scene.render.resolution_y = 576, 640
    scene.eevee.volumetric_samples = 48 if STILLS else 32
    scene.eevee.volumetric_tile_size = "4"
    scene.eevee.use_volume_custom_range = True
    scene.eevee.volumetric_start = 7.95
    scene.eevee.volumetric_end = 12.05
    scene.render.resolution_percentage = 100
    scene.render.film_transparent = True
    scene.render.fps = FPS
    scene.render.image_settings.file_format = "PNG"
    scene.render.image_settings.color_mode = "RGBA"
    scene.render.image_settings.color_depth = "16"
    scene.view_settings.view_transform = "Standard"
    # Reserve two stops of headroom for bright ice. The packer restores exposure in linear light.
    scene.view_settings.exposure = -2.0

    bpy.ops.object.camera_add(location=(0, 0, 10))
    camera = bpy.context.object
    camera.data.type = "ORTHO"
    camera.data.sensor_fit = "VERTICAL"
    camera.data.ortho_scale = HEIGHT * UNITS
    scene.camera = camera

    return scene


def snow_spotlight(scene, name, position, target, color, angle, diffuse, volume):
    light = bpy.data.lights.new(name, "SPOT")
    light.energy = 0
    light.color = color
    light.spot_size = math.radians(angle)
    light.spot_blend = 0.93
    light.shadow_soft_size = 0.36
    light.diffuse_factor = diffuse
    light.volume_factor = volume
    light.specular_factor = 0
    lamp = bpy.data.objects.new(light.name, light)
    lamp.location = point(*position)
    lamp.rotation_euler = (point(*target) - lamp.location).to_track_quat("-Z", "Y").to_euler()
    scene.collection.objects.link(lamp)
    return light


def lights_mesh(scene, name, count, halo=False, faceted=False):
    """Soft-edged points on camera-facing quads, with one visibility value per point."""
    mesh = bpy.data.meshes.new(name)
    mesh.from_pydata([(0, 0, 0)] * (count * 4), [], [(i, i + 1, i + 2, i + 3) for i in range(0, count * 4, 4)])
    uv = mesh.uv_layers.new(name="Light profile")
    uv.uv.foreach_set("vector", np.tile(np.array([0, 0, 1, 0, 1, 1, 0, 1], dtype=np.float32), count))
    visibility = mesh.attributes.new("visibility", "FLOAT", "POINT")
    light_catch = None if halo else mesh.attributes.new("light_catch", "FLOAT", "POINT")
    obj = bpy.data.objects.new(name, mesh)
    scene.collection.objects.link(obj)

    mat = bpy.data.materials.new(name)
    mat.use_nodes = True
    mat.surface_render_method = "BLENDED"
    mesh.materials.append(mat)
    tree = mat.node_tree
    tree.nodes.clear()
    uv_node = tree.nodes.new("ShaderNodeTexCoord")
    distance = tree.nodes.new("ShaderNodeVectorMath")
    distance.operation = "DISTANCE"
    connect(tree, uv_node.outputs["UV"], distance.inputs[0])
    distance.inputs[1].default_value = (0.5, 0.5, 0)
    radius = distance.outputs["Value"]
    if faceted:
        centered = tree.nodes.new("ShaderNodeVectorMath")
        centered.operation = "SUBTRACT"
        connect(tree, uv_node.outputs["UV"], centered.inputs[0])
        centered.inputs[1].default_value = (0.5, 0.5, 0)
        axes = tree.nodes.new("ShaderNodeSeparateXYZ")
        connect(tree, centered.outputs[0], axes.inputs[0])
        x = math_node(tree, "ABSOLUTE", axes.outputs["X"])
        y = math_node(tree, "ABSOLUTE", axes.outputs["Y"])
        outer_edge = math_node(tree, "ADD", math_node(tree, "MULTIPLY", x, 0.58),
                               math_node(tree, "MULTIPLY", y, 0.86))
        radius = math_node(tree, "MAXIMUM", x, outer_edge)

    def profile(width):
        ramp = tree.nodes.new("ShaderNodeMapRange")
        ramp.interpolation_type = "SMOOTHERSTEP"
        ramp.inputs["From Max"].default_value = width
        ramp.inputs["To Min"].default_value = 1.0
        ramp.inputs["To Max"].default_value = 0.0
        connect(tree, radius, ramp.inputs["Value"])
        return ramp.outputs["Result"]

    shape = profile(0.48)
    if halo:
        shape = math_node(tree, "ADD", profile(0.155), math_node(tree, "MULTIPLY", shape, 0.064))
    elif faceted:
        shape = math_node(tree, "MINIMUM", 1, math_node(tree, "MULTIPLY", shape, 1.9))
    alpha = tree.nodes.new("ShaderNodeAttribute")
    alpha.attribute_name = "visibility"
    grain = tree.nodes.new("ShaderNodeEmission")
    grain.inputs["Color"].default_value = (0.48, 0.72, 1.0, 1)
    lit_grain = grain.outputs[0]
    if not halo:
        # The thin ice quads transmit light from behind. Their existing emission keeps the quiet snow visible.
        ice = tree.nodes.new("ShaderNodeBsdfTranslucent")
        response = tree.nodes.new("ShaderNodeAttribute")
        response.attribute_name = "light_catch"
        transmission = tree.nodes.new("ShaderNodeVectorMath")
        transmission.operation = "SCALE"
        transmission.inputs[0].default_value = (0.78, 0.88, 1.0)
        boost = tree.nodes.new("ShaderNodeMath")
        boost.operation = "MULTIPLY_ADD"
        boost.inputs[1].default_value = 8.0
        boost.inputs[2].default_value = 1.0
        connect(tree, response.outputs["Fac"], boost.inputs[0])
        connect(tree, boost.outputs[0], transmission.inputs["Scale"])
        connect(tree, transmission.outputs["Vector"], ice.inputs["Color"])
        combined = tree.nodes.new("ShaderNodeAddShader")
        connect(tree, lit_grain, combined.inputs[0])
        connect(tree, ice.outputs[0], combined.inputs[1])
        lit_grain = combined.outputs[0]
    mix = tree.nodes.new("ShaderNodeMixShader")
    connect(tree, math_node(tree, "MULTIPLY", shape, alpha.outputs["Fac"]), mix.inputs[0])
    connect(tree, tree.nodes.new("ShaderNodeBsdfTransparent").outputs[0], mix.inputs[1])
    connect(tree, lit_grain, mix.inputs[2])
    connect(tree, mix.outputs[0], tree.nodes.new("ShaderNodeOutputMaterial").inputs["Surface"])

    corners = np.array([[-1, -1], [1, -1], [1, 1], [-1, 1]], dtype=np.float32)

    def draw(x, y, z, length, width, theta, strength, t=0, facet=None):
        if light_catch is not None:
            crest = vowel_highlight(t)
            catch = np.zeros(count)
            if crest > 0:
                moving = (strength > 0.005) & (facet > 0.08)
                distance = rim_distance_squared(x[moving], y[moving])
                rim = 1 - ease(distance, 6 ** 2, 22 ** 2)
                aligned = crest * facet[moving]
                # A well-aligned facet flashes at the grain's own size as it crosses the rim light.
                flash = ease(aligned, 0.50, 0.92) * ease(strength[moving], 0.018, 0.072)
                catch[moving] = rim * (aligned + 4.0 * flash)
            light_catch.data.foreach_set("value", np.repeat(catch, 4).astype(np.float32))
        along = np.column_stack((np.cos(theta), np.sin(theta))) * length[:, None]
        across = np.column_stack((-np.sin(theta), np.cos(theta))) * width[:, None]
        center = np.column_stack((x, y)) + np.array(point(0, 0, 0)[:2]) / UNITS
        vertices = np.empty((count, 4, 3), dtype=np.float32)
        vertices[:, :, :2] = (center[:, None] + along[:, None] * corners[:, :1]
                              + across[:, None] * corners[:, 1:]) * UNITS
        vertices[:, :, 2] = z[:, None] * UNITS
        mesh.vertices.foreach_set("co", vertices.ravel())
        visibility.data.foreach_set("value", np.repeat(strength, 4).astype(np.float32))
        mesh.update()

    return draw


def emission_times(count, rng):
    """Feed the wind from a broad bed of snow through both gusts and the lull."""
    grid = np.linspace(START, END, round((END - START) * 240) + 1)
    lower, upper = gust_push(grid)
    feed = (0.53 + 0.46 * lower + 0.68 * upper + 0.32 * gathering_wind(grid))
    feed *= (0.65 + 0.35 * ease(grid, -6.95, -4.30)) * (1 - 0.90 * settling(grid))
    cdf = np.cumsum(feed)
    samples = (np.arange(count) + rng.uniform(0, 1, count)) / count * cdf[-1]
    birth = np.interp(samples, cdf, grid)
    rng.shuffle(birth)
    return birth


def ice(scene):
    rng = np.random.default_rng(147)

    def snow_layer(depth, count, size, opacity, inertia, faceted=False):
        birth = emission_times(count, rng)
        high = birth >= GUSTS[1][0]
        start, _, hold, _, _ = np.array(GUSTS)[high.astype(int)].T
        loose = (birth < start + 0.57) | (birth > hold + 0.29) | (rng.random(count) < 0.055)
        lifetime = rng.uniform(1.68, 3.55, count) + 0.38 * high
        radius = np.exp(rng.uniform(np.log(size[0]), np.log(size[1]), count))
        terminal = (18 + 105 * inertia + 13 * radius) * rng.uniform(0.75, 1.22, count)
        drag = GRAVITY / terminal ** 2
        shutter = rng.uniform(0.0019, 0.0054, count)
        shade = rng.uniform(0.36, 1.0, count)
        optics = ice_optics(rng, count, 1.0 if faceted else 0.38)

        side = rng.choice((-1, 1), count)
        distance = np.clip(rng.normal(126, 61, count), 13, 247)
        x = side * np.where(loose, rng.uniform(23, 258, count), distance)
        y = ridge_height(x) + np.where(loose, rng.uniform(8, 56, count), rng.uniform(-4, 18, count))
        z = depth + rng.uniform(-48, 48, count)
        position = np.column_stack((x, y, z))
        sweep = rng.uniform(-53, 62, count)
        lift = np.where(loose, rng.uniform(-16, 36, count), rng.uniform(7, 53, count))
        velocity = np.column_stack((sweep, lift, rng.uniform(-49, 41, count)))
        draw = lights_mesh(scene, f"Snow grains at depth {depth}", count, faceted=faceted)

        def update(t):
            integrate_snow(t, position, velocity, birth, drag)
            x, y, z = position.T
            dx, dy, _ = velocity.T
            age = t - birth
            visibility = ease(age, 0, 0.17) * (1 - ease(age / lifetime, 0.46, 1))
            fade_in = ease(t, -DRUM_LEAD, -DRUM_LEAD + 0.7)
            exposed = (1 - ease(y, 415, 483)) * ease(y - ridge_height(x), -12, 2)
            edges = (1 - ease(abs(x), 240, 329)) * (1 - ease(abs(z), 133, 193))
            aspect, moon, facet = optics(t, x, y, z)
            strength = opacity * shade * visibility * exposed * edges * moon
            strength *= fade_in * snow_cooldown(t)
            strength *= np.where(loose, 0.71, 1.0)
            apparent = radius * (1 + np.clip(z, -170, 180) / 690)
            half_width = apparent * aspect
            half_length = apparent + np.minimum(1.16 if faceted else 0.86, np.hypot(dx, dy) * shutter)
            draw(x, y, z, half_length, half_width, np.arctan2(dy, dx), np.minimum(strength, 0.95), t, facet)

        return update

    # A dense bed of fine snow carries the gust. The fewer, heavier grains are easier to follow.
    return (
        snow_layer(-91, 6100, (0.24, 0.71), 0.45, 0.11),
        snow_layer(-15, 5100, (0.42, 1.08), 0.66, 0.17),
        snow_layer(86, 580, (0.71, 1.67), 0.77, 0.24, faceted=True),
    )


def windborne_snow(scene, name, depth, count, seed):
    """Continuous fine snow lifted from the ridge and carried through the full wind field."""
    rng = np.random.default_rng(seed)
    birth = emission_times(count, rng)
    side = rng.choice((-1, 1), count)
    x = side * np.clip(rng.normal(124, 76, count), 9, 281)
    spread = 0.47 + 0.53 * np.sin(birth * 1.24 + side * 0.88) ** 2
    x += side * (spread - 0.65) * rng.uniform(8, 43, count)
    y = ridge_height(x) + rng.uniform(-5, 33, count)
    z = depth + rng.uniform(-80, 80, count)
    position = np.column_stack((x, y, z))
    sweep = rng.uniform(-43, 48, count)
    lift = rng.uniform(-9, 36, count)
    velocity = np.column_stack((sweep, lift, rng.uniform(-43, 39, count)))
    lifespan = rng.uniform(2.55, 6.15, count)
    grain = np.clip(rng.lognormal(-0.95, 0.52, count), 0.18, 1.12)
    terminal = (14 + 22 * grain) * rng.uniform(0.70, 1.27, count)
    drag = GRAVITY / terminal ** 2
    shade = rng.uniform(0.29, 1.0, count) ** 1.18
    exposure = rng.uniform(0.0026, 0.0053, count)
    optics = ice_optics(rng, count, 0.43)
    draw = lights_mesh(scene, name, count)

    def update(t):
        integrate_snow(t, position, velocity, birth, drag)

        x, y, z = position.T
        dx, dy, _ = velocity.T
        age = t - birth
        life = ease(age, 0, 0.39) * (1 - ease(age / lifespan, 0.58, 1))
        edge = ease(y - ridge_height(x), -11, 6) * (1 - ease(y, 382, 482)) * (1 - ease(abs(x), 246, 327))
        fade_in = ease(t, -DRUM_LEAD, -DRUM_LEAD + 0.75)
        aspect, moon, facet = optics(t, x, y, z)
        strength = 0.90 * shade * life * edge * moon
        strength *= fade_in * snow_cooldown(t)
        apparent = grain * (1 + np.clip(z, -170, 180) / 720)
        width = apparent * aspect
        length = apparent + np.minimum(1.25, np.hypot(dx, dy) * exposure)
        draw(x, y, z, length, width, np.arctan2(dy, dx), np.minimum(strength, 0.95), t, facet)

    return update


def glints(scene):
    # Anchors on the painted shoulders, hair, topknot and third eye. Each keeps its own slow blink.
    ridge = [(309, 499), (706, 479), (348, 394), (687, 413), (417, 358), (659, 374),
             (401, 319), (607, 276), (418, 224), (590, 231), (456, 177), (482, 123), (512.4, 221.0)]
    star_image = bpy.data.images.load(str(Path("shared/chant-assets/kailash-stars.png").resolve()))
    w, h = star_image.size
    flat = np.empty(w * h * 4, dtype=np.float32)
    star_image.pixels.foreach_get(flat)
    blue = flat.reshape(h, w, 4)[::-1, :, 2]
    sky = []
    x0, y0 = ORIGIN
    crop = blue[y0 + 18:y0 + HEIGHT - 18, x0 + 18:x0 + WIDTH - 18]
    for index in np.argsort(crop, axis=None)[-1900:][::-1]:
        row, column = np.unravel_index(index, crop.shape)
        x, y = x0 + 18 + column, y0 + 18 + row
        if all((x - a) ** 2 + (y - b) ** 2 > 29 ** 2 for a, b in ridge + sky):
            sky.append((x, y))
        if len(sky) == 54:
            break
    coordinates = np.array(ridge + sky)
    count = len(coordinates)
    x = coordinates[:, 0] - SUMMIT[0]
    y = SUMMIT[1] - coordinates[:, 1]
    rng = np.random.default_rng(9)
    phase = rng.uniform(0, math.tau, count)
    pace = rng.uniform(0.17, 0.31, count)
    size = rng.uniform(5, 7.8, count)
    anchor = np.arange(count) < len(ridge)
    eye = np.arange(count) == len(ridge) - 1
    ceiling = np.where(anchor, 0.49, 0.32)
    draw = lights_mesh(scene, "Slow glints in the stars and along Shiva’s painted outline", count, halo=True)

    def update(t):
        low = (1 - ease(y, 245, 337)) * ease(t, 0.92, 2.0) * (1 - ease(t, 2.31, 4.18))
        high = ease(t - np.maximum(0, y - 120) / 590, 5.14, 6.72) * (1 - ease(t, 7.40, 10.70))
        pulse = 0.5 + 0.5 * np.sin(math.tau * t * pace + phase)
        lit = ceiling * np.maximum(low * 0.85, high) * (0.20 + 0.80 * ease(pulse, 0.36, 1.0))
        eye_light = 0.39 * ease(t, 6.08, 6.84) * (1 - ease(t, 7.35, 8.83))
        draw(x, y, np.full(count, 142), size, size, np.zeros(count), np.where(eye, eye_light, lit))

    return update


scene = setup()
RIDGE_X, RIDGE_Y, RIDGE_SLOPE = ridge_profile()
volume = airborne_snow((0, 0, 0), (3.9, 4.3, 1.95), point(0, 0, 0))
moon = snow_spotlight(scene, "Moonlight behind Kailash", (77, -92, -181), (-42, 136, 31),
                      (0.14, 0.45, 1.0), 84, 0.72, 1.0)
rim_light = snow_spotlight(scene, "Blue light across Shiva's outline", (-72, 80, -155), (42, 250, 40),
                           (0.028, 0.25, 1.0), 74, 1.0, 0.15)


def storm_atmosphere(t):
    lower, upper = gust_push(t)
    opening = ease(t, -7.0, -4.45)
    release = 1 - ease(t, 7.60, END - 0.25)
    swells = 0.69 * lower + upper + 0.26 * gathering_wind(t)
    amount = opening * release * (0.20 + 0.55 * swells)
    volume(t * 1.08, amount, 0.59 + 0.63 * swells)
    moon.energy = 148 * moonlight_during_reveal(t)
    rim_light.energy = 630 * vowel_highlight(t)


layers = (storm_atmosphere, windborne_snow(scene, "Fine powder behind the ridge", -61, 18600, 33),
          windborne_snow(scene, "Fine snow crossing the summit", 49, 14800, 88), *ice(scene), glints(scene))
samples = {-6.6, -5.5, -3.4, -1.4, -0.3, 0.7, 1.3, 1.95, 2.5, 3.7, 4.7, 5.8, 6.72, 7.5, 8.8, 10.5}
checkpoints = {round((t + DRUM_LEAD) * FPS) for t in samples}
OUT.mkdir(parents=True, exist_ok=True)
for frame in range(round((START + DRUM_LEAD) * FPS), FRAMES):
    t = frame / FPS - DRUM_LEAD
    for update in layers:
        update(t)
    if frame < 0 or (STILLS and frame not in checkpoints):
        continue
    scene.frame_set(frame)
    scene.render.filepath = str(OUT / f"{frame:03d}.hdr.png")
    bpy.ops.render.render(write_still=True)
