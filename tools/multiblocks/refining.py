"""CTC field assemblies, Y up, origin at back left, controller at +Z.

The diagrams define a 45 degree sector. Row n is the edge n blocks out from
the centre. Its characters run from the centre line to the corner. Reflections
give all eight sectors so a player can repeat one quadrant around the axis.
Only the six service positions and the control panel break this symmetry.
"""
from collections import defaultdict
from itertools import product
import json

from mesh import Machine, Tile, ROOT

NS = "crust_to_cosmos:"
MATERIAL = dict(A="advanced_casing", F="core_frame", G="containment_glass",
                W="field_winding", T="torch_insulator", P="flux_port",
                M="electromagnetic_controller", Q="plasma_controller")

# Low octagonal yoke, four corner electromagnets, roof collector and long windows.
SEPARATOR = [
    "F AA AAA AFFF AAFF. FF....",
    "W WW AAA WWAF AAAF. AA....",
    ". .. ... GGGF ..WW. ......",
    ". .. ... GGGW ..AF. ......",
    ". .. ... GGGF ..WW. ......",
    "W WW AAA WWAF AAAF. ......",
    "P FF F.. F..A ...A. ......",
]

# A slender vacuum column with two clear chambers, ceramic collars and
# four outboard stacks. Layers in the lower and upper chambers repeat.
TOWER = [
    "F AA AFF AAFF FF...",
    "F AA AAA FFAT AA...",
    "T TT TTF AAFA .F...",
    ". .. GGF ..TA .....",
    ". .. GGF ...F .....",
    ". .. GGF ...F .....",
    ". .. GGF ..TA .....",
    ". .. TTF AAFT .....",
    ". .. GGF ..TA .....",
    ". .. GGF ...F .....",
    ". .. GGF ...F .....",
    ". .. GGF ..TA .....",
    "T TT TTF AAFA .....",
    "F AA AAA ..FT .....",
    "P TT .F. ...A .....",
]


def fittings(mid, top, controller):
    edge = 2 * mid
    return {
        (mid, 2, edge): (controller, "TRIGGER_PANEL", "south"),
        (mid-1, 2, edge): ("A", "REDSTONE_SWITCH", "south"),
        (mid+1, 2, edge): ("A", "COMPARATOR_GAUGE", "south"),
        (0, 1, mid+1): ("P", "PORT_INPUT_ITEM", "west"),
        (0, 1, mid-1): ("P", "PORT_INPUT_FLUID", "west"),
        (edge, 1, mid+1): ("P", "PORT_OUTPUT_ITEM", "east"),
        (mid, top, mid): ("P", "PORT_ENERGY_HV", "up"),
    }


def blueprint(sections):
    mid = len(sections[0].split()) - 1
    ports = fittings(mid, len(sections)-1, "M" if sections is SEPARATOR else "Q")
    cells = {}
    for y, layer in enumerate(sections):
        rows = layer.split()
        assert [len(row) for row in rows] == list(range(1, mid+2))
        for z,x in product(range(2*mid+1), repeat=2):
            a, b = sorted((abs(x-mid), abs(z-mid)))
            p = x,y,z
            key, role, face = ports.get(p, (rows[b][a], "", ""))
            if key != ".":
                cells[p] = key, role, face
    # Every floor can be placed by clicking the layer below or a neighbour
    # on that floor. Also reject disconnected islands in the foundations.
    done = {next(iter(cells))}
    while True:
        more = {p for p in cells.keys() - done
                if any(tuple(a+b for a,b in zip(p,step)) in done for step in
                       ((1,0,0),(-1,0,0),(0,0,1),(0,0,-1),(0,-1,0)))}
        if not more:
            break
        done.update(more)
    assert cells.keys() == done, cells.keys()-done
    return cells


def tile(name):
    return Tile("ctc/" + name)


WHITE, FRAME = tile("advanced_casing"), tile("core_frame")
VENT, LID = tile("flux_vent"), tile("flux_lid")
COPPER, CERAMIC = tile("field_winding"), tile("torch_insulator")
GLASS = tile("containment_glass")
ION, PLASMA = tile("flux_lit_ion"), tile("flux_lit_plasma")
HATCHES = {"REDSTONE_SWITCH": "switch", "COMPARATOR_GAUGE": "gauge",
           "PORT_INPUT_ITEM": "feed", "PORT_OUTPUT_ITEM": "eject",
           "PORT_INPUT_FLUID": "fluid", "PORT_ENERGY_HV": "power"}


