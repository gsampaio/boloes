package com.gsampaio.bolao

import android.media.AudioManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import com.gsampaio.bolao.model.PoolBook
import com.gsampaio.bolao.ui.LocalArt
import com.gsampaio.bolao.ui.PaperArt
import com.gsampaio.bolao.ui.Stage
import com.gsampaio.bolao.ui.theme.BolaoTheme
import com.gsampaio.bolao.ui.theme.LocalInk
import com.gsampaio.bolao.ui.theme.LocalType

class MainActivity : ComponentActivity() {
    private val book by viewModels<PoolBook>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        volumeControlStream = AudioManager.STREAM_MUSIC
        val demo = BuildConfig.DEBUG && intent.getBooleanExtra("demo", false)
        fun load() = book.load(noBackupFilesDir, demo)
        load()
        setContent {
            BolaoTheme {
                val ink = LocalInk.current
                val type = LocalType.current
                val view = LocalView.current
                val feedback = remember(view) { Feedback(view) }
                DisposableEffect(feedback) { onDispose { feedback.release() } }
                CompositionLocalProvider(
                    LocalFeedback provides feedback,
                    LocalArt provides remember(ink, type) { PaperArt(ink, type) },
                    LocalContentColor provides ink.text,
                ) {
                    Box(Modifier.fillMaxSize().background(ink.desk), contentAlignment = Alignment.Center) {
                        val contents = book.contents
                        if (contents != null) Stage(book, contents)
                        book.error?.let { message ->
                            AlertDialog(
                                onDismissRequest = { if (contents != null) book.acknowledge() },
                                title = { Text("Bolões") },
                                text = { Text(message) },
                                confirmButton = {
                                    TextButton(onClick = { if (contents == null) load() else book.acknowledge() }) {
                                        Text(if (contents == null) "Tentar novamente" else "OK")
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
