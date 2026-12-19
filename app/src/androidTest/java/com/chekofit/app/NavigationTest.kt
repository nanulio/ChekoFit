package com.chekofit.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

class NavigationTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun visible(label: String) {
        ui.waitUntil(10000) { ui.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText(label).assertIsDisplayed()
    }

    @Test fun visitSectionsAndChangeTheme() {
        visible("Мой дневник")
        for ((tab, title) in listOf(
            "Зал" to "Мои тренировки",
            "Каталог" to "Каталог упражнений",
            "Прогресс" to "Мои результаты",
            "Профиль" to "Мои настройки"
        )) {
            ui.onNodeWithText(tab).performClick()
            visible(title)
        }
        for (mode in listOf("Светлая","Системная","Тёмная")) {
            ui.onNodeWithText(mode).performScrollTo().performClick()
            ui.waitUntil(5000) {
                ui.onAllNodes(hasText(mode) and isSelected()).fetchSemanticsNodes().isNotEmpty()
            }
        }
        ui.onNodeWithText("Главная").performClick()
        visible("Мой дневник")
    }
}
