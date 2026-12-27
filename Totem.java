package godshard;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.monster.warden.WardenAi;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.Level;

/** Тотем Ла Масьона: эффекты в инвентаре и помощники по ПКМ. */
public class Totem extends Item {
    static Item SKULL, DISC, AMETHYST, ECHO, TOTEM;

    private static final int COOLDOWN = 5 * 60 * 20;
    private static final int LIFETIME = 3 * 60 * 20;
    private static final String[] NAMES = {"Визер-скелеты x5", "Зомби x5", "Скелеты в броне x5", "Вардены x3"};
    private static final Map<UUID, Helper> HELPERS = new HashMap<>();
    private static final Map<UUID, Integer> USED = new HashMap<>();
    private static final Map<UUID, Integer> CHOICE = new HashMap<>();

    private record Helper(Mob mob, UUID owner, int until) {}

    public Totem(Properties properties) {
        super(properties);
    }

    static void register() {
        SKULL = create("masion_skull", p -> new Item(p.rarity(Rarity.RARE)));
        DISC = create("void_disc", p -> new Item(p.rarity(Rarity.RARE)));
        AMETHYST = create("wither_amethyst", p -> new Item(p.rarity(Rarity.RARE)));
        ECHO = create("abyss_echo", p -> new Item(p.rarity(Rarity.RARE)));
        TOTEM = create("masion_totem", p -> new Totem(p.stacksTo(1).rarity(Rarity.EPIC).fireResistant()));

        ServerTickEvents.END_SERVER_TICK.register(Totem::tick);
        // помощники не ранят игроков и друг друга
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
                !(source.getEntity() != null && HELPERS.containsKey(source.getEntity().getUUID())
                        && (entity instanceof Player || isHelper(entity))));
        // убитый помощник исчезает без лута
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            if (!isHelper(entity)) return true;
            HELPERS.remove(entity.getUUID());
            entity.discard();
            return false;
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            HELPERS.values().forEach(h -> h.mob().discard());
            HELPERS.clear();
            USED.clear();
        });
    }

    private static Item create(String name, Function<Properties, Item> factory) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM,
                Identifier.fromNamespaceAndPath("godshard", name));
        return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(new Properties().setId(key)));
    }

    static boolean isHelper(LivingEntity entity) {
        return HELPERS.containsKey(entity.getUUID());
    }

    @Override
    public InteractionResult use(Level level, Player user, InteractionHand hand) {
        if (level.isClientSide() || !(user instanceof ServerPlayer player)) return InteractionResult.SUCCESS;
        ServerLevel world = (ServerLevel) level;
        boolean chooser = player.getName().getString().equalsIgnoreCase("Adventu3e");

        // Adventu3e: Shift + ПКМ переключает, ПКМ призывает выбранное
        if (chooser && player.isShiftKeyDown()) {
            int next = (CHOICE.getOrDefault(player.getUUID(), 0) + 1) % NAMES.length;
            CHOICE.put(player.getUUID(), next);
            say(player, "Выбрано: " + NAMES[next]);
            return InteractionResult.SUCCESS;
        }

        int now = world.getServer().getTickCount();
        int left = USED.getOrDefault(player.getUUID(), -COOLDOWN) + COOLDOWN - now;
        if (left > 0) {
            say(player, "Тотем перезаряжается: " + (left / 20) + " сек.");
            return InteractionResult.SUCCESS;
        }

        int kind;
        if (chooser) {
            kind = CHOICE.getOrDefault(player.getUUID(), 0);
        } else {
            // веса 30 / 50 / 10 / 1
            int roll = world.getRandom().nextInt(91);
            kind = roll < 30 ? 0 : roll < 80 ? 1 : roll < 90 ? 2 : 3;
        }

        int count = kind == 3 ? 3 : 5;
        for (int i = 0; i < count; i++) {
            Mob mob = switch (kind) {
                case 0 -> EntityTypes.WITHER_SKELETON.create(world, EntitySpawnReason.TRIGGERED);
                case 1 -> EntityTypes.ZOMBIE.create(world, EntitySpawnReason.TRIGGERED);
                case 2 -> EntityTypes.SKELETON.create(world, EntitySpawnReason.TRIGGERED);
                default -> EntityTypes.WARDEN.create(world, EntitySpawnReason.TRIGGERED);
            };
            if (mob == null) continue;
            double angle = Math.PI * 2 * i / count;
            mob.setPos(player.getX() + Math.cos(angle) * 2.5, player.getY(), player.getZ() + Math.sin(angle) * 2.5);
            equip(mob, kind == 2);
            mob.setCustomName(Component.literal("Помощник " + player.getName().getString()).withColor(0x55FF55));
            mob.setPersistenceRequired();
            if (mob instanceof Warden warden) WardenAi.setDigCooldown(warden);
            HELPERS.put(mob.getUUID(), new Helper(mob, player.getUUID(), now + LIFETIME));
            world.addFreshEntity(mob);
            mob.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, LIFETIME));
        }
        USED.put(player.getUUID(), now);
        say(player, "Призваны: " + NAMES[kind]);
        return InteractionResult.SUCCESS;
    }

    static void equip(Mob mob, boolean iron) {
        if (mob.getType() == EntityTypes.SKELETON) mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
        if (mob.getType() == EntityTypes.WITHER_SKELETON) {
            mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        }
        if (iron) {
            mob.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            mob.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            mob.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
            mob.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
        }
    }

    private static void say(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal(text).withColor(0x55FFAA));
    }

    private static void tick(MinecraftServer server) {
        int now = server.getTickCount();
        if (now % 10 != 0) return;

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            var inventory = player.getInventory();
            for (int i = 0; i < inventory.getContainerSize(); i++) {
                if (inventory.getItem(i).getItem() != TOTEM) continue;
                give(player, MobEffects.STRENGTH, 2);
                give(player, MobEffects.SPEED, 2);
                give(player, MobEffects.SATURATION, 6);
                give(player, MobEffects.LUCK, 3);
                give(player, MobEffects.HASTE, 5);
                give(player, MobEffects.WATER_BREATHING, 1);
                give(player, MobEffects.DOLPHINS_GRACE, 2);
                give(player, MobEffects.HERO_OF_THE_VILLAGE, 5);
                break;
            }
        }

        List<Helper> helpers = new ArrayList<>(HELPERS.values());
        for (Helper helper : helpers) {
            Mob mob = helper.mob();
            ServerPlayer owner = server.getPlayerList().getPlayer(helper.owner());
            if (now >= helper.until() || mob.isRemoved() || owner == null || owner.level() != mob.level()) {
                HELPERS.remove(mob.getUUID());
                mob.discard();
                continue;
            }

            LivingEntity enemy = null;
            for (Mob other : mob.level().getEntitiesOfClass(Mob.class, owner.getBoundingBox().inflate(16),
                    m -> m instanceof Enemy && !isHelper(m) && m.isAlive())) {
                if (enemy == null || other.distanceToSqr(mob) < enemy.distanceToSqr(mob)) enemy = other;
            }

            mob.setTarget(enemy);
            if (mob instanceof Warden warden) {
                WardenAi.setDigCooldown(warden);
                for (ServerPlayer p : server.getPlayerList().getPlayers()) warden.clearAnger(p);
                if (enemy != null) warden.increaseAngerAt(enemy, 80, false);
                owner.removeEffect(MobEffects.DARKNESS);
            }

            if (mob.distanceToSqr(owner) > 400) {
                mob.setPos(owner.getX(), owner.getY(), owner.getZ());
            } else if (enemy == null && mob.distanceToSqr(owner) > 16) {
                mob.getNavigation().moveTo(owner, 1.2);
            }
        }
    }

    private static void give(ServerPlayer player, Holder<MobEffect> effect, int level) {
        player.addEffect(new MobEffectInstance(effect, 300, level - 1, true, false));
    }
}
