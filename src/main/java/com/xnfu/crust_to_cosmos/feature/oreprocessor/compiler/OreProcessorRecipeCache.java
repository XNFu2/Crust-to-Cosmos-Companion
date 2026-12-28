package com.xnfu.crust_to_cosmos.feature.oreprocessor.compiler;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Runtime O(1) cache for compiled ore processing routes on both server and client.
 * Client cache receives snapshots via {@code OreProcessorRoutesPayload} and can trigger
 * soft-dependency refresh hooks (such as JEI).
 */
public final class OreProcessorRecipeCache {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private static volatile OreRouteCompiler.CompilationResult serverResult = emptyResult();
    private static volatile Map<ResourceLocation, CompiledOreRoute> serverById = Map.of();

    private static volatile List<CompiledOreRoute> clientRoutes = List.of();
    private static volatile Map<ResourceLocation, CompiledOreRoute> clientById = Map.of();
    private static volatile Consumer<List<CompiledOreRoute>> clientRefreshListener = routes -> {};
    private static final AtomicInteger CLIENT_GENERATION = new AtomicInteger(1);

    private OreProcessorRecipeCache() {
    }

    private static OreRouteCompiler.CompilationResult emptyResult() {
        return new OreRouteCompiler.CompilationResult(
                List.of(), Map.of(), Map.of(), Map.of(), Set.of(),
                new FoundryMoldRegistry(),
                new OreRouteCompiler.CompilationStats(0, 0, 0, 0, 0, 0, 0, 0)
        );
    }

    public static synchronized OreRouteCompiler.CompilationStats compileServer(MinecraftServer server) {
        try {
            OreProcessorOverrideLoader.OverrideData overrides =
                    OreProcessorOverrideLoader.load(server.getResourceManager());
            OreRouteCompiler.CompilationResult compiled =
                    OreRouteCompiler.compile(server.getRecipeManager(), overrides);

            Map<ResourceLocation, CompiledOreRoute> byId = new HashMap<>(compiled.routes().size() * 2);
            for (CompiledOreRoute r : compiled.routes()) {
                byId.put(r.routeId(), r);
            }
            serverResult = compiled;
            serverById = Collections.unmodifiableMap(byId);
            return compiled.stats();
        } catch (Throwable t) {
            CrustToCosmosCompanion.LOGGER.error("[OreProcessor] Recipe compilation failed", t);
            return serverResult.stats();
        }
    }

    public static void clearServer() {
        serverResult = emptyResult();
        serverById = Map.of();
    }

    public static List<CompiledOreRoute> getAllRoutes() {
        return serverResult.routes();
    }

    public static List<CompiledOreRoute> getRoutesForInput(Item item) {
        return serverResult.routesByInput().getOrDefault(item, List.of());
    }

    public static double getGradeMultiplier(Item item) {
        return serverResult.gradeMultipliers().getOrDefault(item, 1.0);
    }

    public static String getMineralId(Item item) {
        return serverResult.itemToMineral().get(item);
    }

    public static CompiledOreRoute getRouteById(ResourceLocation id) {
        if (id == null) {
            return null;
        }
        return serverById.get(id);
    }

    public static boolean isValidPrimaryInput(ItemStack stack) {
        return !stack.isEmpty() && serverResult.routesByInput().containsKey(stack.getItem());
    }

    public static boolean isKnownAdditive(ItemStack stack) {
        return !stack.isEmpty() && serverResult.knownAdditives().contains(stack.getItem());
    }

    public static FoundryMoldRegistry getMoldRegistry() {
        return serverResult.moldRegistry();
    }

    public static OreRouteCompiler.CompilationStats getStats() {
        return serverResult.stats();
    }

    // --- Client Snapshot ---

    public static void setClientRefreshListener(Consumer<List<CompiledOreRoute>> listener) {
        clientRefreshListener = listener != null ? listener : routes -> {};
    }

    public static void applyClientRoutes(List<CompiledOreRoute> routes) {
        List<CompiledOreRoute> copy = List.copyOf(routes);
        Map<ResourceLocation, CompiledOreRoute> byId = new HashMap<>(copy.size() * 2);
        for (CompiledOreRoute r : copy) {
            byId.put(r.routeId(), r);
        }
        clientRoutes = copy;
        clientById = Collections.unmodifiableMap(byId);
        CLIENT_GENERATION.incrementAndGet();
        clientRefreshListener.accept(copy);
    }

    public static int getClientGeneration() {
        return CLIENT_GENERATION.get();
    }

    public static List<CompiledOreRoute> getClientRoutes() {
        return clientRoutes;
    }

    public static CompiledOreRoute getClientRouteById(ResourceLocation id) {
        return id != null ? clientById.get(id) : null;
    }

    public static void clearClient() {
        clientRoutes = List.of();
        clientById = Map.of();
        CLIENT_GENERATION.incrementAndGet();
    }

