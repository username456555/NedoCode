package com.ras4ek.ras4code.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.lifecycle.lifecycleScope
import com.ras4ek.ras4code.Brain
import com.ras4ek.ras4code.Ras4App
import com.ras4ek.ras4code.engine.EngineService
import com.ras4ek.ras4code.update.UpdateScheduler
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar

/** The single screen of NedoCode: one activity, Compose screens, live wallpapers behind them. */
class MainActivity : ComponentActivity() {
    private val brain: Brain get() = (application as Ras4App).brain

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            val ask = getSharedPreferences("nedocode", MODE_PRIVATE)
            if (!ask.getBoolean("notif_asked", false)) {
                ask.edit().putBoolean("notif_asked", true).apply()
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
            }
        }
        DisplayRefresh.apply(this, brain.prefs.highRefresh)
        if (savedInstanceState == null) {
            handleShare(intent)
            handleInstall(intent)
        }
        setContent {
            val prefs = brain.prefs
            val highRefresh = prefs.highRefresh
            LaunchedEffect(highRefresh) { DisplayRefresh.apply(this@MainActivity, highRefresh) }
            val hourState = produceState(
                initialValue = Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
                prefs.autoTheme,
            ) {
                if (prefs.autoTheme) {
                    while (true) {
                        delay(30_000)
                        value = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                    }
                }
            }
            val shown = if (prefs.autoTheme) {
                prefs.copy(theme = if (hourState.value in 7..18) "light" else "dark")
            } else {
                prefs
            }
            val view = LocalView.current
            val keepOn = prefs.keepAwake && brain.busy.values.any { it }
            DisposableEffect(keepOn) {
                view.keepScreenOn = keepOn
                onDispose { view.keepScreenOn = false }
            }
            val baseDensity = LocalDensity.current
            val scaledDensity = Density(
                baseDensity.density,
                baseDensity.fontScale * prefs.fontScale.coerceIn(0.8f, 1.4f),
            )
            CompositionLocalProvider(LocalDensity provides scaledDensity) {
                Ras4Theme(shown) {
                    val customWall = customWallpaper(shown)
                    val liveBackdrop = activeBackdrop(shown)
                    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
                    Box(Modifier.fillMaxSize()) {
                        when {
                            customWall != null -> WallpaperBackdrop(customWall, shown.wallpaperEffect, dark)
                            liveBackdrop != null -> Backdrop(liveBackdrop, dark)
                        }
                        Surface(
                            Modifier.fillMaxSize(),
                            color = if (liveBackdrop != null) Color.Transparent else MaterialTheme.colorScheme.surface,
                        ) { AppRoot(brain) }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        EngineService.setAppVisible(this, true)
    }

    override fun onStop() {
        super.onStop()
        EngineService.setAppVisible(this, false)
    }

    override fun onResume() {
        super.onResume()
        DisplayRefresh.apply(this, brain.prefs.highRefresh)
        brain.checkFiles()
        brain.refreshRuntime()
        brain.autoCheckUpdate()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
        handleInstall(intent)
    }

    /** Called when the ready-update notification opens the app. */
    private fun handleInstall(intent: Intent?) {
        val path = intent?.getStringExtra(UpdateScheduler.EXTRA_INSTALL_APK) ?: return
        intent.removeExtra(UpdateScheduler.EXTRA_INSTALL_APK)
        brain.installUpdate(path)
    }

    /** Text or files shared from another app land in a fresh chat's composer. */
    private fun handleShare(intent: Intent?) {
        val action = intent?.action
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) return
        val text = intent?.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        val uris = mutableListOf<Uri>()
        if (action == Intent.ACTION_SEND_MULTIPLE) {
            val list = if (Build.VERSION.SDK_INT >= 33) {
                intent?.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent?.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
            }
            list?.let { uris.addAll(it) }
        } else {
            val uri = if (Build.VERSION.SDK_INT >= 33) {
                intent?.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent?.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            }
            uri?.let { uris.add(it) }
        }
        if (text.isEmpty() && uris.isEmpty()) return
        lifecycleScope.launch {
            val files = mutableListOf<String>()
            for (uri in uris) {
                val mime = runCatching { contentResolver.getType(uri) }.getOrNull().orEmpty()
                val saved = if (mime.startsWith("image/")) {
                    brain.importPicture(uri) ?: brain.importFile(uri)
                } else {
                    brain.importFile(uri)
                }
                if (saved != null) files += saved
            }
            brain.openSession(null)
            brain.screens.clear()
            brain.shared = text to files
        }
    }
}

@Composable
private fun AppRoot(brain: Brain) {
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val top = brain.screens.lastOrNull()
    BackHandler(top != null) { brain.screens.removeAt(brain.screens.lastIndex) }
    BackHandler(top == null && drawer.isOpen) { scope.launch { drawer.close() } }

    Box(Modifier.fillMaxSize()) {
        AnimatedContent(top, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "screen") { screen ->
            val back: () -> Unit = { if (brain.screens.isNotEmpty()) brain.screens.removeAt(brain.screens.lastIndex) }
            when {
                screen == null -> ModalNavigationDrawer(
                    drawerState = drawer,
                    drawerContent = { Drawer(brain) { scope.launch { drawer.close() } } },
                ) {
                    ChatScreen(brain, openDrawer = { scope.launch { drawer.open() } })
                }
                screen == "providers" -> ProvidersScreen(brain, back)
                screen.startsWith("provider:") -> ProviderScreen(brain, screen.removePrefix("provider:"), back)
                screen == "config" -> ConfigScreen(brain, back)
                screen == "settings" -> SettingsScreen(brain, back)
                screen == "limits" -> LimitsScreen(brain, back)
                screen == "tools" -> ToolsScreen(brain, back)
                screen == "linux" -> LinuxScreen(brain, back)
                screen == "account" -> AccountScreen(brain, back)
                screen == "local" -> LocalScreen(brain, back)
                screen == "custom" -> CustomProviderScreen(brain, back)
            }
        }
        UpdateDialog(brain)
    }
}
