"""An editable Blender snow current. Run from the repository root to render a standalone study.

    blender -b --python-exit-code 1 --python tools/shiva_snow_current.py
"""

import math
import os
from pathlib import Path
import sys

import bpy

sys.path.insert(0, str(Path(__file__).resolve().parent))
from shiva_snow_volume import airborne_snow, connect


def flake_source():
    mesh = bpy.data.meshes.new("Snow grain")
    mesh.from_pydata([(-1, -1, 0), (1, -1, 0), (1, 1, 0), (-1, 1, 0)], [], [(0, 1, 2, 3)])
    for loop, uv in zip(mesh.uv_layers.new().uv, ((0, 0), (1, 0), (1, 1), (0, 1))):
        loop.vector = uv
    shape = bpy.data.objects.new("Snow grain source", mesh)
    bpy.context.scene.collection.objects.link(shape)
    shape.hide_render = True
    shape.hide_set(True)

    material = bpy.data.materials.new("Moonlit ice")
    material.use_nodes = True
    material.surface_render_method = "BLENDED"
    mesh.materials.append(material)
    tree = material.node_tree
    tree.nodes.clear()
    uv = tree.nodes.new("ShaderNodeTexCoord")
    distance = tree.nodes.new("ShaderNodeVectorMath")
    distance.operation = "DISTANCE"
    connect(tree, uv.outputs["UV"], distance.inputs[0])
    distance.inputs[1].default_value = (0.50, 0.50, 0)
    profile = tree.nodes.new("ShaderNodeMapRange")
    profile.interpolation_type = "SMOOTHERSTEP"
    profile.inputs["From Max"].default_value = 0.50
    profile.inputs["To Min"].default_value = 1
    profile.inputs["To Max"].default_value = 0
    connect(tree, distance.outputs["Value"], profile.inputs["Value"])
    light = tree.nodes.new("ShaderNodeAttribute")
    light.attribute_name = "snow_light"
    alpha = tree.nodes.new("ShaderNodeMath")
    alpha.operation = "MULTIPLY"
    connect(tree, light.outputs["Fac"], alpha.inputs[0])
    connect(tree, profile.outputs["Result"], alpha.inputs[1])
    emission = tree.nodes.new("ShaderNodeEmission")
    emission.inputs["Color"].default_value = (0.48, 0.72, 1, 1)
    blend = tree.nodes.new("ShaderNodeMixShader")
    connect(tree, alpha.outputs[0], blend.inputs[0])
    connect(tree, tree.nodes.new("ShaderNodeBsdfTransparent").outputs[0], blend.inputs[1])
    connect(tree, emission.outputs[0], blend.inputs[2])
    connect(tree, blend.outputs[0], tree.nodes.new("ShaderNodeOutputMaterial").inputs["Surface"])
    return shape


