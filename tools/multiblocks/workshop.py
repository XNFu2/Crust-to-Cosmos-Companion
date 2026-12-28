"""The press, automatic workbench, pressure vessel and battery room. Front = +Z."""
from mesh import FACES, Machine, Tile

BASE = Tile("multiblocks/multiblock_base")
PANEL = Tile("multiblocks/multiblock_components")
ARC = Tile("multiblocks/arc_furnace")
DIESEL = Tile("multiblocks/diesel_generator")
# Regions correspond to the original IE OBJ parts. X and Y are texels, not grid
# cells. In particular the fluid coupling sits 3 px beyond the preceding frame.
DIALS = PANEL.at(48, 80)        # 16×24 squeezer face, used only by instrument()
VENT = PANEL.at(0, 80)         # 16×24 ventilated cabinet
SWITCHGEAR = PANEL.at(16, 80)
EXC = Tile("multiblocks/excavator")
DRIVE = Tile("multiblocks/crusher", 68, 42)  # complete motor winding cover
COVER = Tile("multiblocks/metal_press", 0, 12)   # 48×16 cross member
CONTACT = PANEL.at(0, 64)
RS = PANEL.at(96, 48)
GAUGE = BASE.at(112, 96)       # small enclosure for the comparator's four lamps
STEEL = BASE.at(16, 64)        # inside of the 80×48 steel plate, no inset cap
LINING = BASE.at(48, 64)
FRAME = COVER.at(16, 0)
RADIATOR = Tile("metal_decoration/radiator")
COPPER = Tile("metal/sheetmetal_copper")
COIL = Tile("metal_decoration/coil_lv_side")
GLASS = Tile("window_glass")
SHAFT = Tile("multiblocks/squeezer", 11, 0)
# The straight shaft ends at row 12, before the foot of the IE piston.
LONG_SHAFT = SHAFT.below(12, SHAFT)
DARK = Tile("multiblocks/diesel_generator", 74, 42)
CONCRETE = Tile("stone_decoration/concrete_reinforced_tile")
BRASS = Tile("metal_decoration/coil_mv_side")
GASKET = Tile("metal_decoration/coil_hv_side")

MATERIALS = {
    "H": "heavy_engineering", "L": "light_engineering", "R": "rs_engineering",
    "S": "steel_scaffolding_standard", "P": "minecraft:piston", "V": "radiator",
    "C": "coil_hv", "I": "chute_steel", "F": "fluid_pipe", "G": "steel_window",
    "T": "sheetmetal_steel", "A": "slab_sheetmetal_steel", "B": "blueprint_shelf",
    "E": "sheetmetal_electrum", "K": "capacitor_hv", "W": "treated_wood_horizontal"
}


def port(m, p, role, side):
    tile = {"PORT_INPUT_ITEM": PANEL.at(48, 16), "PORT_OUTPUT_ITEM": PANEL.at(48, 32),
            "PORT_INPUT_FLUID": PANEL.at(99, 0), "PORT_OUTPUT_FLUID": PANEL.at(99, 16),
            "PORT_OUTPUT_GAS": PANEL.at(99, 16), "PORT_ENERGY_HV": CONTACT,
            "REDSTONE_SWITCH": RS, "COMPARATOR_GAUGE": GAUGE}[role]
    m.cells[p].port(role, side, tile)


def controls(m, rs, comparator, trigger, rear=False):
    port(m, rs, "REDSTONE_SWITCH", "south")
    port(m, comparator, "COMPARATOR_GAUGE", "north" if rear else "south")
    m.cells[trigger].role = "TRIGGER_PANEL"


def rail(x, z, face, *, sill=False):
    # The holes in IE's 80 px girder are spaced 6 px apart. Advance the UV
    # with the face direction and wrap after 48 px, never inside a hole.
    _, _, axis, sign, _, _ = FACES[face]
    i = (x if axis == 0 else z) * sign
    grating = BASE.at(12 + (16*i) % 48, 96)
    # The 8 rows directly above the grating belong to a recessed crusher lid.
    return FRAME.below(8, grating) if sill else grating


def skin_base(cell, x, z):
    cell.case(STEEL, down=LINING, **{
        face: rail(x, z, face, sill=True) for face in ("north", "east", "south", "west")
    })


