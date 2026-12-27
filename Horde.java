package godshard;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;

/** Ночная орда (1% за ночь) и выпадение ингредиентов. */
public class Horde {
    private static final double CHANCE = 0.01;
    private static final String MAIN = "godshard_main";
    private static final String BOSS = "godshard_boss";
    private static final Set<UUID> SPECIAL = new HashSet<>();
    private static final Set<UUID> DRAGONS = new HashSet<>();
    private static boolean wasDark = true; // чтобы не бросать шанс сразу после запуска ночью

    static void register() {
        ServerTickEvents.END_SERVER_TICK.register(Horde::tick);
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (Totem.isHelper(entity)) return;
            if (SPECIAL.remove(entity.getUUID())) drop(entity, Totem.SKULL);
            if (entity.getType() == EntityTypes.WITHER) drop(entity, Totem.AMETHYST);
            if (entity.getType() == EntityTypes.WARDEN) drop(entity, Totem.ECHO);
        });
    }

    private static void drop(LivingEntity at, Item item) {
        ItemEntity stack = new ItemEntity(at.level(), at.getX(), at.getY() + 0.5, at.getZ(), new ItemStack(item));
        stack.setGlowingTag(true);
        at.level().addFreshEntity(stack);
    }

    private static void tick(MinecraftServer server) {
        if (server.getTickCount() % 20 != 0) return;

        // дракон умирает особым образом, поэтому следим за ним отдельно
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity.getType() != EntityTypes.ENDER_DRAGON || !(entity instanceof LivingEntity dragon)) continue;
                if (!dragon.isDeadOrDying() || !DRAGONS.add(dragon.getUUID())) continue;
                ServerPlayer nearest = null;
                for (ServerPlayer p : level.players()) {
                    if (nearest == null || p.distanceToSqr(dragon) < nearest.distanceToSqr(dragon)) nearest = p;
                }
                if (nearest != null) nearest.getInventory().add(new ItemStack(Totem.DISC));
                if (nearest != null) nearest.sendSystemMessage(Component.literal("Вы получили пластинку Пустоты"));
            }
        }

        ServerLevel world = server.overworld();
        boolean dark = world.isDarkOutside() && !world.isThundering();
        boolean nightStarted = dark && !wasDark;
        wasDark = dark;
        if (!nightStarted || world.getDifficulty() == Difficulty.PEACEFUL || world.players().isEmpty()) return;

        ServerPlayer target = world.players().get(world.getRandom().nextInt(world.players().size()));
        boolean test = false;
        for (ServerPlayer p : world.players()) {
            if (GodShard.isTesting(p)) { target = p; test = true; }
        }
        if (test || world.getRandom().nextDouble() < CHANCE) spawn(world, target);
    }

    private static void spawn(ServerLevel level, ServerPlayer player) {
        RandomSource random = level.getRandom();
        int total = 30 + random.nextInt(21);
        for (int i = 0; i < total; i++) {
            int rank = i == 0 ? 2 : i <= 3 ? 1 : 0; // босс, 3 главных, остальные
            Mob mob;
            if (rank == 2) mob = EntityTypes.WITHER_SKELETON.create(level, EntitySpawnReason.TRIGGERED);
            else if (rank == 1 || i % 3 == 0) mob = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.TRIGGERED);
            else if (i % 3 == 1) mob = EntityTypes.SKELETON.create(level, EntitySpawnReason.TRIGGERED);
            else mob = EntityTypes.SPIDER.create(level, EntitySpawnReason.TRIGGERED);
            if (mob == null) continue;

            double angle = random.nextDouble() * Math.PI * 2;
            double radius = 12 + random.nextDouble() * 12;
            BlockPos pos = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(
                    player.getX() + Math.cos(angle) * radius, 0, player.getZ() + Math.sin(angle) * radius));
            mob.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
            Totem.equip(mob, false);

            if (rank > 0) {
                int power = rank == 2 ? 5 : 2;
                boost(mob, power);
                mob.addTag(rank == 2 ? BOSS : MAIN);
                mob.setCustomName(Component.literal(rank == 2 ? "Ла Масьон" : "Приспешник Ла Масьона")
                        .withColor(rank == 2 ? 0xFF2222 : 0xFF9900));
                mob.setCustomNameVisible(true);
                mob.setGlowingTag(true);
                mob.setPersistenceRequired();
                SPECIAL.add(mob.getUUID());
            }
            level.addFreshEntity(mob);
            mob.setTarget(player);
        }
        level.getServer().getPlayerList().broadcastSystemMessage(Component.literal(
                "Орда Ла Масьона напала на " + player.getName().getString() + "!").withColor(0x800020), false);
    }

    private static void boost(Mob mob, int power) {
        var health = mob.getAttribute(Attributes.MAX_HEALTH);
        var damage = mob.getAttribute(Attributes.ATTACK_DAMAGE);
        if (health != null) health.setBaseValue(health.getBaseValue() * power);
        if (damage != null) damage.setBaseValue(damage.getBaseValue() * power);
        mob.setHealth(mob.getMaxHealth());
    }
}
