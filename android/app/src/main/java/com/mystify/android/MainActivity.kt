package com.mystify.android

import android.app.PictureInPictureParams
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mystify.android.ui.MystifyRoot
import com.mystify.android.ui.state.MystifyViewModel
import com.mystify.android.widget.MystifyWidgetProvider

class MainActivity : ComponentActivity() {
    private val viewModel: MystifyViewModel by viewModels {
        val app = application as MystifyApp
        MystifyViewModel.Factory(applicationContext, app.container)
    }

    private var isInPipMode by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        isInPipMode = isInPictureInPictureMode
        handleIncomingIntent(intent)
        setContent {
            MystifyRoot(
                viewModel = viewModel,
                isInPipMode = isInPipMode,
                onEnterPip = ::enterMiniPlayerPip
            )
        }
        window.decorView.post {
            MystifyWidgetProvider.refresh(applicationContext)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipMode = isInPictureInPictureMode
    }

    private fun enterMiniPlayerPip() {
        val params = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))
            .build()
        runCatching { enterPictureInPictureMode(params) }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val uri = intent?.data ?: return
        when (uri.scheme) {
            BuildConfig.OAUTH_SCHEME -> if (uri.host == "callback") {
                viewModel.handleCallbackUri(uri.toString())
            }
            "spotify" -> viewModel.handleSpotifyUri(uri.toString())
        }
    }
}