def beam_tile(i, width):
    # 48×16 steel crosshead, with the original end caps and unscaled centre.
    return COVER.at(0 if i == 0 else 32 if i == width-1 else 16, 0)


def plate(m, origin, face, width, height):
    """Extend a flush IE beam in both axes. Only the perimeter gets rivets.

    Each 16px source has two 4px edges and an 8px plain web. Keep the
    outer halves and repeat the web at internal joints. This avoids both
    the recessed hatch in multiblock_base and a seam at every block.
    """
    assert width >= 1 and height >= 1
    _, _, u, du, v, dv = FACES[face]
    for i in range(width):
        beam = GAUGE if width == 1 else beam_tile(i, width)
        web = beam.at(0, 4)
        for j in range(height):
            p = list(origin)
            p[u] += du*i
            p[v] += dv*j
            if height == 1:
                surface = beam
            else:
                upper = beam if j == 0 else web
                lower = beam.at(0, 8) if j == height-1 else web
                surface = upper.below(8, lower)
            m.cells[tuple(p)].skin(face, surface)


def cabinet(m, p, face, surface=DIALS):
    m.instrument(p, face, surface, rail(p[0], p[2], face))


def guard(c, x, y, left, right, bottom, top, *, bed=3, crown=2, side=2, glazing=True):
    """Recessed, continuous inspection glass, with a real sill and jambs on all edges."""
    lo, hi = (bed if y == bottom else 0), (16 - crown if y == top else 16)
    if lo:
        c.box((0, 0, 0, 16, lo, 16), STEEL, south=BASE.at(16, 96-lo), up=LINING)
    if hi < 16:
        c.box((0, hi, 0, 16, 16, 16), STEEL, south=BASE.at(16, 48), down=LINING)
    a, b = side if x == left else 0, 16-side if x == right else 16
    if a:
        c.box((0, lo, 0, a, hi, 16), STEEL, south=BASE.at(0,64))
    if b < 16:
        c.box((b, lo, 0, 16, hi, 16), STEEL, south=BASE.at(64+b,64))
    if glazing:
        c.box((a, lo, 14, b, hi, 15), GLASS)


