package com.xnfu.crust_to_cosmos.compat.ftbteams;

import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.core.config.CtcServerConfig;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.api.Team;
import dev.ftb.mods.ftbteams.api.TeamManager;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Isolated soft-dependency adapter for FTB Teams.
 * Safely falls back to individual player UUIDs when FTB Teams is absent or disabled in config.
 */
public final class FtbTeamsCompat {
    private static final String FTB_TEAMS_MOD_ID = "ftbteams";

    private FtbTeamsCompat() {
    }

    public static boolean isEnabled() {
        return ModList.get().isLoaded(FTB_TEAMS_MOD_ID) && CtcServerConfig.SHARE_WITH_FTB_TEAM.get();
    }

    public static UUID resolveOwnerId(ServerPlayer player) {
        if (player == null) {
            throw new IllegalArgumentException("player must not be null");
        }
        if (!isEnabled()) {
            return player.getUUID();
        }
        try {
            return Impl.resolveOwnerId(player);
        } catch (Throwable t) {
            CrustToCosmosCompanion.LOGGER.warn("[CTC VeinMap] Failed to query FTB Teams owner for {}, falling back to player UUID", player.getGameProfile().getName(), t);
            return player.getUUID();
        }
    }

    public static List<ServerPlayer> resolveOnlineRecipients(ServerPlayer actor) {
        if (actor == null) {
            return List.of();
        }
        if (!isEnabled()) {
            return List.of(actor);
        }
        try {
            return Impl.resolveOnlineRecipients(actor);
        } catch (Throwable t) {
            CrustToCosmosCompanion.LOGGER.warn("[CTC VeinMap] Failed to query FTB Teams online members for {}, falling back to actor only", actor.getGameProfile().getName(), t);
            return List.of(actor);
        }
    }

    public static List<ServerPlayer> resolveOnlineRecipientsByOwner(MinecraftServer server, UUID ownerId) {
        if (server == null || ownerId == null) {
            return List.of();
        }
        if (isEnabled()) {
            try {
                List<ServerPlayer> members = Impl.resolveOnlineRecipientsByOwner(ownerId);
                if (!members.isEmpty()) {
                    return members;
                }
            } catch (Throwable t) {
                CrustToCosmosCompanion.LOGGER.warn("[CTC VeinMap] Failed to resolve online FTB Team members for owner {}", ownerId, t);
            }
        }
        ServerPlayer single = server.getPlayerList().getPlayer(ownerId);
        return single != null ? List.of(single) : List.of();
    }

    private static final class Impl {
        private static UUID resolveOwnerId(ServerPlayer player) {
            FTBTeamsAPI.API api = FTBTeamsAPI.api();
            if (api == null || !api.isManagerLoaded()) {
                return player.getUUID();
            }
            TeamManager manager = api.getManager();
            Optional<Team> team = manager.getTeamForPlayer(player);
            return team.map(Team::getId).orElseGet(player::getUUID);
        }

        private static List<ServerPlayer> resolveOnlineRecipients(ServerPlayer actor) {
            FTBTeamsAPI.API api = FTBTeamsAPI.api();
            if (api == null || !api.isManagerLoaded()) {
                return List.of(actor);
            }
            Optional<Team> teamOpt = api.getManager().getTeamForPlayer(actor);
            if (teamOpt.isEmpty()) {
                return List.of(actor);
            }
            Collection<ServerPlayer> online = teamOpt.get().getOnlineMembers();
            if (online == null || online.isEmpty()) {
                return List.of(actor);
            }
            return new ArrayList<>(online);
        }

        private static List<ServerPlayer> resolveOnlineRecipientsByOwner(UUID ownerId) {
            FTBTeamsAPI.API api = FTBTeamsAPI.api();
            if (api == null || !api.isManagerLoaded()) {
                return List.of();
            }
            Optional<Team> teamOpt = api.getManager().getTeamByID(ownerId);
            if (teamOpt.isEmpty()) {
                return List.of();
            }
            Collection<ServerPlayer> online = teamOpt.get().getOnlineMembers();
            return online == null ? List.of() : new ArrayList<>(online);
        }
    }
}
