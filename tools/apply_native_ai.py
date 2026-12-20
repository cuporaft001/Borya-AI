#!/usr/bin/env python3
"""Apply the native multi-provider Borya AI patch to the upstream McFriend source tree."""
from __future__ import annotations
import json
import shutil
import sys
from pathlib import Path

ROOT = Path(sys.argv[1]).resolve() if len(sys.argv) > 1 else Path(".").resolve()
PATCH = Path(sys.argv[2]).resolve() if len(sys.argv) > 2 else Path("patches").resolve()
COMMON = ROOT / "common/src/main/java/net/donila/friend"


def replace(path: Path, old: str, new: str, label: str) -> None:
    text = path.read_text(encoding="utf-8")
    count = text.count(old)
    if count != 1:
        raise RuntimeError(f"{label}: expected exactly one anchor in {path}, found {count}")
    path.write_text(text.replace(old, new, 1), encoding="utf-8")


def copy_patch(relative: str) -> None:
    source = PATCH / relative
    destination = ROOT / relative
    destination.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(source, destination)


for relative in [
    "common/src/main/java/net/donila/friend/mind/BoryaBrain.java",
    "common/src/main/java/net/donila/friend/mind/Llm.java",
    "common/src/main/java/net/donila/friend/client/BoryaAiSettingsScreen.java",
    "common/src/main/java/net/donila/friend/client/BoryaAiChatScreen.java",
]:
    copy_patch(relative)


fabric_events = ROOT / "loaders/fabric-1.21.1/src/main/java/net/donila/friend/fabric/FabricEvents.java"
replace(
    fabric_events,
    "import net.donila.friend.platform.Events;",
    "import net.donila.friend.platform.Events;\\nimport net.donila.friend.mind.BoryaBrain;",
    "Fabric chat bridge brain import",
)
replace(
    fabric_events,
    "import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;",
    "import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;\\nimport net.fabricmc.fabric.api.message.v1.ServerMessageEvents;",
    "Fabric chat event import",
)
replace(
    fabric_events,
    "public final class FabricEvents implements Events {",
    """public final class FabricEvents implements Events {

    public FabricEvents() {
        ServerMessageEvents.CHAT_MESSAGE.register((message, sender, params) ->
                BoryaBrain.chatMessage(sender, message.signedContent()));
    }""",
    "register normal Minecraft chat listener",
)

settings = COMMON / "mind/Settings.java"
replace(
    settings,
    'public String url = "http://127.0.0.1:11434/v1/chat/completions";\n    public String model = "friend";',
    'public String url = "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions";\n'
    '    public String model = "gemini-3.8-flash";\n'
    '    public String provider = "gemini";\n'
    '    public String apiKey = "";\n'
    '    public boolean aiReactionsEnabled = true;\n'
    '    public int aiReactionCooldownSeconds = 12;',
    "default cloud provider config fields",
)
replace(
    settings,
    '''                if (loaded != null) {
                    McFriend.LOGGER.info("Настройки прочитаны: {}", path);
                    return loaded;
                }''',
    '''                if (loaded != null) {
                    boolean legacyDeepSeek = "deepseek".equals(loaded.provider)
                            || (loaded.url != null && loaded.url.contains("deepseek.com"));
                    boolean legacyDefault = loaded.provider == null
                            && (loaded.url == null
                            || ("http://127.0.0.1:11434/v1/chat/completions".equals(loaded.url)
                            && (loaded.model == null || "friend".equals(loaded.model))));
                    if (legacyDeepSeek) {
                        loaded.url = "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions";
                        loaded.model = "gemini-3.8-flash";
                        loaded.provider = "gemini";
                        loaded.apiKey = "";
                        loaded.save();
                    } else if (legacyDefault) {
                        loaded.url = "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions";
                        if (loaded.model == null || "friend".equals(loaded.model)) loaded.model = "gemini-3.8-flash";
                        loaded.provider = "gemini";
                        loaded.save();
                    } else if (loaded.provider == null) {
                        loaded.provider = "custom";
                        loaded.save();
                    }
                    McFriend.LOGGER.info("Настройки прочитаны: {}", path);
                    return loaded;
                }''',
    "migrate legacy defaults to Gemini",
)
replace(
    settings,
    "    public Llm.Settings forRequest() {",
    "    public boolean requiresApiKey() {\n"
    "        boolean local = \"ollama\".equals(this.provider) || (this.url != null && (this.url.startsWith(\"http://127.0.0.1\") "
    "|| this.url.startsWith(\"http://localhost\")));\n"
    "        return !local && (this.apiKey == null || this.apiKey.isBlank());\n"
    "    }\n\n"
    "    public Llm.Settings forRequest() {",
    "provider key requirement helper",
)
replace(
    settings,
    "return new Llm.Settings(this.url, this.model, this.temperature, this.maxTokens, this.timeoutSeconds);",
    "return new Llm.Settings(this.url, this.model, this.temperature, this.maxTokens, this.timeoutSeconds, this.apiKey);",
    "LLM request settings",
)


