package ru.cuporaft.boryaai.ai;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class PersonalityPromptTest {
    @Test
    void promptKeepsBoryasCoreIdentity() {
        String prompt = PersonalityPrompt.build("Проверочный контекст");
        assertTrue(prompt.contains("Ты — Боря"));
        assertTrue(prompt.contains("Ты не питомец"));
        assertTrue(prompt.contains("собственный характер"));
        assertTrue(prompt.contains("этот чат сам по себе НЕ выполняет игровые действия"));
    }

    @Test
    void promptIncludesCurrentWorldSnapshot() {
        String prompt = PersonalityPrompt.build("Время суток: ночь.");
        assertTrue(prompt.contains("Время суток: ночь."));
    }
}
