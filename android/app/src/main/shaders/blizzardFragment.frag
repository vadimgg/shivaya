#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require
// Kailash's blizzard over the two skies (iOS: BlizzardOverlay's AVPlayerLayer under BlizzardWeather's mask, with
// Blizzard.metal's blizzardFeather), in GLSL ES 3.00. The movie (tools/blizzard_android.py) holds its colour,
// premultiplied as iOS's movie holds it, in its left half and its alpha as grey in its right: the frame is drawn
// aspect-filling the view and put back together, premultiplied, as the view's translucent frames are (SkyView).
precision highp float;
precision highp int;

uniform samplerExternalOES movie;
uniform mat4 transform;      // SurfaceTexture's: the frame's coordinates (0 at its bottom left) to the texture's
uniform vec2 size;           // the view (px)
uniform vec2 frame;          // one half of the movie (px)
uniform float entrance;
uniform float departure;
out vec4 fragColor;

// Only the loose snow at the start and end of the movie passes through this feather. `uv` runs across the view from
// its top left. Once the snow has fully entered and not yet begun to leave, it is 1 everywhere (iOS's plain mask then).
float blizzardFeather(vec2 uv, float entrance, float departure) {
    vec2 p = vec2(uv.x, 1.0 - uv.y);
    float along = dot(p, vec2(0.48, 0.52));
    float bend = 0.13 * (p.x - p.y) * (p.x - p.y);
    float front = mix(-0.06, 1.32, entrance);
    float tail = mix(-0.33, 1.02, departure);
    float arrive = smoothstep(0.0, 0.30, front - along - bend);
    float clear = smoothstep(0.0, 0.30, along - bend - tail);
    return arrive * clear;
}

void main() {
    vec2 position = vec2(gl_FragCoord.x, size.y - gl_FragCoord.y);          // from the top left, as Metal's
    vec2 uv = clamp(position / max(size, vec2(1.0)), 0.0, 1.0);
    float feather = entrance >= 1.0 && departure <= 0.0 ? 1.0 : blizzardFeather(uv, entrance, departure);
    if (feather <= 0.0) {
        fragColor = vec4(0.0);
        return;
    }
    // aspect fill, centred (AVLayerVideoGravity.resizeAspectFill): 0 … 1 across the frame, from its top left
    float scale = max(size.x / frame.x, size.y / frame.y);
    vec2 f = (position - 0.5 * (size - frame * scale)) / (frame * scale);
    // kept a texel inside each half, so neither half's filtering reaches into the other
    float u = 0.5 * clamp(f.x, 1.0 / frame.x, 1.0 - 1.0 / frame.x);
    float v = 1.0 - clamp(f.y, 0.0, 1.0);
    vec3 colour = texture(movie, (transform * vec4(u, v, 0.0, 1.0)).xy).rgb;
    float alpha = clamp(texture(movie, (transform * vec4(u + 0.5, v, 0.0, 1.0)).xy).g, 0.0, 1.0);
    // (no colour brighter than its alpha, whatever the compression left: still a premultiplied value)
    fragColor = vec4(min(clamp(colour, 0.0, 1.0), vec3(alpha)), alpha) * feather;
}