borya = COMMON / "entity/BoryaEntity.java"
replace(borya, "import net.donila.friend.mind.Settings;",
        "import net.donila.friend.mind.BoryaBrain;\nimport net.donila.friend.mind.Settings;",
        "BoryaEntity brain import")
replace(borya, "        this.обУсталости.tick(this);",
        "        this.обУсталости.tick(this);\n        BoryaBrain.tick(this);",
        "BoryaEntity native brain tick")
replace(borya, "        this.noteGift(what, who);",
        "        this.noteGift(what, who);\n        BoryaBrain.gift(this, who, what);",
        "BoryaEntity gift reaction")

mcfriend = COMMON / "McFriend.java"
replace(mcfriend, "import net.donila.friend.mind.Settings;",
        "import net.donila.friend.mind.BoryaBrain;\nimport net.donila.friend.mind.Settings;",
        "McFriend brain import")
replace(mcfriend, "        Lines.load();",
        "        Lines.load();\n        BoryaBrain.registerEvents();",
        "register player action observers")

talk = COMMON / "talk/Talk.java"
replace(talk, "import net.donila.friend.meter.Meter;",
        "import net.donila.friend.meter.Meter;\nimport net.donila.friend.mind.BoryaBrain;",
        "Talk brain import")
replace(
    talk,
    '''        if (llm) {
            to.sendSystemMessage(Component.literal("[ЛЛМ ещё не подключена — говорю по-тестовому]").withStyle(ChatFormatting.DARK_GRAY));
        }

        who.bubble().сказать(task, "спокойно", чья);''',
    '''        boolean aiStarted = llm && BoryaBrain.dialogue(who, to, name, task, own);
        if (!aiStarted) {
            who.bubble().сказать(task, "спокойно", чья);
        }''',
    "replace the old LLM placeholder with native Borya dialogue",
)

talk_command = COMMON / "talk/TalkCommand.java"
replace(talk_command, "import com.mojang.brigadier.arguments.LongArgumentType;",
        "import com.mojang.brigadier.arguments.LongArgumentType;\nimport com.mojang.brigadier.arguments.StringArgumentType;",
        "chat command argument import")
replace(talk_command, "import net.donila.friend.entity.BoryaEntity;",
        "import net.donila.friend.entity.BoryaEntity;\nimport net.donila.friend.mind.BoryaBrain;",
        "chat command brain import")
