package ru.cuporaft.boryaai.ai;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class PersonalityPromptTest {
    @Test
    void promptKeepsBoryasCoreIdentity() {
        String prompt = PersonalityPrompt.build("Проверочный контекст");
        assertTrue(prompt.contains("Ты — Боря"));
        assertTrue(prompt.contains("НЕ ассистент"));
        assertTrue(prompt.contains("свои мысли, желания, привычки и настроение"));
        assertTrue(prompt.contains("Не выдумывай знания"));
    }

    @Test
    void promptIncludesCurrentWorldSnapshot() {
        String prompt = PersonalityPrompt.build("Время суток: ночь.");
        assertTrue(prompt.contains("Время суток: ночь."));
    }
}
