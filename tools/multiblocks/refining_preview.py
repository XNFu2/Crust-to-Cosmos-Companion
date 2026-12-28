"""Static mesh/skin inspection for the two CTC field assemblies. No game connection.

python -B tools/multiblocks/generate.py --refining-only --check --preview OUT [--vanilla CLIENT.jar]
--vanilla adds a local comparison sheet only. Never bundle the reference sheet in a mod.
"""
from collections import Counter
from functools import lru_cache
import io
from zipfile import ZipFile

import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageFilter

from mesh import FACES
from refining import MATERIAL, NS, Machine, model, tile, separator, tower
from refining_assets import miniature, quality, textures


@lru_cache
def font(size):
    for face in ("C:/Windows/Fonts/msyh.ttc", "DejaVuSans.ttf"):
        try:
            return ImageFont.truetype(face, size)
        except OSError:
            pass
    return ImageFont.load_default(size)


def validate(data, atlas):
    count = 0
    for group in data["parts"]:
        for face in group["faces"]:
            side,*bounds,name,u,v = face
            axis,sign,a,du,b,dv = FACES[side]
            w,h = bounds[a+3]-bounds[a], bounds[b+3]-bounds[b]
            assert name.startswith("ctc/") and name[4:] in atlas,face
            assert bounds[axis] == bounds[axis+3] and min(bounds) >= 0 and max(bounds) <= 16,face
            assert 0 <= u < u+w <= 16 and 0 <= v < v+h <= 16,face
        count += len(group["faces"])*len(group["cells"])
    return count


def raster(data, atlas, scale, camera=(-0.54,0.38,1.0), frame=0, active=False):
    """Depth-tested orthographic projection. Transparent texels never write depth."""
    front = np.array(camera,dtype=float)
    front /= np.linalg.norm(front)
    right = np.cross([0,1,0],front)
    right /= np.linalg.norm(right)
    matrix = np.array([right,np.cross(right,front),front]) * scale
    faces, points = [], []
    pixels = {name:np.asarray(tex) for name,tex in atlas.items()}
    for group in data["parts"]:
        for side,*bounds,name,u,v in group["faces"]:
            axis,sign,a,du,b,dv = FACES[side]
            if front[axis]*sign <= 0:
                continue
            w,h = bounds[a+3]-bounds[a],bounds[b+3]-bounds[b]
            tile_pixels = pixels[name[4:]]
            if tile_pixels.shape[0] > 16:
                v += 16*(frame%4)
            tile_pixels = tile_pixels[v:v+h,u:u+w]
            start = np.asarray(bounds[:3],dtype=float)
            start[a] += w if du < 0 else 0
            start[b] += h if dv < 0 else 0
            da, db = matrix[:,a]*du, matrix[:,b]*dv
            shade = 1.0 if name.startswith("ctc/flux_lit_") else (0.72,1.0,0.88)[axis]
            inverse = np.linalg.inv(np.stack([da,db],axis=1)[:2])
            for p in group["cells"]:
                pos = matrix @ (start+np.array(p)*16)
                corners = np.array([pos,pos+w*da,pos+h*db,pos+w*da+h*db])
                points.extend(corners)
                faces.append((pos,corners,inverse,da[2],db[2],tile_pixels,shade))
    origin = np.floor(np.min(points,axis=0)[:2])-1
    width,height = np.int32(np.ceil(np.max(points,axis=0)[:2]-origin))+2
    result = np.zeros((height,width,4),dtype=np.uint8)
    depth = np.full((height,width),-1e10)
    for pos,corners,inverse,za,zb,tex,shade in faces:
        x,y = np.int32(np.min(corners,axis=0)[:2]-origin)
        x1,y1 = np.int32(np.max(corners,axis=0)[:2]-origin)+1
        i,j = np.mgrid[x:x1,y:y1].reshape(2,-1)
        a,b = inverse @ (np.stack([i,j])+(origin+0.5-pos[:2])[:,None])
        z = pos[2]+a*za+b*zb
        ok = (a>=0)&(b>=0)&(a<tex.shape[1])&(b<tex.shape[0])&(z>depth[j,i])
        rgba = tex[np.int32(b[ok]),np.int32(a[ok])]
        mask = rgba[:,3] > 0
        i,j = i[ok][mask],j[ok][mask]
        result[j,i,:3] = rgba[mask,:3]*shade
        result[j,i,3] = 255
        depth[j,i] = z[ok][mask]
    if active:
        simulate(data["size"],matrix*16,origin,result,depth)
    return Image.fromarray(result)