def rim(c, dx, dz, bands):
    """Strips wrap the rim. Only inset the outward edge, never the joints."""
    for y, top, inset, surface in bands:
        sx = inset if abs(dx) >= abs(dz) else 0
        sz = inset if abs(dz) >= abs(dx) else 0
        c.box((sx if dx < 0 else 0, y, sz if dz < 0 else 0,
               16 - (sx if dx > 0 else 0), top, 16 - (sz if dz > 0 else 0)), surface)


def stack(c, bands):
    for y, top, inset, surface in bands:
        c.box((inset,y,inset,16-inset,top,16-inset),surface)


def pole(c, light, ceramic):
    """A laminated pole with recessed conductors, four plated shoes and a collar."""
    stack(c, [(0,2,1,FRAME),(2,14,3,CERAMIC if ceramic else COPPER),(14,16,1,FRAME)])
    for i in (1,13):
        for j in (1,13):
            c.box((i,2,j,i+2,14,j+2),WHITE)
    for i in (2,13):
        c.box((i,2,6,i+1,14,10), light)
        c.box((6,2,i,10,14,i+1), light)


def rail(c, light):
    """Two deep flanges around a luminous service channel."""
    stack(c, [(0,16,2,FRAME)])
    for i in (1,14):
        c.box((i,0,6,i+1,16,10), light)
        c.box((6,0,i,10,16,i+1), light)
    for i in (0,14):
        for j in (0,12):
            c.box((i,0,j,i+2,16,j+4),WHITE)


def window(c, dx, dz):
    # Recess the entire window between two corner uprights. Open cutout texels
    # are isolated from opaque neighbours by a narrow raised seal at each end.
    along_x = abs(dz) > abs(dx)
    edge = dz if along_x else dx
    distance = abs(edge)
    p = dx if along_x else dz
    lo = 2 if edge < 0 else 12
    def bar(a,b,depth,span,t):
        bounds = (a,0,depth,b,16,depth+span) if along_x else (depth,0,a,depth+span,16,b)
        c.box(bounds,t)
    a = 2 if p == 1-distance else 0
    b = 14 if p == distance-1 else 16
    if a:
        bar(0,a,lo-2,6,FRAME)
    if b < 16:
        bar(b,16,lo-2,6,FRAME)
    bar(a,b,lo,2,GLASS)


def emitter(c, light, inverted):
    """The field terminates on a split bright anode at each end of the void."""
    bands = [(0,7,0,FRAME),(7,10,1,WHITE),(10,12,2,FRAME),
             (12,14,3,light),(14,16,5,light)]
    if inverted:
        bands = [(16-top,16-y,b,t) for y,top,b,t in bands]
    stack(c, bands)


def anode(c,dx,dz,light,inverted):
    """A square focusing lens with four gaps where it meets the vacuum chamber."""
    def plate(x,z,w,d,low,high,surface):
        if inverted:
            low,high = 16-high,16-low
        c.box((x,low,z,x+w,high,z+d),surface)

    plate(0,0,16,16,0,10,FRAME)
    if dx and dz:
        x,z = (0 if dx > 0 else 6),(0 if dz > 0 else 6)
        plate(x,z,10,10,10,12,FRAME)
        plate(x+1,z+1,8,8,12,14,VENT)
    elif dx:
        plate(0,0,16,16,10,12,FRAME)
        plate(5,0,6,16,12,14,light)
        plate(1 if dx > 0 else 12,0,3,16,12,15,WHITE)
    else:
        plate(0,0,16,16,10,12,FRAME)
        plate(0,5,16,6,12,14,light)
        plate(0,1 if dz > 0 else 12,16,3,12,15,WHITE)