def current_nodes():
    group = bpy.data.node_groups.new("Snow along an editable wind path", "GeometryNodeTree")
    group.interface.new_socket(name="Geometry", in_out="INPUT", socket_type="NodeSocketGeometry")
    group.interface.new_socket(name="Geometry", in_out="OUTPUT", socket_type="NodeSocketGeometry")
    sockets = {}
    for name, kind, value, minimum, maximum in (
        ("Grains", "Int", 19000, 1, 100000), ("Start", "Float", 0.22, -30, 100),
        ("Speed", "Float", 0.36, 0.02, 2), ("Spread", "Float", 0.54, 0.01, 4),
        ("Flake size", "Float", 0.017, 0.0003, 0.2), ("Light", "Float", 0.78, 0, 1),
        ("Seed", "Int", 51, 0, 9999),
    ):
        socket = group.interface.new_socket(name=name, in_out="INPUT", socket_type=f"NodeSocket{kind}")
        socket.default_value, socket.min_value, socket.max_value = value, minimum, maximum
        sockets[name] = socket.identifier

    columns = {}

    def node(kind, title, column):
        item = group.nodes.new(kind)
        item.label = title
        row = columns.get(column, 0)
        item.location = (column * 205, -row * 178)
        columns[column] = row + 1
        return item

    def math_op(operation, a, b=0, column=2):
        item = node("ShaderNodeMath", "", column)
        item.operation = operation
        connect(group, a, item.inputs[0])
        connect(group, b, item.inputs[1])
        return item.outputs[0]

    def vector_op(operation, a, b=0, column=5):
        item = node("ShaderNodeVectorMath", "", column)
        item.operation = operation
        connect(group, a, item.inputs[0])
        connect(group, b, item.inputs["Scale" if operation == "SCALE" else "Vector_001"])
        return item.outputs["Vector"]

    def combine(x, y, z, column):
        item = node("ShaderNodeCombineXYZ", "", column)
        for value, socket in zip((x, y, z), item.inputs):
            connect(group, value, socket)
        return item.outputs[0]

    def ease(value, lo, hi, column=4):
        item = node("ShaderNodeMapRange", "", column)
        item.interpolation_type = "SMOOTHSTEP"
        connect(group, value, item.inputs["Value"])
        item.inputs["From Min"].default_value = lo
        item.inputs["From Max"].default_value = hi
        return item.outputs["Result"]

    inputs = node("NodeGroupInput", "Wind path and particle settings", 0).outputs
    index = node("GeometryNodeInputIndex", "One seed per snow grain", 0).outputs[0]

    def random(lo, hi, seed):
        item = node("FunctionNodeRandomValue", "", 1)
        item.data_type = "FLOAT"
        item.inputs[2].default_value = lo
        item.inputs[3].default_value = hi
        connect(group, index, item.inputs["ID"])
        connect(group, math_op("ADD", inputs["Seed"], seed, 0), item.inputs["Seed"])
        return item.outputs[1]

    clock = node("GeometryNodeInputSceneTime", "Continuous wind", 0).outputs["Seconds"]
    age = math_op("SUBTRACT", clock, inputs["Start"], 1)
    travel = math_op("MULTIPLY", math_op("MULTIPLY", age, inputs["Speed"], 2), random(0.76, 1.23, 11), 3)
    progress = math_op("ADD", travel, random(-0.87, 0.01, 19), 3)
    sample = node("GeometryNodeSampleCurve", "Air follows the drawn path", 4)
    sample.mode = "FACTOR"
    connect(group, inputs["Geometry"], sample.inputs["Curves"])
    connect(group, progress, sample.inputs["Factor"])
    core = sample.outputs["Position"]
    tangent = sample.outputs["Tangent"]
    normal = vector_op("CROSS_PRODUCT", (0, 0, 1), tangent)

    # Many fine grains form the illuminated core. A few leave it and weave through much wider air.
    radius = random(-1, 1, 23)
    body = math_op("MULTIPLY", radius, math_op("ABSOLUTE", radius, column=3), 4)
    phase = math_op("ADD", math_op("MULTIPLY", progress, 22.0, 4), math_op("MULTIPLY", clock, -3.2, 3), 5)
    curl = math_op("MULTIPLY", math_op("SINE", math_op("ADD", phase, random(0, math.tau, 29), 5), column=5), 0.12, 6)
    peel = math_op("MULTIPLY", body, math_op("ADD", 0.80, math_op("MULTIPLY", ease(progress, 0.22, 0.96), 1.32, 5), 6), 6)
    filament = math_op("MULTIPLY", math_op("SINE", phase, column=5), 0.26, 6)
    split = math_op("LESS_THAN", random(0, 1, 71), 0.23, 5)
    split = math_op("MULTIPLY", split, math_op("MULTIPLY", ease(progress, 0.15, 0.76), -0.78, 6), 7)
    sway = math_op("ADD", math_op("ADD", filament, split, 7), curl, 7)
    lateral = math_op("MULTIPLY", math_op("ADD", peel, sway, 8), inputs["Spread"], 8)
    depth = math_op("MULTIPLY", inputs["Spread"], random(-1.10, 1.10, 37), 4)
    position = vector_op("ADD", core, vector_op("SCALE", normal, lateral, 8), 9)
    position = vector_op("ADD", position, combine(0, 0, depth, 8), 9)

    points = node("GeometryNodeMeshLine", "Grains emitted throughout the gust", 2)
    connect(group, inputs["Grains"], points.inputs["Count"])
    move = node("GeometryNodeSetPosition", "Position each grain in the flow", 10)
    connect(group, points.outputs["Mesh"], move.inputs["Geometry"])
    connect(group, position, move.inputs["Position"])
    enter = ease(progress, 0.004, 0.17)
    leave = math_op("SUBTRACT", 1, ease(progress, 0.70, 0.998), 5)
    life = math_op("MULTIPLY", enter, leave, 6)
    pockets = node("ShaderNodeTexNoise", "Rolling pockets of dense and sparse snow", 6)
    connect(group, combine(math_op("SUBTRACT", math_op("MULTIPLY", progress, 13, 4),
                                   math_op("MULTIPLY", clock, 1.65, 3), 5),
                           math_op("MULTIPLY", body, 0.89, 5), random(-0.32, 0.32, 101), 5),
            pockets.inputs["Vector"])
    pockets.inputs["Scale"].default_value = 1
    pockets.inputs["Detail"].default_value = 2
    patch = math_op("ADD", 0.22, math_op("MULTIPLY", ease(pockets.outputs["Fac"], 0.27, 0.73, 7), 0.78, 8), 8)
    glint = math_op("SINE", math_op("ADD", math_op("MULTIPLY", clock, random(2.8, 9.4, 67), 3),
                                               random(0, math.tau, 83), 4), column=5)
    brightness = math_op("ADD", 0.29, math_op("MULTIPLY", 0.71, math_op("POWER", math_op("ABSOLUTE", glint, column=6), 4, 7), 7), 8)
    brightness = math_op("MULTIPLY", brightness, math_op("MULTIPLY", patch, random(0.33, 1.0, 47), 8), 9)
    brightness = math_op("MULTIPLY", brightness, math_op("MULTIPLY", life, inputs["Light"], 8), 9)
    attribute = node("GeometryNodeStoreNamedAttribute", "Grains catch and lose moonlight as they turn", 11)
    attribute.data_type = "FLOAT"
    attribute.domain = "POINT"
    attribute.inputs["Name"].default_value = "snow_light"
    connect(group, move.outputs["Geometry"], attribute.inputs["Geometry"])
    connect(group, brightness, attribute.inputs["Value"])

    grain_size = math_op("ADD", 0.25, math_op("MULTIPLY", 2.64, math_op("POWER", random(0, 1, 61), 6.85, 5), 6), 7)
    grain_size = math_op("MULTIPLY", inputs["Flake size"], grain_size, 8)
    grain_size = math_op("MULTIPLY", grain_size, ease(life, 0.0, 0.12, 8), 9)
    stretch = math_op("MULTIPLY", grain_size, random(1.1, 2.7, 97), 9)
    rotation = node("FunctionNodeAlignRotationToVector", "Spread the short streaks along the wind", 10)
    rotation.axis = "X"
    connect(group, tangent, rotation.inputs["Vector"])
    source = node("GeometryNodeObjectInfo", "Moonlit grain", 10)
    source.inputs["Object"].default_value = flake_source()
    instances = node("GeometryNodeInstanceOnPoints", "Fine grains, flakes and occasional brighter ice", 12)
    connect(group, attribute.outputs["Geometry"], instances.inputs["Points"])
    connect(group, math_op("GREATER_THAN", life, 0.004, 10), instances.inputs["Selection"])
    connect(group, source.outputs["Geometry"], instances.inputs["Instance"])
    connect(group, rotation.outputs["Rotation"], instances.inputs["Rotation"])
    connect(group, combine(stretch, grain_size, grain_size, 11), instances.inputs["Scale"])
    realize = node("GeometryNodeRealizeInstances", "Carry the grain's light into the render", 13)
    connect(group, instances.outputs["Instances"], realize.inputs["Geometry"])
    connect(group, realize.outputs["Geometry"], node("NodeGroupOutput", "Snow current", 14).inputs["Geometry"])
    return group, sockets


