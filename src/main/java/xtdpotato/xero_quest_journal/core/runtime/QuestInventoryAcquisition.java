package xtdpotato.xero_quest_journal.core.runtime;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Finds direct inventory gains that have no pickup, craft or smelt event. */
final class QuestInventoryAcquisition {
    private static final Map<ServerPlayer, QuestInventoryAcquisition> PLAYERS = new WeakHashMap<>();

    private List<ItemStack> previous;
    private final List<ItemStack> reported = new ArrayList<>();

    private QuestInventoryAcquisition(List<ItemStack> inventory) {
        previous = inventory.stream().map(ItemStack::copy).toList();
    }

    static void start(ServerPlayer player) {
        PLAYERS.put(player, new QuestInventoryAcquisition(inventory(player)));
    }

    static void stop(ServerPlayer player) {
        PLAYERS.remove(player);
    }

    static void reported(ServerPlayer player, ItemStack stack, int count) {
        var state = PLAYERS.get(player);
        if (state != null) state.reported.add(stack.copyWithCount(count));
    }

    static void tick(ServerPlayer player) {
        List<ItemStack> current = inventory(player);
        var state = PLAYERS.computeIfAbsent(player, ignored -> new QuestInventoryAcquisition(current));
        if (unchanged(current, state.previous)) {
            state.reported.clear();
            return;
        }
        List<ItemStack> before = state.previous;
        state.previous = current.stream().map(ItemStack::copy).toList();
        List<ItemStack> gains = gains(before, state.previous, state.reported);
        state.reported.clear();
        for (ItemStack stack : gains) QuestConditionEvents.acquired(player, stack, stack.getCount());
    }

    private static List<ItemStack> inventory(ServerPlayer player) {
        var inventory = player.getInventory();
        List<ItemStack> stacks = new ArrayList<>(inventory.getContainerSize() + 1);
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) stacks.add(inventory.getItem(slot));
        stacks.add(player.containerMenu.getCarried());
        return stacks;
    }

    private static boolean unchanged(List<ItemStack> current, List<ItemStack> previous) {
        if (current.size() != previous.size()) return false;
        for (int i = 0; i < current.size(); i++) {
            if (!ItemStack.matches(current.get(i), previous.get(i))) return false;
        }
        return true;
    }

    private static List<ItemStack> gains(List<ItemStack> before, List<ItemStack> after, List<ItemStack> reported) {
        Map<Item, Integer> remaining = new HashMap<>();
        addTotals(remaining, after, 1);
        addTotals(remaining, before, -1);
        addTotals(remaining, reported, -1);
        List<ItemStack> gains = new ArrayList<>();
        List<ItemStack> checked = new ArrayList<>();
        for (ItemStack stack : after) {
            int net = remaining.getOrDefault(stack.getItem(), 0);
            if (stack.isEmpty() || net <= 0 || countMatching(stack, checked) > 0) continue;
            checked.add(stack);
            // An item changing durability or other components in place is not a new item.
            int count = countMatching(stack, after) - countMatching(stack, before) - countMatching(stack, reported);
            if (count <= 0) continue;
            count = Math.min(net, count);
            gains.add(stack.copyWithCount(count));
            remaining.put(stack.getItem(), net - count);
        }
        return gains;
    }

    private static void addTotals(Map<Item, Integer> totals, List<ItemStack> stacks, int sign) {
        for (ItemStack stack : stacks) {
            if (!stack.isEmpty()) totals.merge(stack.getItem(), sign * stack.getCount(), Integer::sum);
        }
    }

    private static int countMatching(ItemStack target, List<ItemStack> stacks) {
        int count = 0;
        for (ItemStack stack : stacks) {
            if (!stack.isEmpty() && ItemStack.isSameItemSameComponents(target, stack)) count += stack.getCount();
        }
        return count;
    }
}
