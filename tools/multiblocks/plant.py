"""Wet circuit / crushing mill / electric smelter on a common reinforced raft."""
from mesh import Machine, Tile
from workshop import (ARC, BASE, BRASS, COIL, CONCRETE, COPPER, COVER, DARK, DIALS, DRIVE, GASKET,
                      EXC, FRAME, GLASS, LINING, MATERIALS, PANEL, RADIATOR, SHAFT, STEEL, VENT,
                      cabinet, controls, guard, plate, port, skin_base)

BRICK = Tile("stone_decoration/blastbrick")
REINFORCED = Tile("stone_decoration/blastbrick_reinforced")
FOOTING = Tile("stone_decoration/concrete_reinforced")
IG = "immersivegeology:"
METAL = IG + "sheetmetal_block_stainless_steel"
LINER = IG + "sheetmetal_block_hastelloy"
HOT = IG + "sheetmetal_block_tungsten"
FIRE = IG + "storage_block_industrial_refractory_brick"
KILN = IG + "storage_block_reinforced_refractory_brick"
HEAVY = IG + "engineering_block_tungsten"
PUMP = IG + "engineering_block_hastelloy"
GEAR = IG + "engineering_block_stainless_steel"
LIGHT = IG + "engineering_block_aluminum"
GRID = IG + "scaffolding_stainless_steel_standard"
TRUSS = IG + "scaffolding_tungsten_standard"


def foundation(m):
    for z in range(9):
        for x in range(15):
            edge = x in (0, 14) or z in (0, 8)
            anchor = x in (0, 4, 5, 9, 10, 14) or z in (0, 4, 8)
            material = "trconcrete" if anchor else "srconcrete"
            m.add(x, 0, z, IG + "storage_block_" + material).case(
                CONCRETE if anchor else FOOTING, up=FOOTING)
            # A low distribution gallery, kept accessible even under the raised equipment.
            component = GRID if x < 5 else TRUSS if x < 10 else KILN
            if x == 0 and 1 <= z <= 6 or x == 14 and z in (2, 5):
                component = MATERIALS["F"]
            elif x in (4, 10) and z == 0:
                component = MATERIALS["I"]
            elif x == 14 and z in (1, 6):
                component = IG + "crate_stainless_steel"
            elif x in (5, 9) and z == 8:
                component = MATERIALS["R"]
            elif x == 7 and z == 8:
                component = MATERIALS["H"]
            elif z == 0 and 6 <= x <= 8:
                component = HEAVY
            elif edge and x in (4, 10):
                component = PUMP if x == 4 else HEAVY
            c = m.add(x, 1, z, component)
            skin_base(c, x, z)
    # Lower service hatches break up the ventilation rails, leaving an unbroken
    # row of identical fittings only where it corresponds to real inputs.
    m.panel((1,1,8), "south", 3, 1, COVER)
    m.panel((6,1,8), "south", 3, 1, EXC.at(16,48))
    m.panel((11,1,8), "south", 3, 1, ARC.at(0,47))
    m.panel((3,1,0), "north", 3, 1, COVER)
    m.panel((13,1,0), "north", 3, 1, COVER)
    controls(m, (5,1,8), (9,1,8), (7,1,8))
    for x in (4, 10):
        port(m, (x,1,0), "PORT_INPUT_ITEM", "north")
    for z in range(1, 7):
        port(m, (0,1,z), "PORT_INPUT_FLUID", "west")
    for z in (1, 6):
        port(m, (14,1,z), "PORT_OUTPUT_ITEM", "east")
    port(m, (14,1,5), "PORT_OUTPUT_FLUID", "east")
    port(m, (14,1,2), "PORT_OUTPUT_GAS", "east")
    for x in (6, 7, 8):
        m.add(x, 2, 0, MATERIALS["C"]).case(STEEL)
        cabinet(m, (x,2,0), "north", PANEL.at((8-x)*16,0))
        port(m, (x,2,0), "PORT_ENERGY_HV", "up")


