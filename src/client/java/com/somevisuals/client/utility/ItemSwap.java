package com.somevisuals.client.utility;

import com.somevisuals.client.module.ModuleManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.screen.PlayerScreenHandler;
import java.util.function.Predicate;

public final class ItemSwap {
    private ItemSwap() {}

    public static void swap(boolean elytra) {
        var client = MinecraftClient.getInstance();
        var player = client.player;
        if (player == null || !player.isAlive() || player.isSpectator() || client.interactionManager == null
                || client.currentScreen != null || player.currentScreenHandler != player.playerScreenHandler) return;
        if (elytra) {
            Predicate<ItemStack> wings = stack -> stack.isOf(Items.ELYTRA);
            Predicate<ItemStack> armor = stack -> {
                var equipment = stack.get(DataComponentTypes.EQUIPPABLE);
                return equipment != null && equipment.slot() == EquipmentSlot.CHEST && !stack.isOf(Items.ELYTRA);
            };
            swapEquippedOrPair(player, 6, wings, armor);
            return;
        }
        String mode = ModuleManager.ITEM_SWAP_MODE.get();
        if (mode.equals("Сфера ↔ Талик")) {
            swapEquippedOrPair(player, PlayerScreenHandler.OFFHAND_ID, stack -> stack.isOf(Items.PLAYER_HEAD), stack -> stack.isOf(Items.TOTEM_OF_UNDYING));
        } else if (mode.equals("Два талика")) {
            swapMatchingOffhand(player, Items.TOTEM_OF_UNDYING);
        } else {
            Predicate<ItemStack> head = stack -> stack.isOf(Items.PLAYER_HEAD);
            swapEquippedOrPair(player, PlayerScreenHandler.OFFHAND_ID, head, head);
        }
    }

    private static void swapMatchingOffhand(PlayerEntity player, net.minecraft.item.Item item) {
        var equipped = player.getOffHandStack();
        if (!equipped.isEmpty() && !equipped.isOf(item)) {
            int selected = player.getInventory().getSelectedSlot();
            Predicate<ItemStack> matches = stack -> stack.isOf(item);
            int first = player.getMainHandStack().isOf(item) ? selected : findHotbar(player, matches, -1);
            int second = first < 0 ? -1 : findHotbar(player, matches, first);
            if (second < 0) { missing(player); return; }
            swapHotbarSlots(player, first, second);
            return;
        }
        int fallback = -1;
        int selected = player.getInventory().getSelectedSlot();
        for (int step = 1; step <= 9; step++) {
            int index = (selected + step) % 9;
            var candidate = player.getInventory().getStack(index);
            if (!candidate.isOf(item)) continue;
            if (fallback < 0) fallback = index;
            if (!ItemStack.areEqual(candidate, equipped)) {
                sendSwap(player, PlayerScreenHandler.OFFHAND_ID, index);
                return;
            }
        }
        if (fallback < 0) missing(player);
        else {
            sendSwap(player, PlayerScreenHandler.OFFHAND_ID, fallback);
            selectIdenticalSlot(player, fallback);
        }
    }

    private static void swapEquippedOrPair(PlayerEntity player, int destination, Predicate<ItemStack> first, Predicate<ItemStack> second) {
        ItemStack equipped = player.playerScreenHandler.getSlot(destination).getStack();
        int replacement = first.test(equipped) ? findHotbar(player, second, -1)
                : second.test(equipped) ? findHotbar(player, first, -1) : -1;
        if (replacement >= 0 && player.playerScreenHandler.getSlot(destination).canTakeItems(player)) sendSwap(player, destination, replacement);
        else swapPair(player, first, second);
    }

    private static void swapPair(PlayerEntity player, Predicate<ItemStack> first, Predicate<ItemStack> second) {
        int firstSlot = findHotbar(player, first, -1);
        if (firstSlot < 0) { missing(player); return; }
        int secondSlot = findHotbar(player, second, firstSlot);
        if (secondSlot < 0) { missing(player); return; }
        swapHotbarSlots(player, firstSlot, secondSlot);
    }

    private static void swapHotbarSlots(PlayerEntity player, int firstSlot, int secondSlot) {
        if (ItemStack.areEqual(player.getInventory().getStack(firstSlot), player.getInventory().getStack(secondSlot))) {
            selectIdenticalSlot(player, secondSlot);
            return;
        }
        for (var slot : player.playerScreenHandler.slots) {
            if (slot.inventory == player.getInventory() && slot.getIndex() == firstSlot) {
                sendSwap(player, slot.id, secondSlot);
                return;
            }
        }
    }

    private static void selectIdenticalSlot(PlayerEntity player, int slot) {
        player.getInventory().setSelectedSlot(slot);
        player.sendMessage(net.minecraft.text.Text.literal("Одинаковые предметы · выбран слот " + (slot + 1)), true);
    }

    private static void missing(PlayerEntity player) {
        player.sendMessage(net.minecraft.text.Text.literal("Swap: нужного предмета нет в хотбаре"), true);
    }

    private static void sendSwap(PlayerEntity player, int destination, int hotbar) {
        MinecraftClient.getInstance().interactionManager.clickSlot(
                player.playerScreenHandler.syncId, destination, hotbar, SlotActionType.SWAP, player);
    }

    private static int findHotbar(PlayerEntity player, Predicate<ItemStack> item, int excluded) {
        for (int slot = 0; slot < 9; slot++) {
            if (slot != excluded && item.test(player.getInventory().getStack(slot))) return slot;
        }
        return -1;
    }
}
