package com.chekofit.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

class GymTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun tap(text: String) {
        if (text.startsWith("Жим ")) {
            ui.waitForIdle()
            ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(text))
        } else if (text == "Архив" || text == "Мои") {
            ui.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        }
        ui.waitUntil(8000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText(text).performClick()
    }

    @Test fun createThenArchiveAndRestore() {
        val name = "Жим " + System.nanoTime()
        tap("Каталог")
        ui.onNodeWithContentDescription("Добавить упражнение").performClick()
        ui.onNodeWithText("Название").performTextInput(name)
        tap("Основная группа мышц")
        tap("Грудь")
        tap("Оборудование")
        tap("Штанга")
        tap("Сохранить")
        tap(name)
        tap("В архив")
        tap("Архив")
        tap(name)
        tap("Восстановить")
        tap("Мои")
        tap(name)
        tap("Закрыть")
    }
}
