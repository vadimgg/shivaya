"""Build the continuous airborne snow layer shared by the close-up and Kailash renders."""

import math

import bpy

def connect(tree, value, socket):
    if isinstance(value, bpy.types.NodeSocket):
        tree.links.new(value, socket)
    else:
        socket.default_value = value


def airborne_snow(center, extent, summit, scale=1.0):
    """Use overlapping sheets of 3D snow density with different directions and speeds."""
    bpy.ops.mesh.primitive_cube_add(size=2, location=center)
    air = bpy.context.object
    air.name = "Airborne snow · continuous volume"
    air.scale = extent
    coordinates = bpy.data.objects.new("Storm coordinates at the summit", None)
    bpy.context.scene.collection.objects.link(coordinates)
    coordinates.location = summit

    material = bpy.data.materials.new("Layered airborne snow in moonlight")
    material.use_nodes = True
    air.data.materials.append(material)
    tree = material.node_tree
    tree.nodes.clear()

    def math_op(operation, a, b=0):
        node = tree.nodes.new("ShaderNodeMath")
        node.operation = operation
        connect(tree, a, node.inputs[0])
        connect(tree, b, node.inputs[1])
        return node.outputs[0]

    def vec(operation, a, b):
        node = tree.nodes.new("ShaderNodeVectorMath")
        node.operation = operation
        connect(tree, a, node.inputs[0])
        connect(tree, b, node.inputs[1])
        return node.outputs["Value" if operation == "DOT_PRODUCT" else "Vector"]

    def xyz(x, y, z):
        node = tree.nodes.new("ShaderNodeCombineXYZ")
        for value, socket in zip((x, y, z), node.inputs):
            connect(tree, value, socket)
        return node.outputs[0]

    def ramp(value, start, end):
        node = tree.nodes.new("ShaderNodeMapRange")
        node.interpolation_type = "SMOOTHERSTEP"
        node.inputs["From Min"].default_value = start
        node.inputs["From Max"].default_value = end
        connect(tree, value, node.inputs["Value"])
        return node.outputs["Result"]

    def noise(vector, detail):
        node = tree.nodes.new("ShaderNodeTexNoise")
        node.inputs["Scale"].default_value = 1
        node.inputs["Detail"].default_value = detail
        node.inputs["Roughness"].default_value = 0.62
        connect(tree, vector, node.inputs["Vector"])
        return node.outputs["Fac"]

    def bell(value, width):
        q = math_op("DIVIDE", value, width)
        return math_op("EXPONENT", math_op("MULTIPLY", -0.5, math_op("MULTIPLY", q, q)))

    def control(label):
        node = tree.nodes.new("ShaderNodeValue")
        node.label = label
        return node.outputs[0]

    tex = tree.nodes.new("ShaderNodeTexCoord")
    tex.object = coordinates
    world = vec("MULTIPLY", tex.outputs["Object"], (scale,) * 3)
    y = vec("DOT_PRODUCT", world, (0, 1, 0))
    z = vec("DOT_PRODUCT", world, (0, 0, 1))
    time = control("Flow time")
    drive = control("Airborne snow")
    swell = control("Density of wind bands")
    x = vec("DOT_PRODUCT", world, (1, 0, 0))
    horizon = math_op("ADD", 0.35, math_op("MULTIPLY", 0.65,
                                             bell(math_op("ADD", y, 0.17), 1.65)))
    mountain = math_op("MULTIPLY", bell(x, 2.1), bell(math_op("SUBTRACT", y, 0.45), 0.78))
    base_flow = vec("ADD", vec("MULTIPLY", world, (0.94, 1.25, 0.65)),
                    xyz(math_op("MULTIPLY", time, -0.66), math_op("MULTIPLY", time, 0.24), 0))
    base = math_op("ADD", 0.11, math_op("MULTIPLY", 0.76, ramp(noise(base_flow, 3.0), 0.21, 0.75)))
    density = math_op("MULTIPLY", 0.093, base)

    # Wind shear moves sub-bands together and across each other. Their noise fields have no ends in view.
    for angle, speed, depth, height, seed, weight in (
        (0.48, 0.86, -0.61, 0.28, 3.6, 0.88),
        (-0.19, -0.67, 0.47, -0.44, 8.9, 0.64),
        (0.59, 1.35, 0.18, 1.24, 13.4, 0.52),
    ):
        c, s = math.cos(angle), math.sin(angle)
        along = vec("DOT_PRODUCT", world, (c, s, 0))
        cross = vec("DOT_PRODUCT", world, (-s, c, 0))
        along = math_op("SUBTRACT", along, math_op("MULTIPLY", speed, time))
        cross = math_op("ADD", cross, math_op("MULTIPLY", 0.31, math_op("SINE", math_op("ADD", seed, math_op("MULTIPLY", 0.93, time)))))
        roll = noise(vec("ADD", vec("MULTIPLY", xyz(along, cross, z), (1.05, 1.78, 1.12)), (seed, 1.7, 3.7)), 2.6)
        warped = math_op("ADD", cross, math_op("MULTIPLY", math_op("SUBTRACT", roll, 0.50), 1.14))
        fibres = noise(vec("ADD", vec("MULTIPLY", xyz(along, warped, z), (1.4, 15.2, 3.9)), (seed * 2, 0.83, 2.11)), 2.7)
        streaks = ramp(fibres, 0.43, 0.78)
        envelope = bell(math_op("SUBTRACT", warped, height), 0.54)
        sheet = math_op("MULTIPLY", envelope, bell(math_op("SUBTRACT", z, depth), 0.74))
        sheet = math_op("MULTIPLY", sheet, math_op("MULTIPLY", streaks, ramp(roll, 0.23, 0.74)))
        density = math_op("ADD", density, math_op("MULTIPLY", weight, math_op("MULTIPLY", sheet, swell)))

    density = math_op("MULTIPLY", density, math_op("MULTIPLY", horizon, math_op("ADD", 0.74, math_op("MULTIPLY", 0.83, mountain))))
    density = math_op("MULTIPLY", density, math_op("MULTIPLY", drive, bell(z, 1.6)))
    volume = tree.nodes.new("ShaderNodeVolumePrincipled")
    volume.inputs["Color"].default_value = (0.46, 0.63, 0.82, 1)
    volume.inputs["Anisotropy"].default_value = 0.36
    volume.inputs["Emission Color"].default_value = (0.17, 0.42, 0.86, 1)
    connect(tree, math_op("MULTIPLY", density, 0.24), volume.inputs["Density"])
    connect(tree, math_op("MULTIPLY", density, 0.27), volume.inputs["Emission Strength"])
    connect(tree, volume.outputs[0], tree.nodes.new("ShaderNodeOutputMaterial").inputs["Volume"])

    def update(seconds, amount, band_strength, frame=None):
        time.default_value = seconds
        drive.default_value = amount
        swell.default_value = band_strength
        if frame is not None:
            for socket in (time, drive, swell):
                socket.keyframe_insert(data_path="default_value", frame=frame)

    return update
