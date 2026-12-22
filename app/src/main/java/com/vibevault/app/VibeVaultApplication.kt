package com.vibevault.app

import android.app.Application
import android.content.Context
import com.vibevault.app.core.data.OnlineMusicRepository
import com.vibevault.app.core.data.local.VibeVaultDatabase
import com.vibevault.app.core.network.AudiusApiClient
import com.vibevault.app.core.network.YouTubeDataApiClient
import com.vibevault.app.core.playback.AudioDspController
import com.vibevault.app.core.playback.PlaybackController
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class AppContainer(context: Context) {
    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    val database: VibeVaultDatabase = VibeVaultDatabase.build(context)
    val youtubeClient = YouTubeDataApiClient(httpClient)
    val audiusClient = AudiusApiClient(httpClient)
    val repository = OnlineMusicRepository(database.dao(), youtubeClient, audiusClient)
    val dspController = AudioDspController()
    val playbackController = PlaybackController(context.applicationContext, repository)
}

class VibeVaultApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