def press():
    # Ten parallel tool stations. The side cabinet accepts mixed stock and the rear
    # chutes map one-to-one to dies, in increasing X as viewed through the guard.
    m = Machine("heavy_metal_press", (12, 4, 4))
    m.layers([
        "HSSSSHHSSSSH STHHTSSTHHTS HSSSSHHSSSSH RTHHTHHTHHTR",
        "HIIIIIIIIIIH ILTLTLLTLTLI HTTTTHHTTTTH HGGGGGGGGGGH",
        "CTTTTTTTTTTV HVVLHVVHLVVH HLLLHHHHLLLH HGGGGGGGGGGH",
        "............ .TVVTTTTVVT. HHHHHHHHHHHH HPPPPPPPPPPH"
    ], MATERIALS)
    for (x, y, z), c in m.cells.items():
        if y == 0:
            skin_base(c, x, z)
        elif z == 3 and 1 <= x <= 10 and y < 3:
            guard(c, x, y, 1 if x <= 5 else 6, 5 if x <= 5 else 10, 1, 2,
                  bed=4, crown=2, side=1)
            if y == 2:
                c.box((2, 10, 1, 14, 14, 13), LINING, south=STEEL)
                c.box((3, 8, 2, 13, 10, 12), BRASS)
        elif z == 2 and 1 <= x <= 10 and y < 3:
            c.case(STEEL, south=LINING)
        else:
            c.case(STEEL)
    for x,side in ((0,"west"),(11,"east")):
        plate(m,(x,2,3),"south",1,2)
        m.cells[x,3,3].skin("south", COVER.at(0 if x==0 else 32,0))
        # The rear corner steps down by one block. A rectangular cheek
        # ends at the step; the lower cabinet has its own lid and grille.
        plate(m,(x,3,2 if x == 0 else 3),side,2,3)
        plate(m,(x,3,2),"up",1,2)
        plate(m,(x,2,1),"up",1,1)
        m.cells[x,3,2].skin("north",EXC.at(0,32))
        m.cells[x,2,1].skin(side,DRIVE)
        m.cells[1 if x==0 else 10,3,1].skin(side,GAUGE)
        m.cells[x,2,0].skin(side, EXC.at(0,0) if x==0 else EXC.at(0,32))
        m.cells[x,2,0].skin("north", DRIVE)
        cabinet(m,(x,1,0),side, DIALS if x==0 else SWITCHGEAR)
        cabinet(m,(x,1,0),"north",VENT)
    for x in (1,6):
        plate(m,(x,3,1),"up",5,3)
        plate(m,(x+4,3,1),"north",5,1)
        plate(m,(x,2,0),"up",5,1)
    # Keep the working bed uninterrupted under the dies. The two full
    # instrument faces are on the sides, immediately above the feed cabinets.
    controls(m, (0,0,3), (11,0,3), (5,0,3))
    port(m, (0,1,1), "PORT_INPUT_ITEM", "west")
    port(m, (11,1,1), "PORT_OUTPUT_ITEM", "east")
    port(m, (0,2,0), "PORT_ENERGY_HV", "up")
    for j in range(10):
        name, x = f"ram{j}", (j+1)*16
        stamp = Tile("ctc/station_numbers", j%5*16, j//5*16)
        port(m, (j+1,1,0), "PORT_INPUT_ITEM", "north")
        m.cells[j+1, 2, 0].skin("north", stamp)
        m.cells[j+1, 3, 3].skin("south", stamp)
        m.cells[j+1, 2, 2].skin("south", EXC.at(0,32))
        m.motion(name, (x+5, 32, 52, x+11, 45, 58), LONG_SHAFT)
        m.motion(name, (x+3, 30, 50, x+13, 32, 60), LINING)
        m.motion(name, (x+2, 28, 49, x+14, 30, 61), BRASS)
        m.motion(name, (x+1, 25, 49, x+15, 28, 61), STEEL, south=FRAME)
        m.motion(name, (x+3, 24, 50, x+13, 25, 60), GASKET)
    return m


def assembler():
    m = Machine("precision_assembler", (5, 3, 4))
    m.layers([".SHS. FTTTS HSSSH RSLSR",
              ".BHB. TLHLT ILHLI FGHHV", "..... .LHC. .TVT. .AAA."], MATERIALS)
    for (x, y, z), c in m.cells.items():
        if y == 0:
            skin_base(c, x, z)
        elif y == 1 and z == 3 and 1 <= x <= 3:
            guard(c, x, y, 1, 3, 1, 1, bed=2, crown=1, side=1)
            c.box((1 if x == 1 else 0, 13, 3, 15 if x == 3 else 16, 15, 7), LINING)
        elif y == 2 and z == 3:
            # The upper and lower rails belong to one 48×48 treated-wood workbench.
            c.box((0, 0, 0, 16, 8, 16), STEEL, up=beam_tile(x-1,3),
                  west=DIESEL.at(48,8), east=DIESEL.at(80,8),
                  south=BASE.at(80+(x-1)*16,0))
        elif z == 3 and x == 0:
            c.box((0, 0, 0, 16, 16, 12), STEEL, south=RADIATOR)
            for a, b in [(0, 4), (12, 16)]:
                c.box((a, 0, 12, b, 16, 16), STEEL, south=STEEL.at(a, 0))
            for a, b in [(0, 2), (14, 16)]:
                c.box((4, a, 12, 12, b, 16), STEEL)
            c.box((4, 2, 15, 12, 14, 16), GLASS)
        elif z == 2 and 1 <= x <= 3 and y == 1:
            c.case(LINING, south=BASE.at(80+(x-1)*16,16))
        else:
            c.case(STEEL)
    # The step hides the lower eight pixels. Use the native narrow steel angle.
    m.panel((1,2,2), "south", 3, 1, DIESEL.at(48,8))
    m.panel((3,2,1), "north", 3, 1, COVER)
    plate(m,(1,2,1),"up",2,2)
    plate(m,(3,2,2),"up",1,1)
    for x in (1, 2, 3):
        m.cells[x,0,3].skin("south", BASE.at(80+(x-1)*16,40).below(8, rail(x,3,"south")))
        m.cells[x,1,0].skin("north", BASE.at(80+(3-x)*16,0))
        m.cells[x,1,0].skin("up", COVER.at(16*(x-1),0))
        m.cells[x,0,0].skin("north", BASE.at(80+(3-x)*16,40).below(8, rail(x,0,"north")))
    cabinet(m, (4,1,1), "east", VENT)
    m.cells[4,1,3].skin("south", EXC.at(0,0))
    m.cells[0,1,1].skin("west", EXC.at(0,32))
    m.cells[1,1,0].skin("west",GAUGE)
    m.cells[3,1,0].skin("east",GAUGE)
    plate(m,(1,2,1),"west",2,1)
    plate(m,(3,2,2),"east",2,1)
    plate(m,(4,1,1),"up",1,3)
    plate(m,(0,1,1),"up",1,2)
    m.cells[4,1,3].skin("east",DRIVE)
    for x in (0,4):
        m.cells[x,1,1].skin("north",GAUGE)
    # Map the same full depth faces across the sight glass's separate jambs.
    m.cells[0,1,3].skin("up",GAUGE).skin("west",DRIVE)
    controls(m, (0, 0, 3), (4, 0, 3), (2, 1, 3))
    port(m, (0, 1, 2), "PORT_INPUT_ITEM", "west")
    port(m, (4, 1, 2), "PORT_OUTPUT_ITEM", "east")
    port(m, (0, 0, 1), "PORT_INPUT_FLUID", "west")
    port(m, (3, 2, 1), "PORT_ENERGY_HV", "up")
    for i, x in enumerate((27, 53)):
        # An X carriage travels on the guide. Only the tool below it moves vertically.
        m.motion(f"carriage{i}", (x-5, 27, 50, x+5, 31, 58), STEEL, south=STEEL)
        m.motion(f"head{i}", (x-3, 24, 51, x+3, 29, 57), COPPER)
        m.motion(f"head{i}", (x-2, 22, 52, x+2, 24, 56), SHAFT)
        m.motion(f"head{i}", (x-1, 21, 53, x+1, 22, 55), GASKET)
    return m


def vessel():
    m = Machine("universal_processor", (5, 5, 3))
    m.layers(["SSISS SHHHS .SRS.", "FTRTI FHLHF .WHW.", ".THT. .LHL. .WGW.",
              ".TTT. .HPH. .TTT.", "..... .VCV. ....."], MATERIALS)
    for (x, y, z), c in m.cells.items():
        if y == 0:
            skin_base(c, x, z)
        elif x == 2 and z == 2 and y < 3:
            guard(c, x, y, 2, 2, 1, 2, bed=2, crown=2, side=1)
        elif x in (0, 4):
            c.case(STEEL)
        elif y == 4:
            c.case(STEEL, east=DRIVE, west=DRIVE)
        elif y == 3:
            c.case(STEEL)
        elif z == 1 and x == 2:
            c.case(LINING, south=RADIATOR)
        else:
            c.case(STEEL)
    # Continuous jacket around the vessel with a reinforced viewing strip.
    for side, origin in (("west", (1, 3, 0)), ("east", (3, 3, 2)),
                         ("north", (3, 3, 0))):
        m.panel(origin, side, 3, 3, BASE.at(80, 0))
    for x in (1, 3):
        for y in (1, 2, 3):
            m.cells[x,y,2].skin("south", BASE.at(80 + (x-1)*16, (3-y)*16))
    m.cells[2,3,2].skin("south", BASE.at(96, 0))
    plate(m,(1,3,0),"up",3,3)
    for x, face in ((0,DIALS),(4,VENT)):
        cabinet(m,(x,1,1),"south",face)
        cabinet(m,(x,1,0),"north",SWITCHGEAR)
        plate(m,(x,1,0),"up",1,2)
    m.panel((1,4,1), "south", 3, 1, EXC.at(16,48))
    m.panel((3,4,1), "north", 3, 1, COVER)
    controls(m, (2,0,2), (2,1,0), (2,1,2), True)
    m.cells[2,1,1].role = "MODE_CHAMBER"
    for z in (0, 1):
        port(m, (0,1,z), "PORT_INPUT_FLUID", "west")
    port(m, (2,0,0), "PORT_INPUT_ITEM", "north")
    port(m, (4,1,0), "PORT_OUTPUT_ITEM", "east")
    port(m, (4,1,1), "PORT_OUTPUT_FLUID", "east")
    port(m, (2,4,1), "PORT_ENERGY_HV", "up")
    m.panel((1,4,1), "up", 3, 1, PANEL.at(0,48))
    # Tooling is interchangeable. Only the squeezer die is present in the manual.
    m.motion("die", (37, 35, 36, 43, 50, 42), LONG_SHAFT)
    m.motion("die", (37, 50, 36, 43, 55, 42), SHAFT)
    m.motion("die", (35, 33, 34, 45, 35, 44), COPPER)
    m.motion("die", (33, 30, 33, 47, 33, 45), STEEL)
    m.motion("nozzle", (36, 39, 35, 44, 52, 43), STEEL, preview=False)
    m.motion("nozzle", (38, 34, 37, 42, 39, 41), COPPER, preview=False)
    m.motion("nozzle", (39, 32, 38, 41, 34, 40), SHAFT, preview=False)
    m.motion("spindle", (39, 32, 38, 41, 47, 40), LONG_SHAFT, preview=False)
    m.motion("spindle", (39, 22, 38, 41, 32, 40), SHAFT, preview=False)
    m.motion("spindle", (34, 20, 38, 46, 22, 40), COPPER, preview=False)
    for x in (36, 44):
        m.motion("columns", (x-2, 32, 37, x+2, 47, 41), COIL, preview=False)
        m.motion("columns", (x-1, 20, 38, x+1, 32, 40), COPPER, preview=False)
    return m


def bank():
    m = Machine("hv_capacitor_bank", (7, 3, 3))
    m.layers(["HSSRSSH SHHHHHS HSSRSSH", "KKETEKK CKKKKKC EGEHEGE",
              ".AAAAA. VCECECV .AAAAA."], MATERIALS)
    shell = Tile("metal_device/capacitor_hv_side_none")
    for (x, y, z), c in m.cells.items():
        if y == 0:
            skin_base(c, x, z)
        elif y == 1 and z == 2 and x in (1, 3, 5):
            # Three protected charge meters, four graduations per cell.
            c.box((0, 0, 0, 16, 16, 12), LINING, south=RADIATOR)
            c.box((0, 0, 12, 16, 4, 16), STEEL, south=shell.at(0, 12))
            c.box((0, 12, 12, 16, 16, 16), STEEL, south=shell)
            c.box((0, 4, 12, 2, 12, 16), LINING)
            c.box((14, 4, 12, 16, 12, 16), LINING)
            c.box((2, 4, 15, 14, 12, 16), GLASS)
        elif y == 2 and z != 1:
            # The half-height weather hood uses the entire 8px steel angle,
            # never the upper half of a capacitor or socket.
            c.box((0, 0, 0, 16, 8, 16), STEEL,
                  south=DIESEL.at(48 if x==1 else 80 if x==5 else 64,8),
                  north=DIESEL.at(48 if x==5 else 80 if x==1 else 64,8),
                  up=beam_tile(x-1,5), west=DIESEL.at(48,8), east=DIESEL.at(80,8))
        elif y == 2:
            c.case(STEEL, south=COIL if x % 2 else RADIATOR, north=COIL if x % 2 else RADIATOR,
                   up=GAUGE, west=EXC.at(0,32), east=EXC.at(0,32))
        else:
            c.case(shell, up=STEEL)
    for x in (0,6):
        plate(m,(x,1,0),"up",1,3)
    for x in (0,2,4,6):
        cabinet(m,(x,1,2),"south",DIALS if x in (0,6) else VENT)
    controls(m, (3,0,2), (3,0,0), (3,1,2), True)
    for x in (1, 3, 5):
        m.cells[x,2,1].port("CAP_PORT", "up", Tile("metal_device/capacitor_hv_up_in"))
    for x, z, side in [(0,0,"west"), (0,1,"west"), (6,0,"east"), (6,1,"east"),
                       (1,0,"north"), (5,0,"north")]:
        m.cells[x,1,z].port("CAP_PORT", side, Tile("metal_device/capacitor_hv_side_in"))
    return m
