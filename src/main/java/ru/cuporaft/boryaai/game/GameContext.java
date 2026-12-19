package ru.cuporaft.boryaai.game;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.util.math.Box;
import net.minecraft.world.World;

import java.util.List;

/** Sends only a small, non-identifying snapshot of the current game state to the model. */
public final class GameContext {
    private static final String BORYA_CLASS = "net.donila.friend.entity.BoryaEntity";

    private GameContext() {}

    public static String describe(MinecraftClient client) {
        if (client == null || client.player == null || client.world == null) {
            return "Игровой мир сейчас недоступен.";
        }

        World world = client.world;
        StringBuilder context = new StringBuilder();
        context.append("Мод Боря установлен: ").append(FabricLoader.getInstance().isModLoaded("mcfriend") ? "да" : "нет/не обнаружен").append(".\n");
        context.append("Измерение: ").append(world.getRegistryKey().getValue()).append(".\n");
        long dayTime = Math.floorMod(world.getTimeOfDay(), 24000L);
        context.append("Время суток: ").append(dayTime < 13000L ? "день" : "ночь").append(".\n");
        context.append("Погода: ").append(world.isRaining() ? "дождь" : "без дождя").append(".\n");
        context.append("Здоровье игрока: ").append(Math.round(client.player.getHealth() * 10.0) / 10.0)
                .append(" из ").append(Math.round(client.player.getMaxHealth() * 10.0) / 10.0).append(".\n");

        Box nearby = client.player.getBoundingBox().expand(32.0);
        List<Entity> boryas = world.getEntitiesByClass(Entity.class, nearby,
                entity -> BORYA_CLASS.equals(entity.getClass().getName()));
        if (boryas.isEmpty()) {
            context.append("Боря сейчас не обнаружен среди загруженных сущностей в радиусе 32 блоков. Возможно, он дальше или его чанк не загружен. Не утверждай, что видишь его.");
        } else {
            Entity borya = boryas.getFirst();
            context.append("Боря обнаружен рядом, расстояние до игрока: ")
                    .append(Math.round(borya.distanceTo(client.player) * 10.0) / 10.0).append(" блоков.");
            if (borya instanceof LivingEntity living) {
                context.append(" Его здоровье: ").append(Math.round(living.getHealth() * 10.0) / 10.0)
                        .append(" из ").append(Math.round(living.getMaxHealth() * 10.0) / 10.0).append(".");
            }
        }

        int nearbyHostiles = world.getEntitiesByClass(HostileEntity.class,
                client.player.getBoundingBox().expand(12.0), Entity::isAlive).size();
        context.append("\nЗлые мобы в пределах 12 блоков от игрока: ").append(nearbyHostiles).append(".");
        context.append("\nТочные координаты, имя игрока и содержимое инвентаря не передаются.");
        return context.toString();
    }
}
