package me.mss1r.siegeworks.integration.recruits;

import com.talhanation.recruits.ClaimEvents;
import com.talhanation.recruits.entities.SiegeEngineerEntity;
import com.talhanation.recruits.world.RecruitsClaim;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.Team;
import org.jetbrains.annotations.Nullable;

final class RecruitsSupplyInventory {
    private static final double SUPPLY_RANGE_SQR = 16.0D * 16.0D;

    private RecruitsSupplyInventory() {
    }

    static Container resolve(SiegeEngineerEntity engineer, Vec3 workPosition) {
        Container engineerInventory = engineer.getInventory();
        Container supply = findSupply(engineer, workPosition);
        return supply == null ? engineerInventory : new CompoundContainer(engineerInventory, supply);
    }

    static Container resolveForDeposit(SiegeEngineerEntity engineer, Vec3 workPosition) {
        Container engineerInventory = engineer.getInventory();
        Container supply = findSupply(engineer, workPosition);
        return supply == null ? engineerInventory : new CompoundContainer(supply, engineerInventory);
    }

    /** Checked on every use: the upkeep point can also be set by Recruits' own command, which does no checks. */
    private static Container findSupply(SiegeEngineerEntity engineer, Vec3 workPosition) {
        BlockPos supplyPos = engineer.getUpkeepPos();
        if (supplyPos == null || workPosition.distanceToSqr(Vec3.atCenterOf(supplyPos)) > SUPPLY_RANGE_SQR
                || !engineer.level().hasChunkAt(supplyPos)
                || !claimOpensContainerTo(supplyPos, engineer.getTeam())) {
            return null;
        }

        return containerAt(engineer.level(), supplyPos);
    }

    static boolean canSetSupply(ServerPlayer player, BlockPos pos) {
        return RecruitsCompat.isValidCommandTarget(player, pos)
                && player.serverLevel().mayInteract(player, pos)
                && (player.isCreative() && player.hasPermissions(2) || claimOpensContainerTo(pos, player.getTeam()))
                && containerAt(player.serverLevel(), pos) != null;
    }

    @Nullable
    private static Container containerAt(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock chest) {
            return ChestBlock.getContainer(chest, state, level, pos, false);
        }
        return level.getBlockEntity(pos) instanceof Container container ? container : null;
    }

    /** Mirrors Recruits' own container rule for claimed chunks. */
    private static boolean claimOpensContainerTo(BlockPos pos, @Nullable Team team) {
        if (ClaimEvents.recruitsClaimManager == null) {
            return true;
        }
        RecruitsClaim claim = ClaimEvents.recruitsClaimManager.getClaim(new ChunkPos(pos));
        return claim == null || claim.isBlockInteractionAllowed()
                || team != null && team.getName().equals(claim.getOwnerFactionStringID());
    }
}
