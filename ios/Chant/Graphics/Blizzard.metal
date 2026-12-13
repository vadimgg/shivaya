#include <metal_stdlib>
using namespace metal;

// Only the loose snow at the start and end of the movie passes through this feather.
[[ stitchable ]] half4 blizzardFeather(float2 position, float4 bounds, float entrance, float departure) {
    const float2 uv = saturate((position - bounds.xy) / max(bounds.zw, float2(1)));
    const float2 p = float2(uv.x, 1 - uv.y);
    const float along = dot(p, float2(0.48, 0.52));
    const float bend = 0.13 * (p.x - p.y) * (p.x - p.y);
    const float front = mix(-0.06, 1.32, entrance);
    const float tail = mix(-0.33, 1.02, departure);
    const float arrive = smoothstep(0.0, 0.30, front - along - bend);
    const float clear = smoothstep(0.0, 0.30, along - bend - tail);
    return half4(half(arrive * clear));
}
