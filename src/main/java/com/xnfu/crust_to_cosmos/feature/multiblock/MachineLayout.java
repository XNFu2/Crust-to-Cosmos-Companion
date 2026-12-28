package com.xnfu.crust_to_cosmos.feature.multiblock;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.io.IOException;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.ArrayList;

import static com.xnfu.crust_to_cosmos.feature.multiblock.CtcPartVisualRole.*;

/**
 * Read the packaged machine template once per type.
 * tools/multiblocks writes the collision boxes and external fittings on the template entries.
 * These are not placed in a block entity's NBT. Resolving the block palette is deferred until
 * registration is complete so that early IE registration is safe on dedicated servers.
 */
public abstract class MachineLayout implements CtcMultiblockStructure {
    private record Cell(int state, VoxelShape shape, CtcPartVisualRole role, Direction facing) {}

    private final String key;
    private final BlockPos size;
    private final BlockPos master;
    private final ListTag palette;
    private final Map<BlockPos, ResourceLocation> blueprint;
    private final Map<BlockPos, Cell> cells = new HashMap<>();
    private final Map<CtcPartVisualRole, List<BlockPos>> positions = new EnumMap<>(CtcPartVisualRole.class);
    private volatile BlockState[] states;

    protected MachineLayout(String key, BlockPos master) {
        this(key, master, "structure/multiblocks");
    }

    protected MachineLayout(String key, BlockPos master, String folder) {
        this.key = key;
        this.master = master;
        String path = "/data/crust_to_cosmos/" + folder + "/" + key + ".nbt";
        CompoundTag data;
        try (var stream = MachineLayout.class.getResourceAsStream(path)) {
            data = NbtIo.readCompressed(Objects.requireNonNull(stream, path), NbtAccounter.create(8L << 20));
        } catch (IOException ex) {
            throw new IllegalStateException("Invalid multiblock template " + path, ex);
        }
        size = vector(data, "size");
        palette = data.getList("palette", Tag.TAG_COMPOUND);
        Map<BlockPos, ResourceLocation> blocks = new LinkedHashMap<>();
        ListTag entries = data.getList("blocks", Tag.TAG_COMPOUND);
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag entry = entries.getCompound(i);
            BlockPos p = vector(entry, "pos");
            int state = entry.getInt("state");
            ResourceLocation id = ResourceLocation.parse(palette.getCompound(state).getString("Name"));
            blocks.put(p, id);
            var role = entry.contains("ctc_role") ? CtcPartVisualRole.valueOf(entry.getString("ctc_role"))
                    : switch (id.getPath()) {
                        case "light_engineering" -> LIGHT_ENG_ACCENT;
                        case "heavy_engineering" -> HEAVY_ENG_ACCENT;
                        default -> NONE;
                    };
            Direction face = entry.contains("ctc_face")
                    ? Objects.requireNonNull(Direction.byName(entry.getString("ctc_face"))) : Direction.SOUTH;
            cells.put(p, new Cell(state, shape(entry.getIntArray("ctc_bounds")), role, face));
            positions.computeIfAbsent(role, unused -> new ArrayList<>()).add(p);
        }
        blueprint = Collections.unmodifiableMap(blocks);
        if (!cells.containsKey(master)) throw new IllegalStateException("Missing master for " + key);
        positions.replaceAll((role, list) -> List.copyOf(list));
    }

    private static BlockPos vector(CompoundTag data, String name) {
        ListTag values = data.getList(name, Tag.TAG_INT);
        return new BlockPos(values.getInt(0), values.getInt(1), values.getInt(2));
    }

    private static VoxelShape shape(int[] boxes) {
        if (boxes.length == 0) return Shapes.block();
        VoxelShape result = Shapes.empty();
        for (int i = 0; i < boxes.length; i += 6) {
            result = Shapes.or(result, Block.box(boxes[i], boxes[i+1], boxes[i+2],
                    boxes[i+3], boxes[i+4], boxes[i+5]));
        }
        return result;
    }

    protected final List<BlockPos> ports(CtcPartVisualRole role) {
        return positions.getOrDefault(role, List.of());
    }

    protected final BlockPos single(CtcPartVisualRole role) {
        List<BlockPos> found = ports(role);
        if (found.size() != 1) throw new IllegalStateException(key + " expected one " + role + ", found " + found);
        return found.getFirst();
    }

    public final String machineKey() { return key; }
    public final int sizeX() { return size.getX(); }
    public final int sizeY() { return size.getY(); }
    public final int sizeZ() { return size.getZ(); }
    public final BlockPos masterPos() { return master; }
    public final BlockPos triggerPos() { return single(TRIGGER_PANEL); }
    public final BlockPos redstonePos() { return single(REDSTONE_SWITCH); }
    public final BlockPos comparatorPos() { return single(COMPARATOR_GAUGE); }
    public final Map<BlockPos, ResourceLocation> getBlueprint() { return blueprint; }

    @Override
    public final BlockState getTemplateState(BlockPos pos) {
        Cell cell = cells.get(pos);
        if (cell == null) return Blocks.AIR.defaultBlockState();
        BlockState[] cached = states;
        if (cached == null) {
            cached = new BlockState[palette.size()];
            for (int i = 0; i < cached.length; i++) {
                cached[i] = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), palette.getCompound(i));
            }
            states = cached;
        }
        return cached[cell.state()];
    }

    @Override
    public final VoxelShape getShape(BlockPos pos) {
        Cell cell = cells.get(pos);
        return cell != null ? cell.shape() : Shapes.block();
    }

    @Override
    public final CtcPartVisualRole getVisualRole(BlockPos pos) {
        Cell cell = cells.get(pos);
        return cell != null ? cell.role() : NONE;
    }

    @Override
    public final Direction getVisualFacing(BlockPos pos) {
        Cell cell = cells.get(pos);
        return cell != null ? cell.facing() : Direction.SOUTH;
    }
}
