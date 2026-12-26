package org.akanework.gramophone.ui

import android.content.SharedPreferences
import android.os.Build
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.lifecycleScope
import androidx.preference.PreferenceManager
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.SharingStarted.Companion.WhileSubscribed
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.stateIn
import org.akanework.gramophone.logic.enableEdgeToEdgeProperly
import org.akanework.gramophone.logic.getBooleanStrict

abstract class BaseComposeActivity : AppCompatActivity() {
    private lateinit var prefs: SharedPreferences
    val pureDarkFlow by lazy {
        callbackFlow {
            val cb = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == "pureDark") {
                    trySendBlocking(prefs.getBooleanStrict("pureDark", false))
                }
            }
            prefs.registerOnSharedPreferenceChangeListener(cb)
            awaitClose {
                prefs.unregisterOnSharedPreferenceChangeListener(cb)
            }
        }.stateIn(
            lifecycleScope, WhileSubscribed(),
            prefs.getBooleanStrict("pureDark", false)
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = PreferenceManager.getDefaultSharedPreferences(applicationContext)
        super.onCreate(savedInstanceState)
        enableEdgeToEdgeProperly()
    }
}

@Composable
fun BaseComposeActivity.GramophoneTheme(
    useDarkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val pureDark by pureDarkFlow.collectAsState()
    GramophoneTheme(useDarkTheme, pureDark, content)
}

@Composable
fun GramophoneTheme(
    useDarkTheme: Boolean = isSystemInDarkTheme(),
    pureDark: Boolean,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = (if (useDarkTheme) {
            darkColorScheme(
                primary = Color(0xFFF26D65),
                onPrimary = Color(0xFF4D100C),
                primaryContainer = Color(0xFF3E1C1A),
                onPrimaryContainer = Color(0xFFFFDAD6),
                secondary = Color(0xFFBFC4CE),
                onSecondary = Color(0xFF23262C),
                secondaryContainer = Color(0xFF22252C),
                onSecondaryContainer = Color(0xFFE4E6EB),
                background = Color(0xFF0E1013),
                onBackground = Color(0xFFEDEDEF),
                surface = Color(0xFF0E1013),
                onSurface = Color(0xFFEDEDEF),
                surfaceVariant = Color(0xFF22262D),
                onSurfaceVariant = Color(0xFF9BA1AD),
                outlineVariant = Color(0xFF252930),
                surfaceContainerLowest = Color(0xFF08090B),
                surfaceContainerLow = Color(0xFF15181D),
                surfaceContainer = Color(0xFF1A1D23),
                surfaceContainerHigh = Color(0xFF22262E),
                surfaceContainerHighest = Color(0xFF2B3039),
            ).let {
                if (pureDark) {
                    it.copy(
                        background = Color.Black,
                        surface = Color.Black,
                        surfaceVariant = Color.Black,
                        surfaceContainerLowest = Color.Black,
                        surfaceContainerLow = Color.Black,
                        surfaceContainer = Color.Black,
                        surfaceContainerHigh = Color.Black,
                        surfaceContainerHighest = Color.Black,
                    )
                } else it
            }
        } else {
            lightColorScheme(
                primary = Color(0xFFD9433B),
                onPrimary = Color.White,
                primaryContainer = Color(0xFFFDECEB),
                onPrimaryContainer = Color(0xFF410E0B),
                secondary = Color(0xFF5A5D65),
                onSecondary = Color.White,
                secondaryContainer = Color(0xFFF2F3F5),
                onSecondaryContainer = Color(0xFF181A1F),
                background = Color.White,
                onBackground = Color(0xFF15171A),
                surface = Color.White,
                onSurface = Color(0xFF15171A),
                surfaceVariant = Color(0xFFECEEF1),
                onSurfaceVariant = Color(0xFF787D86),
                outlineVariant = Color(0xFFE8EAEE),
                surfaceContainerLowest = Color.White,
                surfaceContainerLow = Color(0xFFF7F8F9),
                surfaceContainer = Color(0xFFF3F4F6),
                surfaceContainerHigh = Color(0xFFECEEF1),
                surfaceContainerHighest = Color(0xFFE5E7EB),
            )
        }), content = {
            CompositionLocalProvider(
                LocalContentColor provides contentColorFor(MaterialTheme.colorScheme.surface),
            ) {
                content()
            }
        }
    )
}
