package net.donila.friend.mind;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.donila.friend.McFriend;
import net.donila.friend.diary.Diary;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.meter.Meter;
import net.donila.friend.platform.Platform;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Native multi-provider AI brain attached directly to McFriend's real BoryaEntity. */
public final class BoryaBrain {
    private static final Map<UUID, State> STATES = new ConcurrentHashMap<>();
    private static final int MAX_EVENTS = 8;
    private static final int DEBOUNCE_TICKS = 24;
    private static final int MAX_REPLY_CHARS = 420;

    private BoryaBrain() {}

    public static void registerEvents() {
        Platform.get().events().attackBlock((player, level, hand, pos, direction) -> {
            BlockState block = level.getBlockState(pos);
            observe(level, player, "ты начал ломать " + block.getBlock().getName().getString(), false);
            return InteractionResult.PASS;
        });
        Platform.get().events().blockBroken((level, player, pos, state, blockEntity) ->
                observe(level, player, "ты сломал " + state.getBlock().getName().getString(), false));
        Platform.get().events().useBlock((player, level, hand, hit) -> {
            ItemStack held = player.getItemInHand(hand);
            if (!held.isEmpty() && held.getItem() instanceof net.minecraft.world.item.BlockItem) {
                observe(level, player, "ты пытаешься поставить " + held.getHoverName().getString(), false);
            } else {
                BlockState block = level.getBlockState(hit.getBlockPos());
                observe(level, player, "ты взаимодействовал с " + block.getBlock().getName().getString(), false);
            }
            return InteractionResult.PASS;
        });
        Platform.get().events().attackEntity((player, level, hand, target, hit) -> {
            observe(level, player, "ты ударил " + target.getName().getString(), true);
            return InteractionResult.PASS;
        });
        Platform.get().events().useEntity((player, level, hand, target, hit) -> {
            observe(level, player, "ты подошёл и взаимодействовал с " + target.getName().getString(), false);
            return InteractionResult.PASS;
        });
        Platform.get().events().useItem((player, level, hand) -> {
            ItemStack stack = player.getItemInHand(hand);
            if (!stack.isEmpty()) {
                observe(level, player, "ты использовал " + stack.getHoverName().getString(), false);
            }
            return InteractionResultHolder.pass(stack);
        });
        Platform.get().events().livingDamaged((entity, source, baseDamage, damageTaken, blocked) -> {
            if (source.getEntity() instanceof Player attacker && entity != attacker && damageTaken > 0.0F) {
                if (entity instanceof BoryaEntity borya) {
                    observeBorya(borya, attacker, "ты ударил меня", true);
                } else {
                    observe(entity.level(), attacker, "ты ударил " + entity.getName().getString(), true);
                }
            } else if (entity instanceof BoryaEntity borya && damageTaken > 0.0F) {
                Player nearby = borya.level().getNearestPlayer(
                        borya.getX(), borya.getY(), borya.getZ(), range(Settings.get()), candidate -> !candidate.isSpectator());
                if (nearby instanceof ServerPlayer serverPlayer) {
                    Entity attacker = source.getEntity();
                    observeBorya(borya, serverPlayer, "меня ранил " +
                            (attacker == null ? "какая-то опасность" : attacker.getName().getString()), true);
                }
            }
            if (entity instanceof Player player && damageTaken > 0.0F) {
                Entity attacker = source.getEntity();
                observe(entity.level(), player, "тебя ранил " +
                        (attacker == null ? "кто-то" : attacker.getName().getString()), true);
            }
        });
        Platform.get().events().livingDeath((entity, source) -> {
            if (source.getEntity() instanceof Player player && !(entity instanceof Player)) {
                observe(entity.level(), player, "ты победил " + entity.getName().getString(), true);
            }
        });
        Platform.get().events().entityUnload((entity, world) -> {
            if (entity instanceof BoryaEntity) STATES.remove(entity.getUUID());
        });
        Platform.get().events().serverStopped(server -> STATES.clear());
    }

