package com.example.mpviptv

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.example.mpviptv.ui.IptvScreen
import com.example.mpviptv.ui.IptvViewModel
import com.example.mpviptv.ui.theme.SuritTvTheme

class MainActivity : ComponentActivity() {

    private val iptvViewModel: IptvViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                iptvViewModel.onAppForegrounded()
            }

            override fun onStop(owner: LifecycleOwner) {
                val inPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode
                if (!inPip) {
                    iptvViewModel.onAppBackgrounded()
                }
            }
        })

        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }

        setContent {
            SuritTvTheme {
                IptvScreen(viewModel = iptvViewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onDestroy() {
        if (isFinishing) {
            iptvViewModel.playerController.destroy()
        }
        super.onDestroy()
    }

    private fun handleIncomingIntent(incoming: Intent?) {
        if (incoming?.action != Intent.ACTION_VIEW) return
        val dataUri = incoming.data ?: return
        when (dataUri.scheme?.lowercase()) {
            "http", "https", "rtmp", "rtsp", "udp" -> {
                iptvViewModel.loadPlaylistFromUrl(dataUri.toString())
            }
            "content", "file" -> {
                iptvViewModel.loadPlaylistFromUri(dataUri)
            }
        }
    }
}
