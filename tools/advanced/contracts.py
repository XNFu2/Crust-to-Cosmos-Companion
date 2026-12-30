"""Static API and registration guards for the two independent machines (not a Java runtime test)."""
import re

from .geometry import require

# Shared entry points can also register the original IE machines. Only the new machines,
# their common layout primitives and the two dedicated JEI categories must be IE-free.
SHARED_LAYOUT = {
    "feature/multiblock/MachineLayout", "feature/multiblock/CtcMultiblockStructure",
    "feature/multiblock/CtcPartVisualRole", "feature/multiblock/CtcStructureRegistry",
}
DEDICATED = SHARED_LAYOUT | {
    "core/network/AdvancedPanelPayload", "compat/jei/AdvancedMachineJeiCategory",
    "compat/jei/AssemblyJeiCategory",
}
IE = ("blusunrize/", "/feature/ieext/", "/client/ieext/", "/multiblock/MultiblockInventoryUtils")
CLIENT = ("net/minecraft/client/", "neoforge/client/", "crust_to_cosmos/client/", "mezz/jei/")
OLD = ("feature/ieext/advanced/", "client/ieext/Advanced")


def check_class(name, data, sources):
    for old in OLD:
        require(old not in name and old.encode() not in data, f"Obsolete class or reference in {name}: {old}")
    source = name.removesuffix(".class").split("$", 1)[0]
    if source.startswith(("feature/advanced/", "client/advanced/")):
        require(source in sources, f"Stale compiled class with no source: {name}")
    # The command itself must load without IE. Its optional Legacy nested class may use IE.
    if source in sources or name == "command/MultiblockCommands.class":
        check_dependencies(source, data)


def check_dependencies(source, data):
    forbidden = IE if source.startswith(("client/", "compat/jei/")) else IE + CLIENT
    for path in forbidden:
        require(path.encode() not in data, f"Unexpected reference in {source}: {path}")


def code(path):
    # These files use ordinary Java strings. Ignore comments and whitespace for wiring checks.
    text = re.sub(r"//[^\n]*|/\*.*?\*/", "", path.read_text(encoding="utf-8"), flags=re.S)
    return re.sub(r"\s+", "", text)


def contains(text, path, *fragments):
    for fragment in fragments:
        require(fragment in text, f"{path} is missing {fragment}")


def check_assembly_tool(src):
    # A successful write may still be vetoed. ItemStack.useOn cannot refund separate inventory stacks.
    contains(src, "AssemblyToolItem", "onItemUseFirst(", "AdvancedAssembly.inspect(", "getChunkNow(",
             "level.isUnobstructed(", "level.mayInteract(", "player.mayUseItemAt(",
             "BlockSnapshot.create(", "before.restore()", "player.getAbilities().instabuild")
    order = ("level.setBlock(", "EventHooks.onBlockPlace(", "inventory.findSlotMatchingItem(",
             "inventory.removeItem(slot,1)", "state.updateNeighbourShapes(")
    contains(src, "AssemblyToolItem", *order)
    offsets = [src.index(call) for call in order]
    require(offsets == sorted(offsets), "Assembly tool must recheck and debit stock after placement approval")


def check_upgrades(schedule, state):
    contains(schedule, "BatchSchedule", "validUpgrades(", "parallel+speed+efficiency<=4",
             *(f"{key}>=0&&{key}<=2" for key in ("parallel", "speed", "efficiency")))
    contains(state.replace("_", ""), "AdvancedState", "TANKCAPACITY=96000;")
    contains(state, "AdvancedState", "BANK=24,", "SLOTS=2*BANK", "LEGACY_BANK=16;",
             "inventory.deserializeNBT(reg,migrateInventory(", 'putInt("Slot",BANK+slot-LEGACY_BANK)',
             '"parallelUpgrades"', '"speedUpgrades"', '"efficiencyUpgrades"', "BatchSchedule.validUpgrades(")