def simulate(size, matrix, origin, image, depth):
    """Optional illustration of the client's animated paths, never a shipping asset."""
    mid = size[0]/2
    tower_mode = size[1] == 15
    low,high = (3,12) if tower_mode else (2,5)
    scale = np.linalg.norm(matrix[0])

    def tube(p,q,r,color,opacity=1):
        start = matrix @ p
        end = matrix @ q
        a,b = start[:2]-origin,end[:2]-origin
        r *= scale
        x,y = np.maximum(0,np.floor(np.minimum(a,b)-r-2).astype(int))
        x1,y1 = np.minimum(image.shape[:2][::-1],np.ceil(np.maximum(a,b)+r+2).astype(int))
        j,i = np.mgrid[y:y1,x:x1]
        ray = b-a
        f = np.clip(((i-a[0])*ray[0]+(j-a[1])*ray[1])/max(1,ray@ray),0,1)
        d = np.hypot(i-a[0]-ray[0]*f,j-a[1]-ray[1]*f)
        alpha = (np.clip(r-d+0.5,0,1)*opacity
                 *(depth[y:y1,x:x1] < start[2]+f*(end[2]-start[2])))
        prev = image[y:y1,x:x1]
        mix = alpha + (prev[:,:,3]/255)*(1-alpha)
        t = (alpha/np.maximum(mix,1e-6))[:,:,None]
        prev[:,:,:3] = (1-t)*prev[:,:,:3]+np.array(color)*t
        prev[:,:,3] = 255*mix

    accent = (255,92,184) if tower_mode else (73,249,255)
    for r,alpha in [(0.64,0.32),(0.42,0.65),(0.28,1.0),(0.15,1.0)]:
        tube([mid,low,mid],[mid,high,mid],r*(1 if tower_mode else .82),
             accent if r > .15 else (249,255,255),alpha)
    for direction in (-1,1):
        def point(t):
            if tower_mode:
                return [mid+direction*1.1*np.sin(4*np.pi*t),low+(high-low)*t,
                        mid+direction*1.1*np.cos(4*np.pi*t)]
            a,b = 2*np.pi*t, np.radians(22)*direction
            return [mid+2.19*np.cos(a),3.5+2.19*np.sin(a)*np.sin(b),
                    mid+2.19*np.sin(a)*np.cos(b)]
        color = (210,125,255) if tower_mode and direction < 0 else accent
        for k in range(128):
            if tower_mode or (k+3*direction)%32<26:
                p,q = point(k/128),point((k+1)/128)
                tube(p,q,.07,color)
                tube(p,q,.022,(255,248,255))


def machine_preview(m, folder):
    atlas = textures()
    data, icon = model(m,"part"),miniature(m.name)
    q, qi = validate(data,atlas), validate(icon,atlas)
    if folder is None:
        return
    folder.mkdir(parents=True,exist_ok=True)
    print(f"  {q} world quads, {qi} inventory quads")
    for name,cam in [("",(-.52,.38,1)),("_rear",(.7,.46,-1))]:
        view = raster(data,atlas,6,camera=cam)
        view.save(folder / f"{m.name}{name}.png")
    raster(data,atlas,5,(-.28,.23,1),active=True).save(folder / f"{m.name}_simulated.png")
    layers(m,folder)


