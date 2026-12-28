"""Verify IE atlas sampling and render a quick local preview. No game startup required."""
from functools import lru_cache

from PIL import Image
import numpy as np

from mesh import FACES, ROOT


@lru_cache(maxsize=None)
def read_tile(root, tile):
    if tile.startswith("ctc/"):
        root = ROOT / "assets/crust_to_cosmos/textures/block"
        tile = tile[4:]
    return Image.open(root / f"{tile}.png").convert("RGBA")


def sample(root, face):
    direction, *bounds, tile, u, v = face
    _, _, a, _, b, _ = FACES[direction]
    w, h = bounds[a+3] - bounds[a], bounds[b+3] - bounds[b]
    source = read_tile(root, tile)
    assert 0 <= u < u+w <= source.width and 0 <= v < v+h <= source.height, face
    image = source.crop((u,v,u+w,v+h))
    assert tile == "window_glass" or image.getchannel("A").getextrema() == (255,255), face
    return np.array(image, dtype=float)


def inspect_model(machine, textures, folder):
    parts, motion = machine.geometry()
    faces = []
    for p, group in parts.items():
        for face in group:
            faces.append((face, np.asarray(p)*16, sample(textures, face)))
    for name, group in motion.items():
        for face in group:
            tex = sample(textures, face)
            if name in machine.preview:
                faces.append((face, np.zeros(3), tex))
    if folder:
        folder.mkdir(exist_ok=True, parents=True)
        for side in (1,-1):
            view = draw(faces, side, min(6, 70 / machine.size[0]))
            view.save(folder / f"{machine.name}{'' if side == 1 else '_rear'}.png")


def draw(faces, side, scale):
    camera = np.array([-0.52*side, 0.41, side], dtype=float)
    camera /= np.linalg.norm(camera)
    right = np.cross([0,1,0], camera)
    right /= np.linalg.norm(right)
    matrix = np.array([right,np.cross(right,camera),camera]) * scale
    opaque, glass = [], []
    points = []
    for face, offset, tile in faces:
        axis, sign, u, du, v, dv = FACES[face[0]]
        if camera[axis]*sign <= 0:
            continue
        start = np.float64(face[1:4]) + offset
        w,h = tile.shape[1], tile.shape[0]
        start[u] += w if du < 0 else 0
        start[v] += h if dv < 0 else 0
        top = matrix @ start
        a,b = matrix[:,u]*du, matrix[:,v]*dv
        ends = np.array([top, top+a*w, top+b*h, top+a*w+b*h])
        points.extend(ends)
        layer = glass if face[7] == "window_glass" else opaque
        layer.append((top, ends, np.stack([a,b], axis=1), tile, [0.78,1.0,0.90][axis]))
    origin = np.floor(np.min(points,axis=0)[:2])-10
    width,height = np.int32(np.ceil(np.max(points,axis=0)[:2]-origin)) + 10
    out = np.full((height,width,3), [183.,194.,201.])
    depth = np.full((height,width), -1e10)
    for start, ends, basis, tex, shade in opaque+glass:
        x,y = np.int32(np.min(ends,axis=0)[:2]-origin)
        end_x,end_y = np.int32(np.max(ends,axis=0)[:2]-origin)+1
        i,j = np.mgrid[x:end_x, y:end_y].reshape(2,-1)
        coords = np.stack([i,j]) + (origin+0.5-start[:2])[:,None]
        u,v = np.linalg.solve(basis[:2],coords)
        z = start[2]+u*basis[2,0]+v*basis[2,1]
        mask = (u>=0)&(v>=0)&(u<tex.shape[1])&(v<tex.shape[0])&(z>depth[j,i])
        i,j = i[mask],j[mask]
        rgba = tex[np.int32(v[mask]),np.int32(u[mask])]
        a = rgba[:,3:]/255
        out[j,i] = rgba[:,:3]*shade*a+out[j,i]*(1-a)
        depth[j,i] = z[mask]
    return Image.fromarray(out.astype("uint8"))