def tanks(m):
    # The six independent sight glasses line up directly over the respective feed couplings.
    for z in range(1, 7):
        c = m.add(0, 2, z, MATERIALS["G"])
        c.box((4, 0, 0, 16, 16, 16), STEEL, west=RADIATOR)
        for a, b in ((0, 3), (13, 16)):
            c.box((0, 0, a, 4, 16, b), STEEL, west=STEEL.at(a, 0))
        for a, b in ((0, 2), (14, 16)):
            c.box((0, a, 3, 4, b, 13), STEEL)
        c.box((0, 2, 3, 1, 14, 13), GLASS)
    for z in (1,4):
        plate(m,(0,2,z),"up",1,3)
    # Twin agitated baths with individual reduction gears and reinforced lids.
    for z0, cladding in [(1, LINER), (6, METAL)]:
        for x in (1, 2, 3):
            for z in range(z0, z0+3):
                for y in range(2, 5):
                    material = PUMP if x == 2 and z == z0+1 else cladding
                    m.add(x, y, z, material).case(STEEL, down=LINING)
        for face, origin in (("south", (1,4,z0+2)), ("north", (3,4,z0)),
                             ("west", (1,4,z0)), ("east", (3,4,z0+2))):
            if z0 == 1:
                plate(m, origin, face, 3, 3)
            else:
                m.panel(origin, face, 3, 3, BASE.at(80, 0))  # treated wood
        plate(m, (1,4,z0), "up", 3, 3)
        for x in (1, 2, 3):
            m.add(x, 5, z0+1, MATERIALS["V"] if x != 2 else GEAR).case(
                STEEL, north=RADIATOR)
        m.panel((1,5,z0+1), "south", 3, 1, COVER)
        m.add(2, 6, z0+1, LIGHT).case(LINING, up=RADIATOR, south=DRIVE, north=RADIATOR)
    # Inspection port in the last bath. The shaft is fixed to the vessel cover.
    c = m.cells[2,3,8]
    c.material = MATERIALS["G"]
    c.boxes.clear()
    guard(c, 2,3,2,2,3,3,bed=2,crown=2,side=2)
    m.motion("agitator", (39,53,134,41,65,136), SHAFT)
    m.motion("agitator", (35,51,134,45,53,136), COPPER)
    # Enclosed pump train between the baths. The copper supply headers land on casings.
    for x in range(1, 5):
        for z in (4,5):
            m.add(x, 2, z, PUMP).case(STEEL, up=RADIATOR)
            if x == 2:
                m.add(x, 3, z, MATERIALS["F"]).case(COPPER, west=COIL, east=COIL)
    for z in (1,2,3,6,7,8):
        m.add(4, 2, z, GEAR).case(STEEL, north=RADIATOR)
        if z in (2,7):
            m.add(4, 3, z, MATERIALS["F"]).case(COPPER, north=COIL, south=COIL)
    cabinet(m, (4,2,8), "south", DIALS)
    plate(m,(4,2,8),"up",1,1)