def add_current(scene, group, sockets, name, knots, settings):
    curve = bpy.data.curves.new(name, "CURVE")
    curve.dimensions = "3D"
    curve.resolution_u = 32
    spline = curve.splines.new("BEZIER")
    spline.bezier_points.add(len(knots) - 1)
    for control, coordinate in zip(spline.bezier_points, knots):
        control.co = coordinate
        control.handle_left_type = control.handle_right_type = "AUTO"
    obj = bpy.data.objects.new(name, curve)
    scene.collection.objects.link(obj)
    modifier = obj.modifiers.new("Wind and snow", "NODES")
    modifier.node_group = group
    for label, value in settings.items():
        modifier[sockets[label]] = value
    return obj


def study():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    scene = bpy.context.scene
    scene.render.engine = "BLENDER_EEVEE"
    scene.eevee.taa_render_samples = 12
    scene.eevee.volumetric_samples = 38
    scene.eevee.volumetric_tile_size = "4"
    scene.eevee.use_volume_custom_range = True
    scene.eevee.volumetric_start = 9.6
    scene.eevee.volumetric_end = 14.4
    scene.render.resolution_x, scene.render.resolution_y = 960, 600
    scene.render.fps = 30
    scene.render.film_transparent = True
    scene.render.image_settings.file_format = "PNG"
    scene.render.image_settings.color_mode = "RGBA"
    scene.render.image_settings.color_depth = "16"
    scene.view_settings.view_transform = "Standard"
    scene.frame_end = 156
    bpy.ops.object.camera_add(location=(0, 0, 12))
    camera = bpy.context.object
    camera.data.type = "ORTHO"
    camera.data.ortho_scale = 11
    scene.camera = camera

    group, sockets = current_nodes()
    knots = [(-7.9, -3.1, -0.13), (-4.7, -1.84, 0.12), (-2.8, -1.48, 0.06),
             (-0.62, -0.1, 0.31), (1.62, 0.48, 0.02), (4.18, 1.96, 0.22), (7.85, 3.14, -0.12)]
    current = add_current(scene, group, sockets, "Snow current · edit this curve", knots,
                          {"Grains": 23500, "Spread": 1.23, "Flake size": 0.0125, "Light": 0.42})
    add_current(scene, group, sockets, "Loose flakes crossing the current",
                [(8, -1.6, 0.9), (4.1, -0.7, 0.86), (0, 0.22, 1.2), (-4, 1.2, 0.7), (-8, 2.1, 1.1)],
                {"Grains": 8300, "Start": -1.15, "Speed": 0.28, "Spread": 2.52,
                 "Flake size": 0.012, "Light": 0.52, "Seed": 132})
    volume = airborne_snow((0, 0, 0), (6.2, 4.3, 2.2), (0, -1.0, 0), scale=0.6)
    for frame, power, strength in ((1, 0.18, 0.60), (30, 0.48, 0.94), (72, 1.30, 1.52),
                                   (107, 0.99, 1.35), (156, 0.22, 0.61)):
        volume(frame / 30 * 1.35, power, strength, frame=frame)
    bpy.context.view_layer.objects.active = current
    bpy.ops.object.select_all(action="DESELECT")
    current.select_set(True)
    output = Path("build/artwork/shiva-snow-current-layered").resolve()
    frames = output / "frames"
    frames.mkdir(parents=True, exist_ok=True)
    scene.render.filepath = str(frames) + "/"
    scene.frame_set(67)
    bpy.context.preferences.filepaths.save_version = 0
    bpy.ops.wm.save_as_mainfile(filepath=str(output / "snow-current.blend"))
    if os.environ.get("SHIVA_CURRENT_STILL") == "1":
        scene.render.filepath = str(output / "current-test.png")
        bpy.ops.render.render(write_still=True)
    else:
        bpy.ops.render.render(animation=True)


if __name__ == "__main__":
    study()