    /** Called from the original BoryaEntity.customServerAiStep(). */
    public static void tick(BoryaEntity borya) {
        if (borya.level().isClientSide || !borya.isAlive()) return;
        Settings settings = Settings.get();
        if (!settings.enabled || !settings.aiReactionsEnabled || settings.requiresApiKey()) return;

        State state = STATES.computeIfAbsent(borya.getUUID(), ignored -> new State());
        long now = borya.level().getGameTime();
        if (borya.tickCount % 10 == 0) watchPlayer(borya, state, settings);
        if (state.events.isEmpty() || state.thinking || now - state.lastEventTick < DEBOUNCE_TICKS) return;

        long cooldown = Math.max(5, Math.min(120, settings.aiReactionCooldownSeconds)) * 20L;
        if (now - state.lastRequestTick < cooldown || borya.isSleeping() || borya.bubble().говорит()) return;
        if (!(borya.level() instanceof ServerLevel world)) return;

        Player found = state.player == null ? null : world.getPlayerByUUID(state.player);
        if (!(found instanceof ServerPlayer player) || !player.isAlive()) {
            state.events.clear();
            state.player = null;
            return;
        }
        double range = range(settings);
        if (borya.distanceTo(player) > range) return;

        String events = String.join("\n", state.events);
        state.events.clear();
        request(borya, player, "РЕАКЦИЯ НА СОБЫТИЯ ИГРОКА\n" + events, "наблюдение", state);
    }

    public static void gift(BoryaEntity borya, Player player, ItemStack stack) {
        if (player instanceof ServerPlayer serverPlayer && stack != null && !stack.isEmpty()) {
            observeBorya(borya, serverPlayer, "ты подарил мне " + stack.getHoverName().getString(), false);
        }
    }

    /** Routes ordinary Minecraft chat messages addressed to Borya into the native dialogue. */
    public static void chatMessage(ServerPlayer player, String rawMessage) {
        if (player == null || rawMessage == null) return;
        String message = rawMessage.strip();
        int prefixLength;
        if (message.regionMatches(true, 0, "Боря", 0, 4)) prefixLength = 4;
        else if (message.regionMatches(true, 0, "Borya", 0, 5)) prefixLength = 5;
        else return;
        String request = message.substring(prefixLength).replaceFirst("^[\\s,:;.!?—-]+", "").strip();
        if (request.isEmpty()) request = "Ты здесь?";
        Settings settings = Settings.get();
        if (!settings.enabled || settings.requiresApiKey() || !(player.level() instanceof ServerLevel world)) return;
        double max = range(settings);
        BoryaEntity nearest = null;
        double best = max * max;
        for (BoryaEntity candidate : world.getEntitiesOfClass(BoryaEntity.class, player.getBoundingBox().inflate(max), Entity::isAlive)) {
            double distance = candidate.distanceToSqr(player);
            if (distance < best) { best = distance; nearest = candidate; }
        }
        if (nearest != null) chat(nearest, player, request);
    }

