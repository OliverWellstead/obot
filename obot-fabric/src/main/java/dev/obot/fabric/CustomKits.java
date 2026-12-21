package dev.obot.fabric;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.core.HolderLookup;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Saves and loads operator-made kits. Each kit is encoded as JSON (36 inventory
 * slots, four armour slots and the off hand) and stored as Base64 text.
 */
final class CustomKits {

    private static final Gson GSON = new GsonBuilder().create();

    private CustomKits() {
    }

    static String encode(ItemStack[] storage, ItemStack helmet, ItemStack chest, ItemStack legs,
            ItemStack boots, ItemStack offHand, HolderLookup.Provider registries) {
        RegistryOps<JsonElement> ops = RegistryOps.create(com.mojang.serialization.JsonOps.INSTANCE, registries);
        JsonObject root = new JsonObject();
        JsonArray list = new JsonArray();
        for (int i = 0; i < storage.length; i++) {
            ItemStack stack = storage[i] == null ? ItemStack.EMPTY : storage[i];
            JsonObject entry = new JsonObject();
            entry.addProperty("slot", i);
            if (!stack.isEmpty()) {
                entry.add("item", ItemStack.CODEC.encodeStart(ops, stack).getOrThrow());
            }
            list.add(entry);
        }
        root.add("items", list);
        root.add("helmet", encodeStack(ops, helmet));
        root.add("chest", encodeStack(ops, chest));
        root.add("legs", encodeStack(ops, legs));
        root.add("boots", encodeStack(ops, boots));
        root.add("offhand", encodeStack(ops, offHand));
        return Base64.getEncoder().encodeToString(GSON.toJson(root).getBytes(StandardCharsets.UTF_8));
    }

    private static JsonElement encodeStack(RegistryOps<JsonElement> ops, ItemStack stack) {
        return ItemStack.CODEC.encodeStart(ops, stack == null ? ItemStack.EMPTY : stack).getOrThrow();
    }

    static Kit decode(String id, String encoded, HolderLookup.Provider registries) {
        try {
            byte[] bytes = Base64.getDecoder().decode(encoded);
            String json = new String(bytes, StandardCharsets.UTF_8);
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            RegistryOps<JsonElement> ops = RegistryOps.create(com.mojang.serialization.JsonOps.INSTANCE, registries);
            ItemStack[] storage = new ItemStack[36];
            for (int i = 0; i < storage.length; i++) {
                storage[i] = ItemStack.EMPTY;
            }
            JsonArray list = root.has("items") ? root.getAsJsonArray("items") : new JsonArray();
            for (JsonElement element : list) {
                if (!element.isJsonObject()) {
                    continue;
                }
                JsonObject entry = element.getAsJsonObject();
                int slot = entry.has("slot") ? entry.get("slot").getAsInt() : -1;
                if (slot < 0 || slot >= 36) {
                    continue;
                }
                if (entry.has("item")) {
                    storage[slot] = ItemStack.CODEC.parse(ops, entry.get("item")).result().orElse(ItemStack.EMPTY);
                }
            }
            ItemStack helmet = decodeStack(root, "helmet", ops);
            ItemStack chest = decodeStack(root, "chest", ops);
            ItemStack legs = decodeStack(root, "legs", ops);
            ItemStack boots = decodeStack(root, "boots", ops);
            ItemStack offHand = decodeStack(root, "offhand", ops);
            ItemStack mainHand = storage[0];
            boolean hasBow = mainHand.is(Items.BOW) || mainHand.is(Items.CROSSBOW);
            for (ItemStack stack : storage) {
                if (stack.is(Items.BOW) || stack.is(Items.CROSSBOW)) {
                    hasBow = true;
                }
            }
            return new Kit.Builder(id)
                    .displayName("&f" + id)
                    .armor(helmet, chest, legs, boots)
                    .hands(mainHand, offHand)
                    .items(storage)
                    .ranged(hasBow)
                    .mace(mainHand.is(Items.MACE))
                    .shield(offHand.is(Items.SHIELD))
                    .build();
        } catch (Exception e) {
            ObotState.LOGGER.warn("Could not load custom kit '" + id + "': " + e.getMessage());
            return null;
        }
    }

    private static ItemStack decodeStack(JsonObject root, String key, RegistryOps<JsonElement> ops) {
        if (!root.has(key)) {
            return ItemStack.EMPTY;
        }
        return ItemStack.CODEC.parse(ops, root.get(key)).result().orElse(ItemStack.EMPTY);
    }
}
