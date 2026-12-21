package me.mss1r.siegeworks.item;

import me.mss1r.siegeworks.api.SiegeEvents;
import me.mss1r.axiomata.blueprint.api.construction.ConstructionTarget;
import me.mss1r.axiomata.collision.CollidableStructure;
import me.mss1r.axiomata.collision.StructureCollisionResolver;
import me.mss1r.axiomata.collision.StructurePlacement;
import me.mss1r.siegeworks.entity.base.AbstractSiegeEntity;
import me.mss1r.siegeworks.gameplay.deployment.SiegeDeploymentLimits;
import java.util.Objects;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

public class SiegeDeploymentItem extends Item {
    private final Supplier<? extends EntityType<?>> typeSupplier;

    public SiegeDeploymentItem(Supplier<? extends EntityType<?>> typeSupplier, Properties properties) {
        super(properties);
        this.typeSupplier = Objects.requireNonNull(typeSupplier, "typeSupplier");
    }

    @Override
    public final InteractionResult useOn(UseOnContext context) {
        ConstructionTarget target = context.getPlayer() == null ? null : aimedTarget(context.getPlayer());
        if (target == null || target.structure() == null) {
            target = ConstructionTarget.of(new BlockHitResult(context.getClickLocation(), context.getClickedFace(),
                    context.getClickedPos(), context.isInside()));
        } else {
            context = new UseOnContext(context.getPlayer(), context.getHand(),
                    new BlockHitResult(target.location(), target.face(), target.pos(), false));
        }
        return deploy(context, target);
    }

    @Override
    public final InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ConstructionTarget target = aimedTarget(player);
        ItemStack stack = player.getItemInHand(hand);
        if (target == null || target.structure() == null) return InteractionResultHolder.pass(stack);
        // Retain the existing validation/configuration hooks (notably relocated ladders) for both surfaces.
        UseOnContext context = new UseOnContext(player, hand,
                new BlockHitResult(target.location(), target.face(), target.pos(), false));
        return new InteractionResultHolder<>(deploy(context, target), stack);
    }

    private static ConstructionTarget aimedTarget(Player player) {
        return ConstructionTarget.pick(player,
                me.mss1r.siegeworks.platform.MinecraftVersionCompat.blockInteractionRange(player), 1.0F, false);
    }

    private InteractionResult deploy(UseOnContext context, ConstructionTarget target) {
        Level level = context.getLevel();
        if (!(level instanceof ServerLevel serverLevel)) {
            return InteractionResult.SUCCESS;
        }

        Player player = context.getPlayer();
        if (player != null && (!serverLevel.mayInteract(player, target.pos())
                || !player.mayUseItemAt(target.pos(), target.face(), context.getItemInHand()))) {
            return InteractionResult.FAIL;
        }

        EntityType<?> type = entityType();
        InteractionResult customValidation = validatePlacement(serverLevel, context, type);
        if (customValidation != InteractionResult.SUCCESS) {
            return customValidation;
        }

        SiegeDeploymentLimits.Deployment deployment = SiegeDeploymentLimits.resolve(
                serverLevel, context.getItemInHand(), context.getPlayer());
        if (!SiegeDeploymentLimits.canDeployWithFeedback(
                serverLevel, type, deployment, context.getPlayer())) {
            return InteractionResult.FAIL;
        }

        BlockPos pos = context.getClickedPos();
        Entity entity = type.create(serverLevel);
        if (entity == null) {
            return InteractionResult.PASS;
        }

        float yaw = context.getPlayer() != null ? context.getPlayer().getYRot() : 0.0F;
        entity.moveTo(pos.getX() + 0.5D, pos.getY() + 1.0D, pos.getZ() + 0.5D, yaw, 0.0F);
        if (target.structure() == null) {
            var surface = level.getBlockState(pos).getCollisionShape(level, pos, CollisionContext.of(entity));
            if (!surface.isEmpty()) entity.setPos(entity.getX(), pos.getY() + surface.max(Direction.Axis.Y), entity.getZ());
        }
        applySpawnRotation(entity, yaw);
        if (entity instanceof AbstractSiegeEntity siege && deployment != null) {
            siege.setDeploymentIdentity(deployment.ownerUuid(), deployment.groupKey());
        }
        configureSpawnedEntity(entity, context);
        if (target.structure() != null) {
            if (!(entity instanceof CollidableStructure candidate)) return InteractionResult.FAIL;
            Vec3 hit = target.location();
            var placed = StructurePlacement.findOnTop(candidate, target.structure(), hit.x, hit.y, hit.z, yaw);
            if (placed.isEmpty()) return InteractionResult.FAIL;
            var at = placed.get().transform();
            entity.moveTo(at.x(), at.y(), at.z(), yaw, 0.0F);
            applySpawnRotation(entity, yaw);
        } else if (entity instanceof CollidableStructure candidate) {
            // A sloping gun trail can sit just below the model origin.
            var bounds = StructureCollisionResolver.worldBounds(candidate);
            if (bounds != null && bounds.minY < entity.getY()) {
                entity.setPos(entity.position().add(0, entity.getY() - bounds.minY, 0));
            }
        }
        if (level.getBlockCollisions(entity, entity.getBoundingBox()).iterator().hasNext()) return InteractionResult.FAIL;
        if (entity instanceof CollidableStructure candidate && !StructurePlacement.isClear(
                (Entity & CollidableStructure) entity, candidate.collisionTransform())) {
            return InteractionResult.FAIL;
        }
        if (!serverLevel.addFreshEntity(entity)) {
            return InteractionResult.FAIL;
        }
        if (entity instanceof AbstractSiegeEntity siege) {
            SiegeDeploymentLimits.register(siege);
            SiegeEvents.PLACED.invoker().accept(new SiegeEvents.Action(siege, context.getPlayer(), siege.getOwnerUuid(), null));
        }
        if (context.getPlayer() == null || !context.getPlayer().getAbilities().instabuild) {
            context.getItemInHand().shrink(1);
        }
        return InteractionResult.SUCCESS;
    }

    public final EntityType<?> entityType() {
        return Objects.requireNonNull(typeSupplier.get(), "Supplied siege entity type");
    }

    protected InteractionResult validatePlacement(ServerLevel level, UseOnContext context,
                                                  EntityType<?> type) {
        return InteractionResult.SUCCESS;
    }

    protected void configureSpawnedEntity(Entity entity, UseOnContext context) {
    }


    private static void applySpawnRotation(Entity entity, float yaw) {
        entity.setYRot(yaw);
        entity.setYHeadRot(yaw);
        entity.setYBodyRot(yaw);
        entity.yRotO = yaw;
        if (entity instanceof AbstractSiegeEntity siege) {
            siege.setTrackedYaw(yaw);
            entity.setXRot(siege.getTrackedPitch());
        } else {
            entity.setXRot(0.0F);
        }
        entity.xRotO = entity.getXRot();
    }
}