    // --- Debug Dump ---

    public static Path dumpToFile(MinecraftServer server, String mineralFilter) throws IOException {
        Path dir = server.getServerDirectory().resolve("kubejs").resolve("logs");
        Files.createDirectories(dir);
        Path outFile = dir.resolve("ore_processor_dump.json");

        String filter = mineralFilter == null ? "" : mineralFilter.trim().toLowerCase(Locale.ROOT);
        JsonObject root = new JsonObject();
        OreRouteCompiler.CompilationStats stats = serverResult.stats();
        JsonObject statsObj = new JsonObject();
        statsObj.addProperty("total_routes", stats.totalRoutes());
        statsObj.addProperty("mineral_count", stats.mineralCount());
        statsObj.addProperty("scanned_recipes", stats.scannedRecipes());
        statsObj.addProperty("skipped_recipes", stats.skippedRecipes());
        statsObj.addProperty("blacklist_hits", stats.blacklistHits());
        statsObj.addProperty("override_routes", stats.overrideRoutes());
        statsObj.addProperty("molten_metal_count", stats.moltenMetalCount());
        statsObj.addProperty("compile_time_ms", stats.compileTimeMs());
        root.add("stats", statsObj);

        JsonArray routesArr = new JsonArray();
        for (CompiledOreRoute r : serverResult.routes()) {
            if (!filter.isEmpty() && !r.mineralId().toLowerCase(Locale.ROOT).contains(filter)) {
                continue;
            }
            JsonObject ro = new JsonObject();
            ro.addProperty("route_id", r.routeId().toString());
            ro.addProperty("mineral", r.mineralId());
            ro.addProperty("category", r.category().getId());
            ro.addProperty("representative_input", BuiltInRegistries.ITEM.getKey(r.representativeInput().getItem()).toString());
            ro.addProperty("base_energy_fe", r.baseEnergy());
            ro.addProperty("base_time_ticks", r.baseTimeTicks());
            ro.addProperty("priority_score", r.priorityScore());

            JsonArray adds = new JsonArray();
            for (CompiledOreRoute.AdditiveCost a : r.additives()) {
                JsonObject ao = new JsonObject();
                ao.addProperty("item", BuiltInRegistries.ITEM.getKey(a.displayStack().getItem()).toString());
                ao.addProperty("net_per_unit", a.netAmountPerUnit());
                adds.add(ao);
            }
            ro.add("additives", adds);

            JsonArray fIn = new JsonArray();
            for (FluidStack fs : r.fluidInputs()) {
                JsonObject fo = new JsonObject();
                fo.addProperty("fluid", BuiltInRegistries.FLUID.getKey(fs.getFluid()).toString());
                fo.addProperty("amount_mb", fs.getAmount());
                fIn.add(fo);
            }
            ro.add("fluid_inputs", fIn);

            JsonArray pOut = new JsonArray();
            for (CompiledOreRoute.ChancedItem ci : r.primaryOutputs()) {
                JsonObject io = new JsonObject();
                io.addProperty("item", BuiltInRegistries.ITEM.getKey(ci.stack().getItem()).toString());
                io.addProperty("expected", ci.expectedCount());
                pOut.add(io);
            }
            ro.add("primary_outputs", pOut);

            JsonArray mOut = new JsonArray();
            for (CompiledOreRoute.MoltenOutput mo : r.moltenOutputs()) {
                JsonObject moObj = new JsonObject();
                moObj.addProperty("fluid", BuiltInRegistries.FLUID.getKey(mo.fluid()).toString());
                moObj.addProperty("amount_mb", mo.amountMb());
                mOut.add(moObj);
            }
            ro.add("molten_outputs", mOut);

            JsonArray bOut = new JsonArray();
            for (CompiledOreRoute.ChancedItem ci : r.byproducts()) {
                JsonObject io = new JsonObject();
                io.addProperty("item", BuiltInRegistries.ITEM.getKey(ci.stack().getItem()).toString());
                io.addProperty("expected", ci.expectedCount());
                bOut.add(io);
            }
            ro.add("byproducts", bOut);

            JsonArray fOut = new JsonArray();
            for (FluidStack fs : r.fluidOutputs()) {
                JsonObject fo = new JsonObject();
                fo.addProperty("fluid", BuiltInRegistries.FLUID.getKey(fs.getFluid()).toString());
                fo.addProperty("amount_mb", fs.getAmount());
                fOut.add(fo);
            }
            ro.add("fluid_outputs", fOut);

            JsonArray trace = new JsonArray();
            for (String s : r.stepTrace()) {
                trace.add(s);
            }
            ro.add("step_trace", trace);

            routesArr.add(ro);
        }
        root.add("routes", routesArr);

        Files.writeString(outFile, GSON.toJson(root), StandardCharsets.UTF_8);
        return outFile;
    }
}
