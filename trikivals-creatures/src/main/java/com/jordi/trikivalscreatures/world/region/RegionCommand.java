package com.jordi.trikivalscreatures.world.region;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.command.CommandSource;
import net.minecraft.entity.EntityType;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.chunk.WorldChunk;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * {@code /tvcregion} (op only, permission level 2): edits the region data of the chunk you stand in. A permanent tool
 * for whoever builds the world (not TEST ONLY).
 * <ul>
 *     <li>{@code set <region> [subregions...]}: replaces the chunk's region and subregions</li>
 *     <li>{@code add <subregion>} / {@code remove <subregion>}: one subregion</li>
 *     <li>{@code clear}: removes all region data from the chunk</li>
 *     <li>{@code get}: the chunk's data, plus which of our creatures can spawn there (weight, group, variants)</li>
 * </ul>
 * Ids must be in regions.json (autocomplete lists them), so a typo can't tag chunks.
 */
public final class RegionCommand {
    private static final String KEY = "command.trikivals-creatures.tvcregion.";

    private RegionCommand() {}

    public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        dispatcher.register(CommandManager.literal("tvcregion")
                .requires(CommandManager.requirePermissionLevel(CommandManager.GAMEMASTERS_CHECK))
                .then(CommandManager.literal("set")
                        .then(CommandManager.argument("region", StringArgumentType.word())
                                .suggests(RegionCommand::suggestRegions)
                                .executes(ctx -> set(ctx, ""))
                                .then(CommandManager.argument("subregions", StringArgumentType.greedyString())
                                        .suggests(RegionCommand::suggestSubregionList)
                                        .executes(ctx -> set(ctx, StringArgumentType.getString(ctx, "subregions"))))))
                .then(CommandManager.literal("add")
                        .then(CommandManager.argument("subregion", StringArgumentType.word())
                                .suggests(RegionCommand::suggestSubregions)
                                .executes(RegionCommand::add)))
                .then(CommandManager.literal("remove")
                        .then(CommandManager.argument("subregion", StringArgumentType.word())
                                .suggests(RegionCommand::suggestChunkSubregions)
                                .executes(RegionCommand::remove)))
                .then(CommandManager.literal("clear")
                        .executes(RegionCommand::clear))
                .then(CommandManager.literal("get")
                        .executes(RegionCommand::get)));
    }

    //region SUGGESTIONS
    private static CompletableFuture<Suggestions> suggestRegions(CommandContext<ServerCommandSource> ctx,
                                                                 SuggestionsBuilder builder) {
        return CommandSource.suggestMatching(RegionSpawns.regionList().regions().keySet(), builder);
    }

    private static CompletableFuture<Suggestions> suggestSubregions(CommandContext<ServerCommandSource> ctx,
                                                                    SuggestionsBuilder builder) {
        return CommandSource.suggestMatching(RegionSpawns.regionList().subregions().keySet(), builder);
    }

    /** For the space-separated list after {@code set <region>}: suggests the word being typed. */
    private static CompletableFuture<Suggestions> suggestSubregionList(CommandContext<ServerCommandSource> ctx,
                                                                       SuggestionsBuilder builder) {
        String typed = builder.getRemaining();
        int lastSpace = typed.lastIndexOf(' ');
        SuggestionsBuilder word = builder.createOffset(builder.getStart() + lastSpace + 1);
        List<String> already = Arrays.asList(typed.substring(0, lastSpace + 1).trim().split(" +"));
        List<String> options = new ArrayList<>();
        for (String id : RegionSpawns.regionList().subregions().keySet()) {
            if (!already.contains(id)) options.add(id);
        }
        return CommandSource.suggestMatching(options, word);
    }

    private static CompletableFuture<Suggestions> suggestChunkSubregions(CommandContext<ServerCommandSource> ctx,
                                                                         SuggestionsBuilder builder) {
        return CommandSource.suggestMatching(RegionAttachments.get(chunkOf(ctx.getSource())).subregions(), builder);
    }
    //endregion

    //region COMMANDS
    private static int set(CommandContext<ServerCommandSource> ctx, String subregionList) {
        ServerCommandSource source = ctx.getSource();
        RegionList list = RegionSpawns.regionList();
        String region = StringArgumentType.getString(ctx, "region");
        if (!list.hasRegion(region)) {
            source.sendError(Text.translatableWithFallback(KEY + "unknown_region",
                    "Unknown region '%s' (not in regions.json). Add it there and run /reload.", region));
            return 0;
        }
        List<String> subregions = new ArrayList<>();
        for (String id : subregionList.trim().split(" +")) {
            if (id.isEmpty()) continue;
            if (!list.hasSubregion(id)) {
                source.sendError(unknownSubregion(id));
                return 0;
            }
            subregions.add(id);
        }

        WorldChunk chunk = chunkOf(source);
        RegionAttachments.set(chunk, new ChunkRegions(region, subregions));
        source.sendFeedback(() -> Text.translatableWithFallback(KEY + "set", "Chunk %s set to: %s",
                chunkLabel(chunk), describe(RegionAttachments.get(chunk))), true);
        return 1;
    }

    private static int add(CommandContext<ServerCommandSource> ctx) {
        ServerCommandSource source = ctx.getSource();
        String id = StringArgumentType.getString(ctx, "subregion");
        if (!RegionSpawns.regionList().hasSubregion(id)) {
            source.sendError(unknownSubregion(id));
            return 0;
        }
        WorldChunk chunk = chunkOf(source);
        ChunkRegions current = RegionAttachments.get(chunk);
        if (current.hasSubregion(id)) {
            source.sendError(Text.translatableWithFallback(KEY + "already_has",
                    "This chunk already has subregion '%s'", id));
            return 0;
        }
        RegionAttachments.set(chunk, current.withSubregion(id));
        source.sendFeedback(() -> Text.translatableWithFallback(KEY + "set", "Chunk %s set to: %s",
                chunkLabel(chunk), describe(RegionAttachments.get(chunk))), true);
        return 1;
    }

    private static int remove(CommandContext<ServerCommandSource> ctx) {
        ServerCommandSource source = ctx.getSource();
        String id = StringArgumentType.getString(ctx, "subregion");
        WorldChunk chunk = chunkOf(source);
        ChunkRegions current = RegionAttachments.get(chunk);
        if (!current.hasSubregion(id)) {
            source.sendError(Text.translatableWithFallback(KEY + "not_in_chunk",
                    "This chunk doesn't have subregion '%s'", id));
            return 0;
        }
        RegionAttachments.set(chunk, current.withoutSubregion(id));
        source.sendFeedback(() -> Text.translatableWithFallback(KEY + "set", "Chunk %s set to: %s",
                chunkLabel(chunk), describe(RegionAttachments.get(chunk))), true);
        return 1;
    }

    private static int clear(CommandContext<ServerCommandSource> ctx) {
        ServerCommandSource source = ctx.getSource();
        WorldChunk chunk = chunkOf(source);
        RegionAttachments.set(chunk, ChunkRegions.EMPTY);
        source.sendFeedback(() -> Text.translatableWithFallback(KEY + "cleared",
                "Chunk %s: region data removed", chunkLabel(chunk)), true);
        return 1;
    }

    private static int get(CommandContext<ServerCommandSource> ctx) {
        ServerCommandSource source = ctx.getSource();
        WorldChunk chunk = chunkOf(source);
        ChunkRegions regions = RegionAttachments.get(chunk);
        source.sendFeedback(() -> Text.translatableWithFallback(KEY + "get", "Chunk %s: %s",
                chunkLabel(chunk), describe(regions)), false);
        if (regions.isEmpty()) {
            return 0;
        }

        boolean any = false;
        for (EntityType<?> type : RegionSpawns.creaturesWithEntries()) {
            RegionSpawns.Resolved resolved = RegionSpawns.resolve(type, regions);
            if (resolved == null) continue;
            any = true;
            Text line = describeSpawn(type, resolved);
            source.sendFeedback(() -> line, false);
        }
        if (!any) {
            source.sendFeedback(() -> Text.translatableWithFallback(KEY + "no_creatures",
                    "  None of our creatures spawn here").formatted(Formatting.GRAY), false);
        }
        return 1;
    }
    //endregion

    //region HELPERS
    private static WorldChunk chunkOf(ServerCommandSource source) {
        BlockPos pos = BlockPos.ofFloored(source.getPosition());
        return source.getWorld().getWorldChunk(pos);
    }

    private static String chunkLabel(WorldChunk chunk) {
        ChunkPos pos = chunk.getPos();
        return pos.x + ", " + pos.z;
    }

    private static Text unknownSubregion(String id) {
        return Text.translatableWithFallback(KEY + "unknown_subregion",
                "Unknown subregion '%s' (not in regions.json). Add it there and run /reload.", id);
    }

    /** "Mallorca (mallorca) + Peje nido (peje-nido), Toledo (toledo)" */
    private static Text describe(ChunkRegions regions) {
        if (regions.isEmpty()) {
            return Text.translatableWithFallback(KEY + "none", "no region data").formatted(Formatting.GRAY);
        }
        RegionList list = RegionSpawns.regionList();
        MutableText text = Text.empty();
        if (regions.region() != null) {
            text.append(Text.literal(list.regionName(regions.region())).formatted(Formatting.GOLD))
                    .append(Text.literal(" (" + regions.region() + ")").formatted(Formatting.GRAY));
        } else {
            text.append(Text.translatableWithFallback(KEY + "no_region", "no region").formatted(Formatting.GRAY));
        }
        if (!regions.subregions().isEmpty()) {
            text.append(" + ");
            for (int i = 0; i < regions.subregions().size(); i++) {
                String id = regions.subregions().get(i);
                if (i > 0) text.append(", ");
                text.append(Text.literal(list.subregionName(id)).formatted(Formatting.GREEN))
                        .append(Text.literal(" (" + id + ")").formatted(Formatting.GRAY));
            }
        }
        return text;
    }

    /** "  Pejelagarto: weight 50, group 3-6, variants [jungle] (from subregion peje-nido)" */
    private static Text describeSpawn(EntityType<?> type, RegionSpawns.Resolved resolved) {
        MutableText text = Text.literal("  ").append(type.getName().copy().formatted(Formatting.AQUA)).append(": ");
        if (resolved.weight() == 0) {
            text.append(Text.translatableWithFallback(KEY + "blocked", "doesn't spawn (weight 0)")
                    .formatted(Formatting.RED));
        } else {
            Text variants = resolved.variants().isEmpty()
                    ? Text.translatableWithFallback(KEY + "biome_rule", "biome rule")
                    : Text.literal(String.join(", ", resolved.variants()));
            text.append(Text.translatableWithFallback(KEY + "spawn_line", "weight %s, group %s-%s, variants: %s",
                    resolved.weight(), resolved.minGroup(), resolved.maxGroup(), variants));
        }
        text.append(Text.literal(" (" + resolved.entry().describe() + ")").formatted(Formatting.GRAY));
        return text;
    }
    //endregion
}