    public static boolean chat(BoryaEntity borya, ServerPlayer player, String message) {
        if (message == null || message.isBlank()) return false;
        Settings settings = Settings.get();
        if (!settings.enabled || settings.requiresApiKey()) {
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                    "Сначала настрой ИИ в меню Бори клавишей P."));
            return false;
        }
        if (borya.distanceTo(player) > range(settings)) {
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                    "Подойди поближе к Боре, чтобы он тебя услышал."));
            return false;
        }

        long now = borya.level().getGameTime();
        borya.diary().write(now, "игрок сказал", message, "", 1, "разговор", "чат", player.getName().getString());
        State state = STATES.computeIfAbsent(borya.getUUID(), ignored -> new State());
        if (!request(borya, player, "ТЫ ОБРАТИЛСЯ К БОРЕ\n" + message, "чат", state)) {
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal("Боря сейчас занят."));
            return false;
        }
        return true;
    }

    public static boolean dialogue(BoryaEntity borya, ServerPlayer player, String name, String task, List<String> answers) {
        Settings settings = Settings.get();
        if (!settings.enabled || settings.requiresApiKey()) return false;
        State state = STATES.computeIfAbsent(borya.getUUID(), ignored -> new State());
        String prompt = "СИТУАЦИЯ ДИАЛОГА «" + name + "».\n" + task
                + "\nВозможные ответы игрока: " + String.join(", ", answers);
        return request(borya, player, prompt, "диалог", state);
    }

    private static boolean request(BoryaEntity borya, ServerPlayer player, String userPrompt, String source, State state) {
        Settings settings = Settings.get();
        if (!settings.enabled || settings.requiresApiKey() || state.thinking) return false;
        if (!(borya.level() instanceof ServerLevel world)) return false;

        state.thinking = true;
        state.lastRequestTick = world.getGameTime();
        String fullPrompt = worldContext(borya, player) + "\n\n" + userPrompt;
        Llm.ask(settings.forRequest(), personality(), fullPrompt).whenComplete((answer, error) ->
                world.getServer().execute(() -> {
                    state.thinking = false;
                    if (borya.isRemoved() || !borya.isAlive() || borya.level() != world) return;
                    if (error != null) {
                        String reason = rootMessage(error);
                        McFriend.LOGGER.warn("Боря: ИИ-провайдер не ответил: {}", reason);
                        if (player.isAlive()) {
                            player.sendSystemMessage(net.minecraft.network.chat.Component.literal("ИИ-провайдер не ответил: " + reason));
                        }
                        return;
                    }
                    if (answer == null || answer.isBlank()) return;
                    String text = answer.strip();
                    if (text.equalsIgnoreCase("[МОЛЧУ]") || text.equalsIgnoreCase("МОЛЧУ")) return;
                    if (text.length() > MAX_REPLY_CHARS) text = text.substring(0, MAX_REPLY_CHARS - 1) + "…";
                    borya.bubble().сказать(text, "спокойно", player);
                    borya.diary().write(world.getGameTime(), "ИИ сказал", text, "", 1, source,
                            userPrompt, player.getName().getString());
                })
        );
        return true;
    }

    private static void observe(Level level, Player player, String event, boolean urgent) {
        if (level.isClientSide || !(level instanceof ServerLevel world) || player == null || player.isSpectator()) return;
        Settings settings = Settings.get();
        if (!settings.enabled || !settings.aiReactionsEnabled || settings.requiresApiKey()) return;
        double radius = range(settings);
        AABB area = player.getBoundingBox().inflate(radius);
        for (BoryaEntity borya : world.getEntitiesOfClass(BoryaEntity.class, area, Entity::isAlive)) {
            if (borya.distanceToSqr(player) <= radius * radius) observeBorya(borya, player, event, urgent);
        }
    }

    private static void observeBorya(BoryaEntity borya, Player player, String event, boolean urgent) {
        Settings settings = Settings.get();
        if (!settings.enabled || !settings.aiReactionsEnabled || settings.requiresApiKey()) return;
        if (!(borya.level() instanceof ServerLevel)) return;
        State state = STATES.computeIfAbsent(borya.getUUID(), ignored -> new State());
        if (state.player != null && !state.player.equals(player.getUUID())) state.events.clear();
        state.player = player.getUUID();
        if (state.events.size() >= MAX_EVENTS) state.events.removeFirst();
        state.events.addLast(event);
        long now = borya.level().getGameTime();
        borya.diary().write(now, "игрок сделал", event, "", 1, "наблюдение", "действие", player.getName().getString());
        state.lastEventTick = now - (urgent ? DEBOUNCE_TICKS : 0);
    }

    private static void watchPlayer(BoryaEntity borya, State state, Settings settings) {
        if (!(borya.level() instanceof ServerLevel world)) return;
        Player player = world.getNearestPlayer(borya.getX(), borya.getY(), borya.getZ(), range(settings), candidate -> !candidate.isSpectator());
        if (player == null) {
            state.lastDistance = -1.0;
            state.wasSneaking = false;
            state.wasSprinting = false;
            state.lookTicks = 0;
            state.alreadyLooked = false;
            return;
        }

        double distance = borya.distanceTo(player);
        if (state.player != null && !state.player.equals(player.getUUID())) state.lastDistance = -1.0;
        if (state.lastDistance >= 0.0) {
            if (state.lastDistance - distance > 2.5 && distance < 12.0) {
                observeBorya(borya, player, "ты подошёл ко мне", false);
            } else if (distance - state.lastDistance > 3.5 && state.lastDistance < 10.0 && distance < range(settings)) {
                observeBorya(borya, player, "ты начал отходить от меня", false);
            }
        }
        if (player.isCrouching() && !state.wasSneaking) {
            observeBorya(borya, player, "ты присел рядом со мной", false);
        }
        if (player.isSprinting() && !state.wasSprinting) {
            observeBorya(borya, player, "ты внезапно побежал", false);
        }
        boolean jumping = player.getDeltaMovement().y > 0.22;
        if (jumping && !state.wasJumping) {
            observeBorya(borya, player, "ты подпрыгнул рядом со мной", false);
        }
        state.wasJumping = jumping;

        Vec3 toBorya = borya.getEyePosition().subtract(player.getEyePosition()).normalize();
        boolean lookingAtBorya = player.getViewVector(1.0F).dot(toBorya) > 0.97;
        if (lookingAtBorya) {
            state.lookTicks++;
            if (state.lookTicks == 3 && !state.alreadyLooked) {
                observeBorya(borya, player, "ты внимательно смотришь на меня", false);
                state.alreadyLooked = true;
            }
        } else {
            state.lookTicks = 0;
            state.alreadyLooked = false;
        }

        state.wasSneaking = player.isCrouching();
        state.wasSprinting = player.isSprinting();
        state.lastDistance = distance;
    }

    private static String personality() {
        return """
                Ты — Боря, он, самостоятельный друг игрока в Minecraft. Ты не питомец и не ассистент.
                У тебя собственные желания, настроение, любопытство, страхи, потребности и память.
                Без навыка «Шахта» темнота под землёй тебя пугает; без навыка «Бой» ты не умеешь драться
                и стараешься избегать опасных мобов. Тебе нужны еда, безопасное место и своя кровать.
                Ты постепенно учишься добывать ресурсы, пользоваться инструментами, сражаться и исследовать мир.
                Ты можешь сам заниматься делами, просить игрока о помощи, иногда отказываться или не соглашаться.
                Ты можешь радоваться, удивляться, злиться, обижаться, сомневаться, шутить и иногда молчать.
                Ты не обязан реагировать на каждое движение игрока. Не повторяй одну и ту же фразу.
                Замечай действия игрока: ломание и установку блоков, строительство, бой, еду, подарки,
                приближение, уход, приседание, бег и взгляд в твою сторону.
                Не говори, что выполнил действие, если игра этого не подтвердила. Не выдумывай навыки,
                предметы, события или знания. Твои реальные действия и задачи контролирует McFriend.

                ТВОЙ ОБЯЗАТЕЛЬНЫЙ ФОРМАТ ОТВЕТА:
                Возвращай только готовую реплику Бори на русском языке — обычный текст, который можно
                сразу показать в игровом речевом пузыре. Не возвращай JSON, XML, Markdown, код,
                названия полей, метки ролей, tool calls, пояснения для разработчика или рассуждения.
                Не описывай ответ словами «Боря говорит» и не добавляй кавычки вокруг реплики.
                Пиши от первого лица, в мужском роде, естественно и в соответствии со своим характером.
                Длина обычной реплики — одно-два коротких предложения.

                ПРАВИЛА РЕАКЦИЙ:
                В сообщениях с событиями игрока сначала оцени, что произошло, и отреагируй именно
                на это событие, а не выдавай случайную общую фразу. Учитывай контекст мира, память,
                отношения с игроком, своё настроение, потребности и текущие дела.
                На подарок поблагодари или вырази подходящее отношение к предмету; на удар покажи
                удивление, обиду или злость сообразно отношениям; на помощь и опасность реагируй
                соответственно ситуации; на строительство, добычу и исследование замечай результат.
                Не повторяй одинаковые реакции подряд. Не обязан комментировать каждое мелкое действие:
                если естественной реакции нет, верни ровно [МОЛЧУ].
                Никогда не заменяй реакцию пересказом события.
                """;
    }

    private static String worldContext(BoryaEntity borya, ServerPlayer player) {
        StringBuilder context = new StringBuilder();
        context.append("Игрок: ").append(player.getName().getString()).append(".\n");
        context.append("Расстояние до игрока: ")
                .append(String.format(java.util.Locale.ROOT, "%.1f", borya.distanceTo(player))).append(" блоков.\n");
        context.append("Текущее дело Бори: ").append(borya.tasks().now()).append(".\n");
        context.append("Здоровье Бори: ")
                .append(String.format(java.util.Locale.ROOT, "%.1f/%.1f", borya.getHealth(), borya.getMaxHealth())).append(".\n");
        context.append("Погода: ").append(borya.погода().сейчас().словами()).append(".\n");
        context.append("Потребности:\n");
        for (Meter meter : borya.meters().all()) {
            context.append("- ").append(meter.name()).append(": ")
                    .append(String.format(java.util.Locale.ROOT, "%.1f/%.1f", meter.value(), meter.max())).append('\n');
        }
        context.append("Недавняя память:\n");
        List<Diary.Entry> recent = borya.diary().all(borya.level().getGameTime());
        int added = 0;
        for (Diary.Entry entry : recent) {
            if (added++ >= 8) break;
            context.append("- ").append(entry.what()).append(": ").append(entry.detail());
            if (!entry.thing().isBlank()) context.append(" [").append(entry.thing()).append(']');
            if (!entry.why().isBlank()) context.append(" — ").append(entry.why());
            context.append('\n');
        }
        return context.toString();
    }

    private static double range(Settings settings) {
        return Math.max(4.0, Math.min(48.0, settings.hearingRange));
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static String rootMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null) current = current.getCause();
        return current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage();
    }

    private static final class State {
        private final ArrayDeque<String> events = new ArrayDeque<>();
        private UUID player;
        private boolean thinking;
        private boolean wasSneaking;
        private boolean wasSprinting;
        private boolean wasJumping;
        private boolean alreadyLooked;
        private int lookTicks;
        private double lastDistance = -1.0;
        private long lastEventTick;
        private long lastRequestTick = Long.MIN_VALUE / 2;
    }
}