def layers(m,folder):
    width,height,_ = m.size
    page = Image.new("RGB",(1480,100+((height+4)//5)*326+122),"#19212d")
    draw = ImageDraw.Draw(page)
    names = dict(A="高级工业机壳", F="承压框架", G="约束玻璃", W="电磁绕组",
                 T="等离子绝缘环", P="通用接口", Q="等离子精炼控制器", M="电磁分离控制器")
    title = "电磁分离阵列" if height == 7 else "等离子精炼塔"
    draw.text((32,18),title+"    /    分层搭建图",font=font(31),fill="#eff6ff")
    draw.text((32,66),f"{width} × {height} × {width}    /    共 {len(m.cells)} 格    /    从底往上搭建，每层俯视图下方为正面（+Z），空格留空。",
              font=font(16),fill="#bbd4dd")
    colors = dict(A="#d6dbdd",F="#8490a0",G="#8fe6ee",W="#f49b5b",
                  T="#f69eea",P="#ffd266",Q="#ff64c9",M="#28efd1")
    ids = {NS+v:k for k,v in MATERIAL.items()}
    counts = Counter(ids[c.material] for c in m.cells.values())
    size = 253//width
    for y in range(height):
        ox,oy = 33+290*(y%5),111+326*(y//5)
        count = sum(yy == y for _,yy,_ in m.cells)
        draw.text((ox,oy),f"第 {y+1:02} 层    /    {count} 格",font=font(18),fill="#d5f5ff")
        for z in range(width):
            for x in range(width):
                u,v = ox+x*size,oy+34+z*size
                cell = m.cells.get((x,y,z))
                key = ids[cell.material] if cell else ""
                draw.rectangle((u,v,u+size-2,v+size-2),fill=colors.get(key,"#243140"))
                if key:
                    draw.text((u+size//2,v+size//2-2),key,font=font(14),anchor="mm",fill="#171f27")
    for j,(key,num) in enumerate(sorted(counts.items())):
        x = 33+241*j
        draw.text((x,page.height-111),f"{key}   × {num}",fill=colors[key],font=font(20))
        draw.text((x,page.height-76),names[key],fill="#e5f5ff",font=font(17))
        draw.text((x,page.height-44),MATERIAL[key],fill="#c2d8e6",font=font(15))
    page.save(folder / (m.name+"_layers.png"))


def composition(folder):
    left = Image.open(folder / "electromagnetic_separator_simulated.png").convert("RGBA")
    right = Image.open(folder / "plasma_refining_tower_simulated.png").convert("RGBA")
    width,height = left.width+right.width+314,right.height+260
    x1,x2 = 105, width-right.width-105
    ground = height-112
    page = Image.new("RGB",(width,height),"#101721")
    draw = ImageDraw.Draw(page)
    # Quiet cut-plane and shallow grid. Both machines use the same camera and scale.
    for i in range(-16,19):
        x = width//2 + 178*i
        draw.line((x,ground-535,x+1210,height),fill="#1e2734",width=2)
        draw.line((x,ground-535,x-1210,height),fill="#1e2734",width=2)
    for view,x,light in ((left,x1,(18,235,233)),(right,x2,(245,103,219))):
        y = ground-view.height
        shadow = Image.new("L",page.size)
        ImageDraw.Draw(shadow).ellipse((x-28,ground-212,x+view.width+28,ground+15),fill=215)
        page.paste((5,8,11),(0,0,*page.size),shadow.filter(ImageFilter.GaussianBlur(34)))
        aura = Image.new("L",page.size)
        aura.paste(view.getchannel("A").point(lambda k:k//5),(x,y))
        page.paste(light,(0,0,*page.size),aura.filter(ImageFilter.GaussianBlur(92)))
        page.paste(view,(x,y),view)
        rgb = np.asarray(view).astype(int)
        strength = rgb[:,:,2]-rgb[:,:,0] if x==x1 else rgb[:,:,0]-rgb[:,:,1]
        mask = Image.new("L",page.size)
        mask.paste(Image.fromarray(np.clip(strength,0,230).astype("uint8")),(x,y))
        for radius,gain in [(28,.38),(8,.34)]:
            blur = mask.filter(ImageFilter.GaussianBlur(radius))
            page.paste(light,(0,0,*page.size),blur.point(lambda k:int(k*gain)))
    draw = ImageDraw.Draw(page)
    draw.line((96,97,176,97),fill="#9bede8",width=5)
    draw.text((202,96),"CRUST  TO  COSMOS",font=font(27),fill="#a4c9d6",anchor="lm")
    draw.text((90,156),"电磁分离阵列",font=font(61),fill="#e5fdff")
    draw.text((100,256),"11 × 7 × 11     /     407 BLOCKS",font=font(26),fill="#60e8ee")
    draw.text((90,326),"等离子精炼塔",font=font(61),fill="#f9ecff")
    draw.text((100,426),"9 × 15 × 9       /     519 BLOCKS",font=font(26),fill="#f7aadb")
    draw.text((width-93,height-51),"等比例模型预览     /     运行光效为离线模拟",font=font(23),anchor="rm",fill="#98a6ba")
    page.save(folder / "composition.png")


def cube(name, atlas):
    single = Machine(name,(1,1,1))
    c = single.add(0,0,0,NS+name)
    top = name if name in ("containment_glass","core_frame","flux_port") else "flux_lid"
    if name == "containment_glass":
        c.case(tile("flux_glass_edge"))
    else:
        c.case(tile(name),up=tile(top),down=tile(top))
    return raster(model(single,"part"),atlas,6,camera=(-.82,.85,1))


def skins(folder, atlas):
    page = Image.new("RGB",(1500,1360),"#202e3d")
    draw = ImageDraw.Draw(page)
    draw.text((22,15),"16 × 16   /   10× GRID    •    1 TEXEL PER MODEL UNIT",font=font(23),fill="#dcebff")
    for i,(name,image) in enumerate(atlas.items()):
        x,y = 27+(i%5)*293,76+(i//5)*242
        n,s,v = quality(name,image)
        f = image.crop((0,0,16,16)).resize((160,160),Image.Resampling.NEAREST)
        page.paste(f,(x,y),f)
        for j in range(17):
            d = ImageDraw.Draw(page,"RGBA")
            d.line((x+j*10,y,x+j*10,y+160),fill=(27,39,53,68))
            d.line((x,y+j*10,x+160,y+j*10),fill=(27,39,53,68))
        draw.text((x,y+168),name,font=font(15),fill="#dcf4ff")
        stats = f"{n} colors"
        if s is not None:
            stats += f"   S {s:.1%}   V {v:.1%}"
        draw.text((x,y+194),stats,font=font(14),fill="#92b7cd")
    draw.text((26,1058),"COMPONENTS    /    100%  •  88%  •  72%",font=font(18),fill="#dcebff")
    for i,name in enumerate(MATERIAL.values()):
        face = cube(name,atlas)
        page.paste(face,(20+183*i,1120),face)
    page.save(folder / "materials.png")


def comparison(folder, vanilla, atlas):
    page = Image.new("RGB",(1120,700),"#202e3d")
    draw = ImageDraw.Draw(page)
    draw.text((21,19),"2×   /   #8B8B8B",font=font(20),fill="#dcebff")
    with ZipFile(vanilla) as jar:
        def sample(path):
            png = jar.read("assets/minecraft/textures/"+path+".png")
            return Image.open(io.BytesIO(png)).convert("RGBA").crop((0,0,16,16))
        slots = [sample("item/"+name) for name in
                 ("iron_ingot","diamond","amethyst_shard","glass_bottle","nether_star")]
        slots.extend(cube(k,atlas) for k in MATERIAL.values())
        slots.extend(raster(miniature(m),atlas,6) for m in
                     ("electromagnetic_separator","plasma_refining_tower"))
        for i,icon in enumerate(slots):
            x,y = 21+i*51,64
            draw.rectangle((x,y,x+39,y+39),fill="#8b8b8b")
            ratio = 32/max(icon.size)
            icon = icon.resize(tuple(round(n*ratio) for n in icon.size),Image.Resampling.NEAREST)
            page.paste(icon,(x+20-icon.width//2,y+20-icon.height//2),icon)
        ref = [sample("block/"+name) for name in
               ("iron_block","lodestone_side","blast_furnace_front","crafter_north","copper_block")]
        for i,name in enumerate(("advanced_casing","core_frame","field_winding","torch_insulator")):
            x = 21+i*274
            draw.text((x,144),name,font=font(18),fill="#e5f5ff")
            for row in range(5):
                for col in range(5):
                    im = atlas[name] if 0<row<4 and 0<col<4 else ref[(row+col)%5]
                    page.paste(im.resize((48,48),Image.Resampling.NEAREST),(x+col*48,185+row*48))
    draw.text((21,463),"FOUR-FRAME INLAYS    /    5 TICKS PER FRAME",font=font(18),fill="#dcebff")
    for i,name in enumerate(("flux_lit_ion","flux_lit_plasma")):
        for step in range(4):
            im = atlas[name].crop((0,step*16,16,step*16+16))
            page.paste(im.resize((118,118),Image.Resampling.NEAREST),(21+i*550+step*129,526))
    page.save(folder / "comparison.png")


def sheets(folder, vanilla):
    composition(folder)
    atlas = textures()
    skins(folder,atlas)
    if vanilla:
        comparison(folder,vanilla,atlas)
