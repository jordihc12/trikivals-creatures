package com.jordi.trikivalscreatures.world.region;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.entity.EntityType;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;

/**
 * {@code /tvcregion get} (op only, permission level 2): the region data of the chunk you stand in, plus which of our
 * creatures can spawn there (weight, group, variants, the entry that counts). Read only: regions are painted in the
 * Region Tool, which writes them into the world's {@code tvc-regions.zip} data pack (the set / add / remove / clear
 * commands were removed on 2026-12-18).
 */
public final class RegionCommand {
    private static final String KEY = "command.trikivals-creatures.tvcregion.";

    private RegionCommand() {}

    public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        dispatcher.register(CommandManager.literal("tvcregion")
                .requires(CommandManager.requirePermissionLevel(CommandManager.GAMEMASTERS_CHECK))
                .then(CommandManager.literal("get")
                        .executes(RegionCommand::get)));
    }

    //region COMMAND
    private static int get(CommandContext<ServerCommandSource> ctx) {
        ServerCommandSource source = ctx.getSource();
        BlockPos pos = BlockPos.ofFloored(source.getPosition());
        ChunkRegions regions = RegionSpawns.regionsAt(source.getWorld(), pos);
        source.sendFeedback(() -> Text.translatableWithFallback(KEY + "get", "Chunk %s: %s",
                chunkLabel(new ChunkPos(pos)), describe(regions)), false);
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
    private static String chunkLabel(ChunkPos pos) {
        return pos.x + ", " + pos.z;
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
