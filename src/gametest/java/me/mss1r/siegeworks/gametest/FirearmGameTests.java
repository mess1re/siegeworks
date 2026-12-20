package me.mss1r.siegeworks.gametest;

import me.mss1r.siegeworks.gameplay.firearm.*;
import me.mss1r.siegeworks.item.FirearmItem;
import me.mss1r.siegeworks.item.PowderFlaskItem;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import me.mss1r.siegeworks.item.RoundShotItem;
import me.mss1r.siegeworks.platform.MinecraftVersionCompat;
import me.mss1r.siegeworks.registry.SiegeworksItems;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.crafting.RecipeType;
//? if <1.21 {
/*import net.minecraft.world.inventory.TransientCraftingContainer;
*///?} else {
import net.minecraft.world.item.crafting.CraftingInput;
//?}
import static me.mss1r.siegeworks.gameplay.firearm.FirearmLoad.Charge.*;

public final class FirearmGameTests {
    static ItemStack filledFlask(int charges) {
        var flask = new ItemStack(SiegeworksItems.POWDER_FLASK_COPPER.get());
        MinecraftVersionCompat.editCustomData(flask, tag -> tag.putInt("PowderMeasures", charges * 4));
        return flask;
    }

    @GameTest(template = "empty")
    public static void loosePowder(GameTestHelper h) {
        var player = SiegeGameTestPlayers.create(h.getLevel());
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(SiegeworksItems.BLACK_POWDER.get()));
        player.getInventory().setItem(2, new ItemStack(SiegeworksItems.BLACK_POWDER.get()));
        player.getInventory().setItem(3, filledFlask(0));
        for (var item : new ItemStack[]{new ItemStack(SiegeworksItems.HAND_CANNON.get()), new ItemStack(SiegeworksItems.ARQUEBUS.get())}) {
            var gun = (FirearmItem) item.getItem();
            player.setItemInHand(InteractionHand.MAIN_HAND, item);
            h.assertTrue(!FirearmActions.canBegin(player, item, gun), "Started loading without a flask");
            FirearmStack.save(item, new FirearmLoad(gun.wheellock() ? PREPARED : EMPTY, false));
            h.assertTrue(!FirearmActions.canBegin(player, item, gun) && !FirearmActions.begin(player, item, gun), "Accepted loose powder");
            player.getInventory().setItem(20, filledFlask(1));
            h.assertTrue(FirearmActions.canBegin(player, item, gun), "Missed flask in backpack");
            player.getInventory().setItem(20, ItemStack.EMPTY);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void flaskCrafting(GameTestHelper h) {
        var grid = NonNullList.withSize(9, ItemStack.EMPTY);
        grid.set(1, new ItemStack(Items.LEATHER));
        grid.set(0, new ItemStack(Items.STRING));
        for (int i : new int[]{3, 5, 7}) grid.set(i, new ItemStack(Items.COPPER_INGOT));
        var copper = craft(h, 3, grid);
        h.assertTrue(copper.is(SiegeworksItems.POWDER_FLASK_COPPER.get())
                && !PowderFlaskItem.isOpen(copper) && PowderFlaskItem.measures(copper) == 0, "Empty copper flask");
        grid.set(4, new ItemStack(Items.WHITE_DYE));
        h.assertTrue(craft(h, 3, grid).is(SiegeworksItems.POWDER_FLASK.get()), "Light flask");
        grid.set(4, new ItemStack(Items.BLACK_DYE));
        h.assertTrue(craft(h, 3, grid).is(SiegeworksItems.POWDER_FLASK_DUSK.get()), "Dark flask");
        grid.set(0, ItemStack.EMPTY);
        grid.set(2, new ItemStack(Items.STRING));
        h.assertTrue(craft(h, 3, grid).is(SiegeworksItems.POWDER_FLASK_DUSK.get()), "Mirrored flask");
        grid.set(4, new ItemStack(Items.RED_DYE));
        h.assertTrue(craft(h, 3, grid).isEmpty(), "Unsupported dye");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void flaskRecolouring(GameTestHelper h) {
        var source = new ItemStack(SiegeworksItems.POWDER_FLASK_COPPER.get());
        MinecraftVersionCompat.setCustomName(source, Component.literal("Spare"));
        MinecraftVersionCompat.editCustomData(source, data -> {
            data.putInt("PowderMeasures", 12);
            data.putBoolean("FlaskOpen", true);
        });
        var grid = NonNullList.withSize(4, ItemStack.EMPTY);
        grid.set(3, source);
        grid.set(0, new ItemStack(Items.BLACK_DYE));
        var dark = craft(h, 2, grid);
        h.assertTrue(dark.is(SiegeworksItems.POWDER_FLASK_DUSK.get()), "Dye in 2x2");
        grid.set(3, dark);
        h.assertTrue(craft(h, 2, grid).isEmpty(), "Same dye would be wasted");
        grid.set(0, new ItemStack(Items.WHITE_DYE));
        var light = craft(h, 2, grid);
        h.assertTrue(light.is(SiegeworksItems.POWDER_FLASK.get()) && PowderFlaskItem.isOpen(light)
                && PowderFlaskItem.measures(light) == 12 && PowderFlaskItem.charges(light) == 3 && light.getHoverName().getString().equals("Spare"), "Lost flask data");
        PowderFlaskItem.spend(light, false);
        h.assertTrue(PowderFlaskItem.measures(source) == 12 && PowderFlaskItem.measures(dark) == 12, "Shared flask data");
        grid.set(1, source);
        h.assertTrue(craft(h, 2, grid).isEmpty(), "Consumed a second flask");
        h.succeed();
    }

    private static ItemStack craft(GameTestHelper h, int width, NonNullList<ItemStack> grid) {
        var level = h.getLevel();
        //? if <1.21 {
        /*var input = new TransientCraftingContainer(null, width, width, grid);
        return level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level)
                .map(recipe -> recipe.assemble(input, level.registryAccess())).orElse(ItemStack.EMPTY);
        *///?} else {
        var input = CraftingInput.of(width, width, grid);
        return level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level)
                .map(recipe -> recipe.value().assemble(input, level.registryAccess())).orElse(ItemStack.EMPTY);
        //?}
    }

    @GameTest(template = "empty")
    public static void flaskLid(GameTestHelper h) {
        var player = SiegeGameTestPlayers.create(h.getLevel());
        var flask = new ItemStack(SiegeworksItems.POWDER_FLASK_DUSK.get());
        var powder = new ItemStack(SiegeworksItems.BLACK_POWDER.get(), 2);
        player.setItemInHand(InteractionHand.MAIN_HAND, flask);
        var slot = new Slot(player.getInventory(), player.getInventory().selected, 0, 0);
        var cursor = net.minecraft.world.entity.SlotAccess.forContainer(player.getInventory(), 3);
        flask.getItem().overrideOtherStackedOnMe(flask, powder, slot, ClickAction.SECONDARY, player, cursor);
        h.assertTrue(powder.getCount() == 2 && PowderFlaskItem.measures(flask) == 0, "Closed flask accepted powder");
        flask.getItem().use(h.getLevel(), player, InteractionHand.MAIN_HAND);
        flask.getItem().overrideOtherStackedOnMe(flask, powder, slot, ClickAction.SECONDARY, player, cursor);
        h.assertTrue(powder.isEmpty() && PowderFlaskItem.isOpen(flask.copy()), "Open flask lost its state");
        flask.getItem().use(h.getLevel(), player, InteractionHand.MAIN_HAND);
        h.assertTrue(!PowderFlaskItem.isOpen(flask) && PowderFlaskItem.measures(flask) == 16, "Closing lost stock");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void flaskInventory(GameTestHelper h) {
        var player = SiegeGameTestPlayers.create(h.getLevel());
        player.getAbilities().instabuild = false;
        var weapon = new ItemStack(SiegeworksItems.ARQUEBUS.get());
        var gun = (FirearmItem) weapon.getItem();
        var spare = new ItemStack(Items.APPLE);
        var flask = new ItemStack(SiegeworksItems.POWDER_FLASK.get());
        var powder = new ItemStack(SiegeworksItems.BLACK_POWDER.get(), 10);
        var inventory = player.getInventory();
        inventory.setItem(2, powder);
        player.setItemInHand(InteractionHand.MAIN_HAND, flask);
        flask.getItem().overrideStackedOnOther(flask, new Slot(inventory, 2, 0, 0), ClickAction.SECONDARY, player);
        h.assertTrue(powder.getCount() == 10 && PowderFlaskItem.measures(flask) == 0, "Closed flask");
        flask.getItem().use(h.getLevel(), player, InteractionHand.MAIN_HAND);
        h.assertTrue(PowderFlaskItem.isOpen(flask), "Flask opened");
        player.setItemInHand(InteractionHand.MAIN_HAND, weapon);
        player.setItemInHand(InteractionHand.OFF_HAND, spare);
        flask.getItem().overrideStackedOnOther(flask, new Slot(inventory, 2, 0, 0), ClickAction.SECONDARY, player);
        h.assertTrue(powder.getCount() == 2 && PowderFlaskItem.measures(flask) == 64 && PowderFlaskItem.charges(flask) == 16, "Flask capacity");
        inventory.setItem(20, flask);
        h.onEachTick(() -> {
            if (player.isUsingItem()) FirearmActions.tick(player, weapon, gun);
        });
        h.runAtTickTime(1, () -> gun.use(h.getLevel(), player, InteractionHand.MAIN_HAND));
        h.runAtTickTime(5, () -> {
            h.assertTrue(player.getOffhandItem() == spare && inventory.getItem(20) == flask,
                    "Flask borrowed before the lock was clear");
            h.assertTrue("PREPARE".equals(MinecraftVersionCompat.customData(weapon).getString("FirearmAction")), "Preparation first");
        });
        h.runAtTickTime(30, () -> {
            h.assertTrue(FirearmStack.load(weapon).charge() == PREPARED && player.getOffhandItem() == flask, "Flask priority");
            player.releaseUsingItem();
            h.assertTrue(inventory.getItem(20) == flask && PowderFlaskItem.measures(flask) == 64 && PowderFlaskItem.charges(flask) == 16, "Cancelled flask");
            gun.use(h.getLevel(), player, InteractionHand.MAIN_HAND);
        });
        h.runAtTickTime(96, () -> {
            h.assertTrue(inventory.getItem(20) == flask && player.getOffhandItem() == spare
                    && PowderFlaskItem.measures(flask) == 60 && PowderFlaskItem.charges(flask) == 15 && powder.getCount() == 2, "Flask use");
            flask.getItem().overrideOtherStackedOnMe(flask, ItemStack.EMPTY, new Slot(inventory, 20, 0, 0),
                    ClickAction.SECONDARY, player, net.minecraft.world.entity.SlotAccess.forContainer(inventory, 21));
            h.assertTrue(inventory.getItem(21).getCount() == 7 && PowderFlaskItem.measures(flask) == 4 && PowderFlaskItem.charges(flask) == 1, "Flask remainder");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void lastFlaskCharge(GameTestHelper h) {
        var player = SiegeGameTestPlayers.create(h.getLevel());
        player.getAbilities().instabuild = false;
        var weapon = new ItemStack(SiegeworksItems.ARQUEBUS.get());
        var gun = (FirearmItem) weapon.getItem();
        var flask = new ItemStack(SiegeworksItems.POWDER_FLASK.get());
        MinecraftVersionCompat.editCustomData(flask, tag -> tag.putInt("PowderMeasures", 4));
        var rod = new ItemStack(SiegeworksItems.FIREARM_RAMROD.get());
        var key = new ItemStack(SiegeworksItems.WHEELLOCK_SPANNER.get());
        var inventory = player.getInventory();
        player.setItemInHand(InteractionHand.MAIN_HAND, weapon);
        inventory.setItem(20, flask);
        inventory.setItem(2, RoundShotItem.withCaliber(new ItemStack(SiegeworksItems.CANNON_BALL.get()), FirearmActions.caliber(gun)));
        inventory.setItem(3, rod);
        inventory.setItem(4, key);
        h.onEachTick(() -> {
            if (player.isUsingItem()) FirearmActions.tick(player, weapon, gun);
        });
        h.runAtTickTime(1, () -> gun.use(h.getLevel(), player, InteractionHand.MAIN_HAND));
        h.runAtTickTime(370, () -> {
            h.assertTrue(FirearmStack.load(weapon).accepts(FirearmLoad.Operation.FIRE, true), "Last charge did not prime");
            h.assertTrue(inventory.getItem(20) == flask && PowderFlaskItem.measures(flask) == 0, "Flask not empty");
            h.assertTrue(rod.getDamageValue() == 1 && key.getDamageValue() == 1, "Tool wear");
            h.assertTrue(inventory.getItem(2).isEmpty() && player.getOffhandItem().isEmpty(), "Inventory after reload");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void resumePriming(GameTestHelper h) {
        var player = SiegeGameTestPlayers.create(h.getLevel());
        player.getAbilities().instabuild = false;
        var weapon = new ItemStack(SiegeworksItems.HAND_CANNON.get());
        var gun = (FirearmItem)weapon.getItem();
        FirearmStack.save(weapon, new FirearmLoad(RAMMED, false));
        player.setItemInHand(InteractionHand.MAIN_HAND, weapon);
        var spare = new ItemStack(Items.FLINT_AND_STEEL);
        player.setItemInHand(InteractionHand.OFF_HAND, spare);
        h.onEachTick(() -> {
            if (player.isUsingItem()) FirearmActions.tick(player, weapon, gun);
        });
        h.runAtTickTime(1, () -> gun.use(h.getLevel(), player, InteractionHand.MAIN_HAND));
        h.runAtTickTime(12, () -> {
            h.assertTrue(player.isUsingItem(), "Priming demanded more powder");
            player.releaseUsingItem();
            h.assertTrue(FirearmStack.load(weapon).charge() == RAMMED, "Interrupted priming lost progress");
            gun.use(h.getLevel(), player, InteractionHand.MAIN_HAND);
        });
        h.runAtTickTime(53, () -> {
            h.assertTrue(FirearmStack.load(weapon).equals(new FirearmLoad(READY, false)), "Not ready after priming");
            h.assertTrue(player.getOffhandItem() == spare && !spare.isDamaged(), "Igniter spent before firing");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 115)
    public static void interruptContinuousLoad(GameTestHelper h) {
        var player = SiegeGameTestPlayers.create(h.getLevel());
        player.getAbilities().instabuild = false;
        var weapon = new ItemStack(SiegeworksItems.HAND_CANNON.get());
        var gun = (FirearmItem)weapon.getItem();
        var ball = RoundShotItem.withCaliber(new ItemStack(SiegeworksItems.CANNON_BALL.get()), FirearmActions.caliber(gun));
        var spare = new ItemStack(Items.APPLE);
        player.setItemInHand(InteractionHand.MAIN_HAND, weapon);
        player.setItemInHand(InteractionHand.OFF_HAND, spare);
        player.getInventory().setItem(2, filledFlask(1));
        player.getInventory().setItem(3, ball);
        h.onEachTick(() -> {
            if (player.isUsingItem()) FirearmActions.tick(player, weapon, gun);
        });
        h.runAtTickTime(1, () -> gun.use(h.getLevel(), player, InteractionHand.MAIN_HAND));
        h.runAtTickTime(70, () -> {
            h.assertTrue(player.isUsingItem() && player.getOffhandItem() == ball, "Next item never reached the hand");
            player.releaseUsingItem();
            h.assertTrue(FirearmStack.load(weapon).charge() == POWDER && player.getOffhandItem() == spare
                    && player.getInventory().getItem(3) == ball, "Interrupted handoff lost inventory or load");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 245)
    public static void storedRodAndSpanner(GameTestHelper h) {
        var player = SiegeGameTestPlayers.create(h.getLevel());
        player.getAbilities().instabuild = false;
        var stack = new ItemStack(SiegeworksItems.ARQUEBUS.get());
        var gun = (FirearmItem) stack.getItem();
        var rod = new ItemStack(SiegeworksItems.FIREARM_RAMROD.get());
        rod.setDamageValue(17);
        var key = new ItemStack(SiegeworksItems.WHEELLOCK_SPANNER.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        player.setItemInHand(InteractionHand.OFF_HAND, rod);
        FirearmStack.save(stack, new FirearmLoad(READY, false));
        h.onEachTick(() -> {
            if (player.isUsingItem()) FirearmActions.tick(player, stack, gun);
        });
        h.runAtTickTime(1, () -> {
            player.setShiftKeyDown(true);
            gun.use(h.getLevel(), player, InteractionHand.MAIN_HAND);
        });
        h.runAtTickTime(48, () -> {
            h.assertTrue(player.getOffhandItem().isEmpty() && FirearmStack.rod(stack, player).getDamageValue() == 17, "Store failed");
            gun.use(h.getLevel(), player, InteractionHand.MAIN_HAND);
        });
        h.runAtTickTime(94, () -> {
            h.assertTrue(!FirearmStack.hasRod(stack) && player.getOffhandItem().getDamageValue() == 17, "Retrieval failed");
            player.setShiftKeyDown(false);
            player.setItemInHand(InteractionHand.OFF_HAND, key);
            gun.use(h.getLevel(), player, InteractionHand.MAIN_HAND);
        });
        h.runAtTickTime(110, () -> {
            player.releaseUsingItem();
            h.assertTrue(key.getDamageValue() == 0 && !FirearmStack.load(stack).wound(), "Cancelled use spent durability");
            gun.use(h.getLevel(), player, InteractionHand.MAIN_HAND);
        });
        h.runAtTickTime(173, () -> {
            h.assertTrue(key.getMaxDamage() == 512 && key.getDamageValue() == 1 && FirearmStack.load(stack).wound(), "Spanner wear");
            h.assertTrue(FirearmStack.load(stack).charge() == PRIMING, "Skipped priming");
            player.releaseUsingItem();
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            gun.use(h.getLevel(), player, InteractionHand.MAIN_HAND);
        });
        h.runAtTickTime(223, () -> {
            h.assertTrue(FirearmStack.load(stack).charge() == PRIMED && !FirearmStack.load(stack).accepts(FirearmLoad.Operation.FIRE, true), "Lock not set yet");
        });
        h.runAtTickTime(238, () -> {
            h.assertTrue(FirearmStack.load(stack).accepts(FirearmLoad.Operation.FIRE, true)
                    && key.getDamageValue() == 1, "Priming after interruption");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 225)
    public static void brokenRamrodRestoresOffhand(GameTestHelper helper) {
        var player = SiegeGameTestPlayers.create(helper.getLevel());
        player.getAbilities().instabuild = false;
        var weapon = new ItemStack(SiegeworksItems.ARQUEBUS.get());
        var gun = (FirearmItem) weapon.getItem();
        var ramrod = new ItemStack(SiegeworksItems.FIREARM_RAMROD.get());
        helper.assertTrue(ramrod.getMaxDamage() == 256, "Firearm ramrod has incorrect durability");
        ramrod.setDamageValue(255);
        var originalOffhand = new ItemStack(Items.SHIELD);
        FirearmStack.save(weapon, new FirearmLoad(BALL, false));
        player.setItemInHand(InteractionHand.MAIN_HAND, weapon);
        player.setItemInHand(InteractionHand.OFF_HAND, originalOffhand);
        int slot = (player.getInventory().selected + 1) % 9;
        player.getInventory().setItem(slot, ramrod);
        helper.onEachTick(() -> {
            if (player.isUsingItem()) FirearmActions.tick(player, weapon, gun);
        });
        helper.runAtTickTime(1, () -> {
            gun.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
            helper.assertTrue(player.getOffhandItem() == ramrod, "The loading action did not borrow the ramrod");
        });
        helper.runAtTickTime(10, () -> {
            player.releaseUsingItem();
            helper.assertTrue(player.getInventory().getItem(slot) == ramrod && ramrod.getDamageValue() == 255
                            && FirearmStack.load(weapon).charge() == BALL && player.getOffhandItem() == originalOffhand,
                    "Cancelling before the bullet was rammed should preserve the ramrod and return the offhand item");
            gun.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
        });
        helper.runAtTickTime(210, () -> {
            helper.assertTrue(FirearmStack.load(weapon).charge() == RAMMED, "The last ramrod use did not seat the bullet");
            helper.assertTrue(player.getInventory().getItem(slot).isEmpty() && player.getOffhandItem() == originalOffhand,
                    "A broken borrowed ramrod should leave its hotbar slot empty and restore the offhand");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 165)
    public static void hotbarFeedReturnsOnlyUnspentMaterial(GameTestHelper helper) {
        var player = SiegeGameTestPlayers.create(helper.getLevel());
        player.getAbilities().instabuild = false;
        var weapon = new ItemStack(SiegeworksItems.HAND_CANNON.get());
        var gun = (FirearmItem) weapon.getItem();
        var originalOffhand = new ItemStack(Items.APPLE, 2);
        var flask = filledFlask(1);
        FirearmStack.save(weapon, new FirearmLoad(EMPTY, false));
        player.setItemInHand(InteractionHand.MAIN_HAND, weapon);
        player.setItemInHand(InteractionHand.OFF_HAND, originalOffhand);
        player.getInventory().setItem(3, flask);
        helper.onEachTick(() -> {
            if (player.isUsingItem()) FirearmActions.tick(player, weapon, gun);
        });
        helper.runAtTickTime(1, () -> {
            gun.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
            helper.assertTrue(player.getOffhandItem() == flask && player.getInventory().getItem(3) == originalOffhand,
                    "Loading should borrow flask and store the displaced item");
        });
        helper.runAtTickTime(10, () -> {
            player.releaseUsingItem();
            helper.assertTrue(player.getOffhandItem() == originalOffhand && player.getInventory().getItem(3) == flask
                    && PowderFlaskItem.charges(flask) == 1 && FirearmStack.load(weapon).charge() == EMPTY,
                    "Cancelling before the pour should undo the temporary swap");
            gun.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
        });
        helper.runAtTickTime(100, () -> {
            helper.assertTrue(player.getOffhandItem() == originalOffhand && player.getInventory().getItem(3) == flask
                    && PowderFlaskItem.charges(flask) == 0
                    && FirearmStack.load(weapon).charge() == POWDER && !player.isUsingItem(),
                    "Finishing the pour should restore the offhand and spend one charge");
            helper.succeed();
        });
    }

    @GameTest(template="empty",timeoutTicks=150)
    public static void committedMaterialSurvivesCancellation(GameTestHelper h) {
        var p=SiegeGameTestPlayers.create(h.getLevel());p.getAbilities().instabuild=false;
        var stack=new ItemStack(SiegeworksItems.HAND_CANNON.get());var gun=(FirearmItem)stack.getItem();
        FirearmStack.save(stack,new FirearmLoad(EMPTY, false));
        p.setItemInHand(InteractionHand.MAIN_HAND,stack);
        p.setItemInHand(InteractionHand.OFF_HAND,filledFlask(2));
        gun.use(h.getLevel(),p,InteractionHand.MAIN_HAND);
        h.onEachTick(()->{if(p.isUsingItem())FirearmActions.tick(p,stack,gun);});
        h.runAtTickTime(55,()->{
            h.assertTrue(FirearmStack.load(stack).charge()==POWDER && PowderFlaskItem.charges(p.getOffhandItem())==1,
                    "Pouring did not commit with the animation");
            p.releaseUsingItem();
            h.assertTrue(FirearmStack.load(stack).charge()==POWDER,"Cancellation refunded committed powder");
            h.assertTrue(!MinecraftVersionCompat.customData(stack).contains("FirearmAction"),"Cancellation retained animation");
            h.assertTrue(!gun.use(h.getLevel(),p,InteractionHand.MAIN_HAND).getResult().consumesAction(),"Powder accepted twice");
            h.succeed();
        });
    }
    @GameTest(template="empty",timeoutTicks=180)
    public static void materialsAreCheckedAtCommit(GameTestHelper h) {
        var p=SiegeGameTestPlayers.create(h.getLevel());p.getAbilities().instabuild=false;
        var stack=new ItemStack(SiegeworksItems.HAND_CANNON.get());var gun=(FirearmItem)stack.getItem();
        FirearmStack.save(stack,new FirearmLoad(EMPTY, false));
        p.setItemInHand(InteractionHand.MAIN_HAND,stack);p.setItemInHand(InteractionHand.OFF_HAND,filledFlask(2));
        h.assertTrue(gun.use(h.getLevel(),p,InteractionHand.MAIN_HAND).getResult().consumesAction(),"Powder action refused");
        h.onEachTick(()->{if(p.isUsingItem())FirearmActions.tick(p,stack,gun);});
        h.runAtTickTime(12,()->p.setItemInHand(InteractionHand.OFF_HAND,new ItemStack(Items.DIRT)));
        h.runAtTickTime(20,()->{
            h.assertTrue(!p.isUsingItem() && FirearmStack.load(stack).charge()==EMPTY,"Swapped material completed loading");
            FirearmStack.save(stack,new FirearmLoad(POWDER, false));
            p.setItemInHand(InteractionHand.OFF_HAND,RoundShotItem.withCaliber(new ItemStack(SiegeworksItems.CANNON_BALL.get(),2),15));
            h.assertTrue(!gun.use(h.getLevel(),p,InteractionHand.MAIN_HAND).getResult().consumesAction(),"Wrong caliber accepted");
            p.setItemInHand(InteractionHand.OFF_HAND,RoundShotItem.withCaliber(new ItemStack(SiegeworksItems.CANNON_BALL.get(),2),20));
            gun.use(h.getLevel(),p,InteractionHand.MAIN_HAND);
        });
        h.runAtTickTime(100,()->{
            h.assertTrue(FirearmStack.load(stack).charge()==BALL && p.getOffhandItem().getCount()==1,"Bullet was not consumed exactly once");
            h.assertTrue(!MinecraftVersionCompat.customData(stack).contains("FirearmAction"),"Finished action remained on item");h.succeed();
        });
    }

    @GameTest(template="empty",timeoutTicks=110)
    public static void duplicateFirePackets(GameTestHelper h) {
        var p=SiegeGameTestPlayers.create(h.getLevel());p.getAbilities().instabuild=false;
        var stack=new ItemStack(SiegeworksItems.ARQUEBUS.get());var gun=(FirearmItem)stack.getItem();
        p.setItemInHand(InteractionHand.MAIN_HAND,stack);
        FirearmStack.save(stack,new FirearmLoad(READY, true));
        p.setPos(h.absoluteVec(new net.minecraft.world.phys.Vec3(2,10,2)));p.setXRot(-40);
        gun.use(h.getLevel(),p,InteractionHand.MAIN_HAND);
        h.onEachTick(()->{if(p.isUsingItem())FirearmActions.tick(p,stack,gun);});
        h.runAtTickTime(1,()->{
            for(int i=0;i<20;i++)FirearmActions.requestFire(p);
            h.assertTrue(FirearmStack.load(stack).charge()==EMPTY && !FirearmStack.load(stack).wound(),
                    "A ready arquebus must fire on the trigger press, once, without an aim/ignition timer");
            h.assertTrue(stack.getMaxDamage() == 128 && stack.getDamageValue() == 1,
                    "An arquebus must spend one of 128 durability on a shot");
        });
        h.runAtTickTime(45,()->{
            var load=FirearmStack.load(stack);
            h.assertTrue(load.charge()==EMPTY && !load.wound(),"Shot did not commit exactly once");
            for(int i=0;i<20;i++)FirearmActions.requestFire(p);
        });
        h.runAtTickTime(85,()->{
            h.assertTrue(!FirearmStack.load(stack).wound(),"Repeated fire consumed another shot");
            h.assertTrue(stack.getDamageValue() == 1, "Repeated fire spent additional durability");
            h.assertTrue(!p.isUsingItem(),"Recovery never ended");h.succeed();
        });
    }

    @GameTest(template="empty",timeoutTicks=100)
    public static void savedChargeNeedsIgniter(GameTestHelper h) {
        var p=SiegeGameTestPlayers.create(h.getLevel());p.getAbilities().instabuild=false;
        var stack=new ItemStack(SiegeworksItems.HAND_CANNON.get());var gun=(FirearmItem)stack.getItem();
        FirearmStack.save(stack,new FirearmLoad(READY, false));
        var restored=MinecraftVersionCompat.readItem(MinecraftVersionCompat.writeItem(stack,h.getLevel().registryAccess()),h.getLevel().registryAccess());
        h.assertTrue(FirearmStack.load(restored).charge()==READY,"Save lost charge");
        p.setItemInHand(InteractionHand.MAIN_HAND,stack);p.setPos(h.absoluteVec(new net.minecraft.world.phys.Vec3(2,10,2)));p.setXRot(-40);
        gun.use(h.getLevel(),p,InteractionHand.MAIN_HAND);
        h.onEachTick(()->{if(p.isUsingItem())FirearmActions.tick(p,stack,gun);});
        h.runAtTickTime(15,()->{
            FirearmActions.requestFire(p);
            h.assertTrue(MinecraftVersionCompat.customData(stack).getString("FirearmAction").equals("AIM"),"Fired without flint");
            p.setItemInHand(InteractionHand.OFF_HAND,new ItemStack(Items.FLINT_AND_STEEL));FirearmActions.requestFire(p);
        });
        h.runAtTickTime(44,()->{
            h.assertTrue(FirearmStack.load(stack).charge()==READY,"Hand cannon fired before the fuse finished");
            h.assertTrue(stack.getDamageValue() == 0, "Ignition spent weapon durability before the shot");
        });
        h.runAtTickTime(50,()->{
            h.assertTrue(FirearmStack.load(stack).charge()==EMPTY && p.getOffhandItem().getDamageValue()==1,"Igniter/charge consumption failed");
            h.assertTrue(stack.getMaxDamage() == 160 && stack.getDamageValue() == 1,
                    "A hand cannon must spend one of 160 durability on a shot");
            h.assertTrue(gun.isValidRepairItem(stack, new ItemStack(Items.IRON_INGOT)), "Iron must repair the firearm");
            h.succeed();
        });
    }

    @GameTest(template="empty", timeoutTicks=70)
    public static void brokenWeaponReturnsIgniter(GameTestHelper helper) {
        var player = SiegeGameTestPlayers.create(helper.getLevel());
        player.getAbilities().instabuild = false;
        var stack = new ItemStack(SiegeworksItems.HAND_CANNON.get());
        var gun = (FirearmItem) stack.getItem();
        stack.setDamageValue(stack.getMaxDamage() - 1);
        FirearmStack.save(stack, new FirearmLoad(READY, false));
        var igniter = new ItemStack(Items.FLINT_AND_STEEL);
        var offhand = new ItemStack(Items.SHIELD);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        player.setItemInHand(InteractionHand.OFF_HAND, offhand);
        int hotbarSlot = (player.getInventory().selected + 1) % 9;
        player.getInventory().setItem(hotbarSlot, igniter);
        player.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(2, 10, 2)));
        player.setXRot(-40);
        gun.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
        helper.onEachTick(() -> {
            if (player.isUsingItem()) FirearmActions.tick(player, stack, gun);
        });
        helper.runAtTickTime(1, () -> FirearmActions.requestFire(player));
        helper.runAtTickTime(40, () -> {
            helper.assertTrue(player.getMainHandItem().isEmpty(), "The last shot did not break the weapon");
            helper.assertTrue(player.getOffhandItem() == offhand, "The original offhand item was not restored");
            helper.assertTrue(player.getInventory().getItem(hotbarSlot) == igniter && igniter.getDamageValue() == 1,
                    "The borrowed igniter was not restored with its updated durability");
            helper.assertTrue(!player.isUsingItem(), "The broken weapon left the player in the firing action");
            helper.succeed();
        });
    }
}