def mill(m):
    # Motor room under a raised feed box. The front opens only into the roller enclosure.
    for z in range(1, 7):
        for x in range(5, 10):
            for y in range(2, 5 if z >= 2 else 4):
                material = GEAR if x in (5,9) else HEAVY if y == 2 else METAL
                c = m.add(x,y,z,material)
                c.case(STEEL, north=RADIATOR if x in (5,9) else LINING,
                       west=LINING, east=LINING, south=DARK)
    for z in (7,8):
        for x in range(5,10):
            for y in (2,3,4):
                if x in (5,9) or y == 4:
                    m.add(x,y,z,HEAVY if y < 4 else HOT).case(STEEL)
                else:
                    c = m.add(x,y,z,MATERIALS["G"] if z == 8 else GEAR)
                    guard(c, x, y, 6, 8, 2, 3, bed=2, crown=2, side=1, glazing=z == 8)
    for x in (5,9):
        plate(m, (x,3,8), "south", 1, 2)
    plate(m,(5,4,8),"south",5,1)
    plate(m, (5,4,6), "up", 5, 3)
    m.panel((8,3,1), "north", 3, 1, COVER)
    plate(m, (5,4,3), "up", 5, 3)
    for x in (5,9):
        plate(m, (x,3,1), "north", 1, 2)
    for x in range(5,10):
        for z in range(3,6):
            m.add(x,5,z,HEAVY if x in (5,9) else METAL).case(
                STEEL, west=RADIATOR, east=RADIATOR)
    # Enclosed ribbed drive with the native generator jacket around the gearbox.
    for x in range(6,9):
        for z in range(3,6):
            m.add(x,6,z,GEAR if x == 7 else MATERIALS["V"]).case(
                RADIATOR, up=STEEL, north=LINING)
    plate(m, (6,6,3), "up", 3, 3)
    plate(m, (5,5,5), "south", 5,1)
    plate(m, (9,5,3), "north", 5,1)
    for x in (5,9):
        plate(m,(x,5,3),"up",1,3)
    m.panel((8,6,3), "north", 3, 1, COVER)
    m.cells[7,6,5].skin("south", DRIVE)
    # Three toothed sleeves on the same shaft. All end faces are capped.
    for x in (96,112,128):
        a, b = max(x,97), min(x+16,143)
        m.motion("mill", (a,41,121,b,55,135), LINING, south=STEEL, north=STEEL)
        for y in (37,55):
            m.motion("mill", (a+1,y,123,b-1,y+4,133), STEEL, up=GASKET, down=GASKET)
        for z in (117,135):
            m.motion("mill", (a+1,43,z,b-1,53,z+4), STEEL, south=GASKET, north=GASKET)


def smelter(m):
    # Refractory lower hearth, steel outer buttresses, central door and electrode.
    for x in range(10,15):
        for z in range(1,9):
            for y in range(2, 5 if z >= 2 else 4):
                if z == 8 and x == 12 and y < 4:
                    c = m.add(x,y,z,MATERIALS["G"])
                    guard(c, x, y, 12, 12, 2, 3, bed=2, crown=2, side=2)
                    continue
                outer = x in (10,14)
                material = HOT if outer else KILN if y == 4 else FIRE
                if outer and z in (2,6):
                    material = HEAVY
                c = m.add(x,y,z,material)
                if outer:
                    c.case(STEEL, east=LINING, north=RADIATOR)
                else:
                    c.case(BRICK, up=REINFORCED, south=BRICK if y < 4 else STEEL)
    for x in (10,14):
        plate(m,(x,4,8),"south",1,3)
        plate(m,(x,3,1),"north",1,2)
        plate(m,(x,4,6),"up",1,3)
        plate(m,(x,4,2),"up",1,4)
    plate(m,(11,4,8),"up",3,1)
    plate(m,(10,3,1),"up",5,1)
    plate(m,(14,4,8),"east",3,1)
    plate(m,(14,3,8),"east",2,2)
    plate(m,(14,3,1),"east",1,2)
    for x in (11,12,13):
        for z in range(2,8):
            m.add(x,5,z,KILN if z <= 4 else HOT).case(
                BRICK if z <= 4 else STEEL, up=STEEL)
    cabinet(m, (14,3,6), "east", VENT)
    m.panel((11,5,7), "south", 3, 1, COVER)
    plate(m, (11,5,2), "up", 3, 3)
    m.panel((11,4,8), "south", 3, 1, COVER)
    plate(m, (14,4,5), "east", 4, 3)
    plate(m, (11,5,5), "up", 3, 3)
    # Each flue has two complete brick courses, a riveted bottom collar and
    # an opaque grille at the top. Face strips use the same pixel density.
    for x in (11,13):
        c = m.add(x,6,3,KILN)
        c.box((0,0,0,16,4,16), FRAME)
        c.box((0,4,0,16,16,16), BRICK)
        c = m.add(x,7,3,KILN)
        c.box((0,0,0,16,12,16), BRICK.at(0,4))
        c.box((0,12,0,16,16,16), FRAME.at(0,12), up=RADIATOR)
    m.motion("electrode", (197,44,131,203,60,137), GASKET)
    m.motion("electrode", (197,60,131,203,70,137), GASKET)
    m.motion("electrode", (196,42,130,204,44,138), BRASS)


def plant():
    m = Machine("ore_processor", (15, 8, 9))
    foundation(m)
    tanks(m)
    mill(m)
    smelter(m)
    return m
