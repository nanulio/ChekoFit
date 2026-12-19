package com.chekofit.app.domain

import kotlinx.coroutines.flow.Flow

interface ThemeRepository {
    val theme: Flow<String>
    suspend fun setTheme(value: String)
}
