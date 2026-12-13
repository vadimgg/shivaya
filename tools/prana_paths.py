"""The prana ChatGPT painted on Shiva (the chakra grid's fullest panel), its lines as a network of paths, each flowing
upward, for Meditation.metal's streams of prana (tools/meditation.py writes meditation-prana.png from it).

trace(): the painted lines found (a ridge filter for bright lines, Sato), thinned to their middles, short spurs pruned,
joined into segments between their branch points and ends; each segment flows from its lower end to its upper end,
and every px of it is given how far it is along the paths to where they end at the top (the shortest way up), so a
stream follows each line's own turns, always climbing. field(): for every px near a line, its nearest line px's
distance up the paths, how far it is from the line, and how strongly the line is painted there."""
import numpy as np, cv2
from scipy import ndimage
from skimage.filters import sato
from skimage.morphology import skeletonize

N8 = [(-1, -1), (-1, 0), (-1, 1), (0, -1), (0, 1), (1, -1), (1, 0), (1, 1)]


def trace(L, keep, min_len=6):
    """L: the painted prana's light (perceived, 0 … 1); keep: where lines may be (on his skin, off his outline's rim
    light and his hair). Returns the lines (one px wide), their segments (lower node, upper node, px from its lower end
    to its upper end) and, on the lines, how far each px is along the paths to the top (px)."""
    r = sato(L, sigmas=[1.0, 1.6, 2.4], black_ridges=False)
    lit = L > 0.12
    mask = (r > np.percentile(r[lit], 70)) & lit & keep
    lab, n = ndimage.label(mask, np.ones((3, 3)))
    sizes = ndimage.sum(mask, lab, range(1, n + 1))
    mask = np.isin(lab, 1 + np.nonzero(sizes >= 25)[0])
    sk = skeletonize(mask)
    H, W = sk.shape

    def nbrs(y, x):
        for dy, dx in N8:
            yy, xx = y + dy, x + dx
            if 0 <= yy < H and 0 <= xx < W and sk[yy, xx]:
                yield yy, xx

    # prune short spurs (an endpoint's branch shorter than min_len up to a junction), a few times over
    for _ in range(3):
        deg = ndimage.convolve(sk.astype(np.uint8), np.ones((3, 3), np.uint8), mode="constant") - sk
        ends = list(zip(*np.nonzero(sk & (deg == 1))))
        for e in ends:
            path, prev, cur = [e], None, e
            while True:
                nxt = [p for p in nbrs(*cur) if p != prev and p not in path]
                if len(nxt) != 1:
                    break
                prev, cur = cur, nxt[0]
                path.append(cur)
                if sum(1 for _ in nbrs(*cur)) >= 3:
                    break
            if len(path) < min_len and sum(1 for _ in nbrs(*path[-1])) >= 3:
                for p in path[:-1]:
                    sk[p] = False

    deg = ndimage.convolve(sk.astype(np.uint8), np.ones((3, 3), np.uint8), mode="constant") - sk
    node_px = sk & (deg != 2)
    nlab, nn = ndimage.label(node_px, np.ones((3, 3)))                 # junction clusters are one node
    ys_, xs_ = np.nonzero(node_px)
    node_cy = np.zeros(nn + 1)
    np.add.at(node_cy, nlab[ys_, xs_], ys_)
    node_cy[1:] /= np.bincount(nlab[ys_, xs_], minlength=nn + 1)[1:]

    visited = np.zeros_like(sk)
    chains = []                                                        # (node a, node b, [px from a to b])
    for y0, x0 in zip(ys_, xs_):
        for p in nbrs(y0, x0):
            if node_px[p] or visited[p]:
                continue
            path, prev, cur = [(y0, x0), p], (y0, x0), p
            visited[p] = True
            while not node_px[cur]:
                nxt = [q for q in nbrs(*cur) if q != prev and not visited[q] or (node_px[q] and q != path[0])]
                nxt = [q for q in nxt if q != prev]
                if not nxt:
                    break
                q = next((q for q in nxt if node_px[q]), nxt[0])
                prev, cur = cur, q
                if not node_px[cur]:
                    visited[cur] = True
                path.append(cur)
            if node_px[path[-1]]:
                chains.append((nlab[path[0]], nlab[path[-1]], path))
    # loops with no node: one of their px stands for a node
    for y0, x0 in zip(*np.nonzero(sk & ~visited & ~node_px)):
        if visited[y0, x0]:
            continue
        path, prev, cur = [(y0, x0)], None, (y0, x0)
        visited[y0, x0] = True
        while True:
            nxt = [q for q in nbrs(*cur) if q != prev and not visited[q]]
            if not nxt:
                break
            prev, cur = cur, nxt[0]
            visited[cur] = True
            path.append(cur)
        nn += 1
        node_cy = np.append(node_cy, path[0][0])
        nlab_val = nn
        chains.append((nlab_val, nlab_val, path))

    # each chain flows from its lower end to its upper end; along the paths, how far to the top
    def length(path):
        d = np.hypot(*np.diff(np.array(path, float), axis=0).T) if len(path) > 1 else np.zeros(0)
        return np.concatenate([[0], np.cumsum(d)])

    edges = []                                                         # (lower node, upper node, path lower→upper)
    for a, b, path in chains:
        if node_cy[a] < node_cy[b] or (node_cy[a] == node_cy[b] and path[0][1] > path[-1][1]):
            a, b, path = b, a, path[::-1]
        edges.append((a, b, path))
    s_node = np.full(len(node_cy), np.inf)
    out = {}
    for a, b, path in edges:
        out.setdefault(a, []).append((b, length(path)[-1]))
    for n in np.argsort(node_cy):                                      # the highest first
        best = min((s_node[b] + ln for b, ln in out.get(n, []) if np.isfinite(s_node[b])), default=0.0)
        s_node[n] = best
    s = np.full(sk.shape, np.nan, np.float32)
    for a, b, path in edges:
        cum = length(path)
        rem = s_node[b] + (cum[-1] - cum)                              # px to the upper end, then on
        for (y, x), v in zip(path, rem):
            s[y, x] = v if np.isnan(s[y, x]) else min(s[y, x], v)
    return sk, edges, s


def field(sk, s, L, reach=8.0):
    """Every px near a line: its nearest line px's s and how strongly that line is painted, and how far it is."""
    d, (iy, ix) = ndimage.distance_transform_edt(~sk, return_indices=True)
    S = s[iy, ix]
    weight = cv2.GaussianBlur(L * sk, (0, 0), 2.0) / np.maximum(cv2.GaussianBlur(sk.astype(np.float32), (0, 0), 2.0), 1e-3)
    Wt = weight[iy, ix] * (d < reach)
    return np.nan_to_num(S), d.astype(np.float32), Wt.astype(np.float32)
