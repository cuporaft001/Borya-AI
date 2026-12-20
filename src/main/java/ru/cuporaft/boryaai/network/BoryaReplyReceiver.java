package ru.cuporaft.boryaai.network;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Bridges the client's DeepSeek reply to the real BoryaEntity.
 * McFriend is All-Rights-Reserved, so the bridge uses its public API by reflection
 * and does not bundle, patch, or redistribute McFriend classes.
 */
public final class BoryaReplyReceiver {
    private static final String BORYA_CLASS = "net.donila.friend.entity.BoryaEntity";
    private static final double MAX_DISTANCE_SQUARED = 64.0;
    private static final long MIN_INTERVAL_MS = 1800L;
    private static final ConcurrentHashMap<UUID, Long> LAST_REPLY = new ConcurrentHashMap<>();

    private BoryaReplyReceiver() {}

    public static void register() {
        PayloadTypeRegistry.playC2S().register(BoryaReplyPayload.ID, BoryaReplyPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(BoryaReplyPayload.ID, (payload, context) ->
                deliver(context.player(), payload));
    }

    private static void deliver(ServerPlayerEntity player, BoryaReplyPayload payload) {
        if (payload.text().isBlank() || payload.text().length() > 900) return;

        final UUID entityId;
        try {
            entityId = UUID.fromString(payload.entityUuid());
        } catch (IllegalArgumentException exception) {
            player.sendMessage(Text.literal("Не удалось найти Борю. Открой чат рядом с ней ещё раз."), false);
            return;
        }

        ServerWorld world = player.getServerWorld();
        Entity target = world.getEntity(entityId);
        if (target == null || !isBorya(target)) {
            player.sendMessage(Text.literal("Боря сейчас не рядом или её уже нет в мире."), false);
            return;
        }
        if (player.squaredDistanceTo(target) > MAX_DISTANCE_SQUARED) {
            player.sendMessage(Text.literal("Подойди поближе к Боре, чтобы она тебя услышала."), false);
            return;
        }

        long now = System.currentTimeMillis();
        Long previous = LAST_REPLY.put(player.getUuid(), now);
        if (previous != null && now - previous < MIN_INTERVAL_MS) {
            LAST_REPLY.put(player.getUuid(), previous);
            player.sendMessage(Text.literal("Боря ещё не успела договорить."), false);
            return;
        }

        try {
            Object bubble = target.getClass().getMethod("bubble").invoke(target);
            Method speak = Arrays.stream(bubble.getClass().getMethods())
                    .filter(method -> Modifier.isPublic(method.getModifiers()))
                    .filter(method -> method.getParameterCount() == 2)
                    .filter(method -> method.getParameterTypes()[0] == String.class)
                    .filter(method -> method.getParameterTypes()[1] == String.class)
                    .findFirst()
                    .orElseThrow(() -> new NoSuchMethodException("Bubble(String, String)"));
            speak.invoke(bubble, payload.text(), "");
        } catch (ReflectiveOperationException | RuntimeException exception) {
            player.sendMessage(Text.literal("Не получилось передать ответ в диалог Бори: "
                    + exception.getClass().getSimpleName()), false);
        }
    }

    private static boolean isBorya(Entity entity) {
        for (Class<?> type = entity.getClass(); type != null; type = type.getSuperclass()) {
            if (BORYA_CLASS.equals(type.getName())) return true;
        }
        return false;
    }
}