replace(
    talk_command,
    '.then(Commands.literal("talk").executes(TalkCommand::test))',
    '.then(Commands.literal("talk").executes(TalkCommand::test))\n'
    '                        .then(Commands.literal("say").then(Commands.argument("text", StringArgumentType.greedyString()).executes(TalkCommand::say)))',
    "register native Borya chat command",
)
anchor = "    private static int test(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {"
method = """    private static int say(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        BoryaEntity nearest = null;
        double best = NEAR * NEAR;
        for (BoryaEntity one : player.serverLevel().getEntitiesOfClass(BoryaEntity.class, player.getBoundingBox().inflate(NEAR))) {
            double distance = one.distanceToSqr(player);
            if (distance < best) {
                best = distance;
                nearest = one;
            }
        }
        if (nearest == null) {
            player.sendSystemMessage(Component.literal("Боря слишком далеко, он тебя не услышит."));
            return 0;
        }
        return BoryaBrain.chat(nearest, player, StringArgumentType.getString(context, "text")) ? 1 : 0;
    }

"""
text = talk_command.read_text(encoding="utf-8")
if text.count(anchor) != 1:
    raise RuntimeError("add native chat command method: expected exactly one method anchor")
talk_command.write_text(text.replace(anchor, method + anchor, 1), encoding="utf-8")

client = COMMON / "client/McFriendClient.java"
replace(
    client,
    "import net.donila.friend.client.okno.ОкноБориКлиент;",
    "import net.donila.friend.client.BoryaAiChatScreen;\n"
    "import net.donila.friend.client.BoryaAiSettingsScreen;\n"
    "import net.donila.friend.client.okno.ОкноБориКлиент;",
    "native AI screens imports",
)
replace(client, "    private static KeyMapping openMark;",
        "    private static KeyMapping openMark;\n"
        "    private static KeyMapping openAiSettings;\n"
        "    private static KeyMapping openAiChat;",
        "native AI keybind fields")
replace(
    client,
    '        openMark = Platform.get().client().registerKeyBinding(new KeyMapping("key.mcfriend.mark", Type.KEYSYM, 66, "category.mcfriend"));',
    '        openMark = Platform.get().client().registerKeyBinding(new KeyMapping("key.mcfriend.mark", Type.KEYSYM, 66, "category.mcfriend"));\n'
    '        openAiSettings = Platform.get().client().registerKeyBinding(new KeyMapping("key.mcfriend.ai_settings", Type.KEYSYM, 80, "category.mcfriend"));\n'
    '        openAiChat = Platform.get().client().registerKeyBinding(new KeyMapping("key.mcfriend.ai_chat", Type.KEYSYM, 79, "category.mcfriend"));',
    "register native AI keybinds",
)
replace(
    client,
    "                    while (openSkills.consumeClick()) {",
    "                    while (openAiSettings.consumeClick()) {\n"
    "                        if (client.screen == null) client.setScreen(new BoryaAiSettingsScreen(null));\n"
    "                    }\n"
    "                    while (openAiChat.consumeClick()) {\n"
    "                        if (client.screen == null) client.setScreen(new BoryaAiChatScreen());\n"
    "                    }\n\n"
    "                    while (openSkills.consumeClick()) {",
    "open native AI screens",
)

for language, values in {
    "ru_ru": {
        "key.mcfriend.ai_settings": "Настройки ИИ Бори",
        "key.mcfriend.ai_chat": "Написать Боре",
    },
    "en_us": {
        "key.mcfriend.ai_settings": "Borya AI settings",
        "key.mcfriend.ai_chat": "Chat with Borya",
    },
}.items():
    path = ROOT / f"common/src/main/resources/assets/mcfriend/lang/{language}.json"
    data = json.loads(path.read_text(encoding="utf-8"))
    data.update(values)
    path.write_text(json.dumps(data, ensure_ascii=False, indent="\t") + "\n", encoding="utf-8")

brain = PATCH / "common/src/main/java/net/donila/friend/mind/BoryaBrain.java"
brain_text = brain.read_text(encoding="utf-8")
brain_text = brain_text.replace("blank(settings.apiKey)", "settings.requiresApiKey()")
brain.write_text(brain_text, encoding="utf-8")

print("Native multi-provider Borya AI patch applied to original McFriend source.")
