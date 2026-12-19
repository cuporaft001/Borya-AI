package ru.cuporaft.boryaai.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.cuporaft.boryaai.ai.DeepSeekClient;
import ru.cuporaft.boryaai.config.BoryaAiConfig;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;

/**
 * Hooks McFriend's existing Llm entry point.
 * Its original Mind, Prompt, memory, perception and speech pipeline remain in charge;
 * only the HTTP provider is replaced when the user has configured a DeepSeek key.
 */
@Pseudo
@Mixin(targets = "net.donila.friend.mind.Llm", remap = false)
public abstract class DeepSeekLlmMixin {
    @Inject(
            method = "ask(Lnet/donila/friend/mind/Llm$Settings;Ljava/lang/String;Ljava/lang/String;)Ljava/util/concurrent/CompletableFuture;",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private static void boryaAi$useDeepSeek(
            @Coerce Object originalSettings,
            String originalSystemPrompt,
            String nativeUserMessage,
            CallbackInfoReturnable<CompletableFuture<String>> cir
    ) {
        final BoryaAiConfig config;
        try {
            config = BoryaAiConfig.load();
        } catch (IOException exception) {
            cir.setReturnValue(CompletableFuture.failedFuture(exception));
            return;
        }

        // Without a key, leave McFriend's original provider untouched (for example local Ollama).
        if (!config.interceptNativeMind || !config.hasApiKey()) {
            return;
        }

        cir.setReturnValue(DeepSeekClient.replyToNativeMind(
                config,
                originalSystemPrompt,
                nativeUserMessage
        ));
    }
}