def shape(c, code, x, y, z, mid, height):
    dx, dz = x-mid, z-mid
    a,b = sorted((abs(dx),abs(dz)))
    tower = mid == 4
    light = PLASMA if tower else ION
    if y == 0:
        if b < mid-1:
            c.case(FRAME, up=LID)
        elif b == mid or a == b:
            rim(c,dx,dz,[(0,3,0,FRAME),(3,6,2,FRAME),(6,14,1,WHITE),(14,16,0,FRAME)])
        else:
            rim(c,dx,dz,[(0,3,1,FRAME),(3,13,3,VENT),(13,16,0,FRAME)])
    elif b == 0 and y in ((2,12) if tower else (1,5)):
        emitter(c, light, y >= height//2)
    elif b == 1 and y in ((2,12) if tower else (1,5)):
        anode(c,dx,dz,light,y >= height//2)
    elif code == "G":
        window(c,dx,dz)
    elif tower and 3 <= y <= 11:
        if b == 3 and a == 3:
            if code == "F":
                rail(c, light)
            else:
                pole(c, light, True)
        elif b == 3 and y == 7:
            rim(c,dx,dz,[(0,3,1,FRAME),(3,6,0,WHITE),(6,10,2,light),(10,13,0,WHITE),(13,16,1,FRAME)])
        elif b == 3:
            stack(c, [(0,3,0,WHITE),(3,13,1,CERAMIC),(13,16,0,WHITE)])
        elif y == 7:
            c.case(FRAME if code == "F" else CERAMIC)
        else:
            rail(c, light)
    elif not tower and 2 <= y <= 4:
        if code == "W":
            pole(c, light, False)
        elif a == b or code == "F":
            rail(c, light)
        else:
            rim(c,dx,dz,[(0,4,0,FRAME),(4,12,1,WHITE),(12,16,0,FRAME)])
    elif y == height-1:
        if a == 3 and tower:
            stack(c, [(0,4,1,FRAME),(4,7,2,WHITE),(7,9,3,light),
                      (9,12,4,FRAME),(12,16,5,light)])
        elif a == 3:
            stack(c, [(0,3,0,FRAME),(3,9,1,WHITE),(9,11,2,light),
                      (11,13,2,FRAME),(13,16,4,VENT)])
        elif a == 0:
            rim(c,dx,dz,[(0,3,0,FRAME),(3,6,1,WHITE),(6,8,2,light),(8,11,2,FRAME)])
            if dz:
                c.box((6,11,2,10,12,14), light)
            else:
                c.box((2,11,6,14,12,10), light)
        else:
            rim(c,dx,dz,[(0,3,0,FRAME),(3,6,1,WHITE),(6,8,2,light),(8,11,2,FRAME)])
    elif code in "WT":
        c.case(CERAMIC if tower else COPPER, up=LID, down=LID)
    elif b >= mid-1 and y in (1,height-2):
        first = [(0,3,0,FRAME),(3,6,2,light),(6,14,0,WHITE),(14,16,1,FRAME)]
        if y > 1:
            first = [(16-end,16-start,i,t) for start,end,i,t in first]
        rim(c,dx,dz,first)
    elif tower and y in (2,12) and b >= 3:
        rim(c,dx,dz,[(0,2,1,FRAME),(2,6,0,WHITE),(6,10,2,light),(10,14,0,WHITE),(14,16,1,FRAME)])
    else:
        c.case(FRAME if code == "F" else WHITE, up=LID, down=FRAME)


ASSETS = ROOT / "assets/crust_to_cosmos"


def model(machine, loader):
    groups = defaultdict(list)
    parts, motion = machine.geometry()
    assert not motion
    for p,faces in parts.items():
        if faces:
            groups[tuple(map(tuple, faces))].append(p)
    return {"loader": NS + "advanced_" + loader, "machine": machine.name,
            "textures": {"particle": NS + "block/advanced_casing"}, "size": machine.size,
            "parts": [{"cells": cells, "faces": faces} for faces,cells in groups.items()],
            "motion": {}, "preview": []}


def mesh_asset(folder, name, data):
    body = json.dumps(data, separators=(",", ":")).replace('{"cells":', '\n{"cells":')
    return ASSETS / f"models/{folder}/{name}.json", (body + "\n").encode()


class FieldMachine(Machine):
    def assets(self):
        yield mesh_asset("block", self.name, model(self, "part"))
        yield ROOT / f"data/crust_to_cosmos/structure/multiblocks/{self.name}.nbt", self.nbt()


def build(name, sections):
    width = 2*len(sections[0].split())-1
    mid, height = width//2, len(sections)
    m = FieldMachine(name,(width,height,width))
    for (x,y,z),(code,role,face) in blueprint(sections).items():
        c = m.add(x,y,z, NS + MATERIAL[code])
        if role:
            front = MATERIAL[code] if code in "MQ" else "flux_" + HATCHES[role]
            c.case(FRAME, up=LID).port(role, face, tile(front))
        else:
            shape(c,code,x,y,z,mid,height)
    # Java animates inside this continuous clear radius. A whole-cell test
    # excludes clipping against walls and ensures accessible end plates.
    low, high, radius = (2,5,2) if mid == 5 else (3,12,1)
    for p in product(range(mid-radius,mid+radius+1),range(low,high),range(mid-radius,mid+radius+1)):
        assert p not in m.cells, p
    return m


def separator():
    return build("electromagnetic_separator",SEPARATOR)


def tower():
    return build("plasma_refining_tower",TOWER)
