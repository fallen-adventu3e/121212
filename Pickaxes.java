package godshard;

import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

/** Три кирки лучше незеритовой (у неё 2031 прочности и скорость 9). */
public class Pickaxes {
    private static Item abyss;
    private static Item titan;
    private static Item gods;
    private static Item masion;
    private static Item absolute;

    static void register() {
        abyss = create("abyss_pickaxe", 3500, 13f, 5f);
        titan = create("titan_pickaxe", 5000, 18f, 6f);
        gods = create("gods_pickaxe", 10000, 26f, 8f);

        masion = create("masion_pickaxe", 20000, 52f, 16f);
        absolute = create("absolute_pickaxe", 60000, 156f, 48f);

        LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
            // только блоки; сундуки, шалкеры и т.п. не умножаем
            if (!context.hasParameter(LootContextParams.BLOCK_STATE)
                    || context.hasParameter(LootContextParams.BLOCK_ENTITY)
                    || !context.hasParameter(LootContextParams.TOOL)) return;
            if (!(context.getOptional(LootContextParams.TOOL) instanceof ItemStack tool)) return;

            Item used = tool.getItem();
            int multiplier;
            float chance;
            if (used == titan) { multiplier = 2; chance = 0.05f; }
            else if (used == gods) { multiplier = 4; chance = 0.05f; }
            else if (used == masion) { multiplier = 10; chance = 0.01f; }
            else if (used == absolute) { multiplier = 25; chance = 0.025f; }
            else return;
            if (context.getRandom().nextFloat() >= chance) return;
            int size = drops.size();
            for (int i = 0; i < size; i++) {
                for (int copy = 1; copy < multiplier; copy++) drops.add(drops.get(i).copy());
            }
        });
    }

    private static Item create(String name, int durability, float speed, float damage) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM,
                Identifier.fromNamespaceAndPath("godshard", name));
        ToolMaterial material = new ToolMaterial(BlockTags.INCORRECT_FOR_NETHERITE_TOOL,
                durability, speed, damage, 22, ItemTags.NETHERITE_TOOL_MATERIALS);
        return Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties()
                .setId(key)
                .pickaxe(material, 1.0f, -2.8f)
                .rarity(Rarity.EPIC)
                .fireResistant()));
    }
}
