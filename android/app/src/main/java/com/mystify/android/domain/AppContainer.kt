package com.mystify.android.domain

import com.mystify.android.domain.repository.AuthRepository
import com.mystify.android.domain.repository.CatalogRepository
import com.mystify.android.domain.repository.LibraryRepository
import com.mystify.android.domain.repository.LocalAudioRepository
import com.mystify.android.domain.repository.LyricsRepository
import com.mystify.android.domain.repository.PlaybackRepository
import com.mystify.android.domain.repository.SettingsRepository

interface AppContainer {
    val authRepository: AuthRepository
    val catalogRepository: CatalogRepository
    val libraryRepository: LibraryRepository
    val playbackRepository: PlaybackRepository
    val lyricsRepository: LyricsRepository
    val localAudioRepository: LocalAudioRepository
    val settingsRepository: SettingsRepository
}