def check_sources(java, machines, extras):
    sources = DEDICATED | {p.relative_to(java).with_suffix("").as_posix()
                           for d in ("feature/advanced", "client/advanced") for p in (java / d).rglob("*.java")}
    classes = {}
    for path in java.rglob("*.java"):
        name = path.relative_to(java).with_suffix("").as_posix()
        src = code(path)
        normalized = src.replace(".", "/")
        require(not any(p in normalized for p in OLD), f"Obsolete IE wiring in {name}")
        if name in sources:
            check_dependencies(name, normalized.encode())
            classes[path.stem] = src
    for name in DEDICATED:
        require((java / (name + ".java")).exists(), f"Missing {name}")
    check_assembly_tool(classes.get("AssemblyToolItem", ""))
    check_upgrades(classes["BatchSchedule"], classes["AdvancedState"])
    contains(classes["AdvancedMachine"], "components", *(f'"{key}"' for key in extras))
    require('"advanced_item"' not in classes["AdvancedClientInit"], "Obsolete item loader")
    contains(classes["AdvancedSocket"], "socket options", *(f'"{key}"' for key in extras))
    for name, expected in {
        "AdvancedSocket": ("proxyDisplay(", "be.displayState(", "continuesSurface(", "isBay(", "getChunkNow(", "BatchSchedule.validUpgrades(", "afterSwap(",
                           "BlockEvent.BreakEvent(", "EventHooks.onBlockPlace(", "invalidateCapabilities(",
                           "placeItemBackInInventory(", "snapshot.restore("),
        "AdvancedMachine": ('registerEntity(key+"_master",true)', 'registerEntity(key+"_dummy",false)',
                            '"legacy/v020"', '"legacy/v051"', '"structure/multiblocks"', "CtcStructureRegistry.register(layout)",
                            "newAdvancedPartBlock(", 'ITEMS.register("assembly_tool",AssemblyToolItem::new)',
                            "newAdvancedControllerBlock(", "newAdvancedRecipe.Serializer(",
                            "Capabilities.EnergyStorage.BLOCK", "Capabilities.ItemHandler.BLOCK",
                            "Capabilities.FluidHandler.BLOCK"),
        "AdvancedControllerBlock": ("AdvancedAssembly.form(", "AssemblyToolItem.build(",
                                    "if(!player.getMainHandItem().isEmpty())returnInteractionResult.PASS",
                                    "player.isShiftKeyDown()", "machine.togglePreview("),
        "AdvancedPartBlock": ('BooleanProperty.create("multiblockslave")', "HORIZONTAL_FACING",
                              "getTicker(", "getValue(PROXY)", "type!=machine.blockEntityType()",
                              "AdvancedAssembly.dismantle(level,master,player)", "getDrops(", "part.original()"),
        "AdvancedBlockEntity": ('"posInMB"', '"ctcAssembly"', "front.getOpposite()", "machine.legacy",
                                "state.readSaveNBT(", "state.writeSaveNBT(", "displayState(", "machine.previous",
                                '"blockAssembly"',
                                "invalidateCapabilities(", "tickServer("),
        "AdvancedAssembly": ("AdvancedSocket.fits(", "AdvancedSocket.count(", "AdvancedSocket.formed(",
                             "getBlueprint()", "getChunkNow(", "level.isInWorldBounds(",
                             "EventHooks.onBlockPlace(", "BlockEvent.BreakEvent(",
                             "level.isUnobstructed(", "getTemplateState(", "part.original()",
                             "dropExtraItems(", "caseSOUTH->Rotation.NONE", "caseWEST->Rotation.CLOCKWISE_90",
                             "caseEAST->Rotation.COUNTERCLOCKWISE_90", "caseNORTH->Rotation.CLOCKWISE_180"),
        "AdvancedLogic": ("AdvancedBatch.tick(", "layout.redstonePos()", "layout.comparatorPos()",
                          "layout.output", "job.results", "job.reserved"),
        "AdvancedBatch": ("BatchSchedule.largestFitting(", "BatchSchedule.upgraded(", "state.energy.pay(", "state.outputChanged"),
        "AdvancedUpgradeGameTests": ("@GameTestHolder(", "AdvancedSocket.swap(", "readSaveNBT(",
                                     "writeSaveNBT(", "AdvancedBatch.tick("),
        "AdvancedBatchGameTests": ('template="gametest_empty_16x18x16"', 'template="gametest_empty_16x12x16"',
                                   "Rotation.values()", "advanced_legacy_parts_restore_original_offsets"),
        "AdvancedBuildGameTests": ("@GameTestHolder(", "Rotation.values()", "GameType.SURVIVAL",
                                   "GameType.CREATIVE", "onItemUseFirst(", "BlockEvent.EntityPlaceEvent",
                                   "BlockEvent.BreakEvent", "controller_ignores_parts_and_respects_remote_protection"),
        "AdvancedState": ('"energy"', '"inventory"', '"tank"', '"job"', '"reserved"', '"results"', '"progress"'),
        "AdvancedRecipe": ("SizedIngredient", '"basePredicate"', '"count"', '"mode"', '"inputs"', '"outputs"',
                           '"fluid_input"', '"energy"', '"time"', "StreamCodec.composite("),
        "AdvancedMenu": ("BANK_SIZE=BANK", "MACHINE_SLOTS=SLOTS", "stillValid(", "clickMenuButton(", "newAdvancedPanelPayload("),
        "AdvancedClientInit": ("AdvancedScreen::new", "newAssemblyGuide(",
                               "setPreviewHandler(AdvancedPreview::toggle)", "AdvancedPreview.init(",
                               '"advanced_part"', 'json.get("controller")'),
        "AdvancedPreview": ("AdvancedMachine.rotation(", "layout.world(", "AdvancedSocket.preview(", "AdvancedSocket.fits(",
                            "getChunkNow(", "AdvancedPreview::render", "AdvancedPreview::hud"),
        "FusionPanels": ("AdvancedSocket.surfaceState(", "AdvancedSocket.continuesSurface(", "VISIBLE.shouldConnect("),
        "AdvancedModel": ("getModelData(", "getQuads(", "AdvancedSocket.proxyDisplay(", "getBlockModel(", "getRenderTypes("),
        "AdvancedScreen": ("handleInventoryButtonClick(",),
        "AssemblyGuide": ("getBlueprint()",),
        "AdvancedMachineJeiCategory": ("recipe.inputs()", "recipe.outputs()", "recipe.fluidInput()"),
        "AssemblyJeiCategory": ("AssemblyGuide.materials(", "machine.item()"),
    }.items():
        contains(classes.get(name, ""), name, *expected)

    for name, (size, controller, _, materials) in machines.items():
        width = size[0]
        old = 3 if name == "electromagnetic_separator" else 2
        contains(classes["AdvancedMachine"], name,
                 f'"{name}","{controller}",newBlockPos({width//2},2,{width-1}),newBlockPos({old},1,{old*2})',
                 *(f'"{part}"' for part in materials))
    boot = code(java / "CrustToCosmosCompanion.java")
    contains(boot, "Bootstrap", "AdvancedMachine.register(", "AdvancedClientInit.init(",
             "IeExtRegistration.init(", "OreProcessorRegistration.init(")
    require(boot.index("AdvancedMachine.register(") < boot.index('isLoaded("immersiveengineering")'),
            "Advanced registration must be independent of the IE check")
    contains(code(java / "core/registry/ModRegistry.java"), "Creative tab", "AdvancedMachine.addToTab(")
    contains(code(java / "command/MultiblockCommands.java"), "Command", "instanceofAdvancedMachine.Layout",
             "machine.form(")
    require("@GameTestHolder" not in code(java / "test/MultiblockGameTests.java"),
            "IE-only tests must not be auto-loaded without IE")
    network = code(java / "core/network/ModNetwork.java")
    contains(network, "Network", "playToClient(AdvancedPanelPayload.TYPE", "payload.window()", "payload.master()")
    jei = code(java / "compat/jei/CtcJeiPlugin.java")
    contains(jei, "JEI", "newAssemblyJeiCategory(", "newAdvancedMachineJeiCategory(",
             "machine.item()", "machine.controller()", "MachineJeiHandlers.registerAdvanced(",
             "getAllRecipesFor(machine.type())", "addRecipes(AssemblyJeiCategory.TYPE")
    for path, count in [("feature/ieext/common/IeExtRegistration", 4),
                        ("feature/oreprocessor/multiblock/OreProcessorRegistration", 1)]:
        src = code(java / (path + ".java"))
        require(src.count("MultiblockHandler.registerMultiblock(") == count and "AdvancedMachine" not in src,
                f"Expected {count} original registrations in {path}")
    require("AdvancedMachine" not in code(java / "client/ieext/IeExtClientInit.java"), "Stale IE client registration")

    gui = "gui.crust_to_cosmos.advanced."
    labels = {gui + k for k in ("primary", "secondary", "refining", "switch", "locked", "current_parallel", "assembly",
                                "build", "hologram", "built", "missing", "wrong")}
    labels.update(gui + "direction." + face for face in ("north", "east", "south", "west"))
    labels.update("item.crust_to_cosmos.assembly_tool" + suffix for suffix in ("", ".use", ".preview", ".confirm"))
    for src in classes.values():
        labels.update(gui + k for k in re.findall(r'"(bay_[a-z_]+)"', src))
        labels.update(gui + k for k in re.findall(r'\blabel\("([a-z_]+)"', src))
    labels.update("gui.crust_to_cosmos.common." + s for s in
                  ("input", "output", "empty_tank", "shift_click_clear", "export_on", "export_off"))
    status = re.search(r"enumStatus\{([A-Z_,]+)}", classes["AdvancedState"])
    require(status, "Missing status names")
    labels.update(gui + "status." + s.lower() for s in status[1].split(","))
    labels.update("message.crust_to_cosmos.advanced." + s for s in
                  ("custom_part", "installed", "module_limit", "formed", "unloaded", "obstructed", "missing", "occupied",
                   "legacy", "enabled", "disabled",
                   "blocked", "denied", "protected", "wrong", "ready", "partial", "preview_on", "preview_off"))
    print(f"Source: {len(sources)} independent classes and shared layout files, original 4 + 1 IE registrations")
    return sources, labels
