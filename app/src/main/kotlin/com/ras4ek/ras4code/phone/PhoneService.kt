package com.ras4ek.ras4code.phone

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.graphics.Bitmap
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.BatteryManager
import android.provider.AlarmClock
import android.speech.tts.TextToSpeech
import android.view.KeyEvent
import java.util.Locale
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Display
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.text.TextUtils
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.ras4ek.ras4code.R
import com.ras4ek.ras4code.data.Prefs
import com.ras4ek.ras4code.tr
import java.io.File
import java.util.Calendar
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Accessibility service behind the phone_* tools. It reads the view tree, performs taps
 * and swipes, writes into focused fields, takes screenshots, opens apps and installs APKs.
 * While the person's permission is active a small mint "take back" pill floats on screen.
 */
class PhoneService : AccessibilityService() {
    private val uiHandler = Handler(Looper.getMainLooper())
    private var pill: TextView? = null
    private var hud: LinearLayout? = null
    private var hudTitle: TextView? = null
    private var hudReasonLabel: TextView? = null
    private var hudReasoning: TextView? = null
    private var hudMessage: TextView? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        refreshPill()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (instance === this) instance = null
        if (torchOn) runCatching { torch(false) }
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        tts = null
        ttsReady = false
        removePill()
        super.onDestroy()
    }

    // ---- floating HUD: take-back pill + agent thoughts/message -------------

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun systemBarHeight(name: String, fallbackDp: Int): Int {
        val id = resources.getIdentifier(name, "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else dp(fallbackDp)
    }

    private fun refreshPill() {
        if (WantedIndicator && PhoneControl.active()) {
            addPill()
            addHud()
            updateHud()
        } else {
            removePill()
        }
    }

    private fun addPill() {
        if (pill != null) return
        val view = TextView(this).apply {
            text = tr("Забрать управление", "Take control back")
            contentDescription = tr("Нажмите, чтобы забрать управление у агента", "Take control back from the agent — tap to take it back")
            setTextColor(Color.parseColor("#00201C"))
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(Color.parseColor("#5EEAD4"))
            }
            elevation = dp(4).toFloat()
            setOnClickListener { PhoneControl.revoke() }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0
            y = systemBarHeight("status_bar_height", 28) + dp(6)
        }
        runCatching {
            val manager = getSystemService(WindowManager::class.java)
            manager.addView(view, params)
            pill = view
        }
    }

    private fun addHud() {
        if (hud != null) return
        val prefs = runCatching { Prefs.load(this) }.getOrNull()
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val lightTheme = when {
            prefs?.autoTheme == true -> hour in 7..18
            else -> prefs?.theme != "dark"
        }
        val ink = if (lightTheme) Color.argb(217, 21, 29, 27) else Color.argb(217, 232, 236, 235)
        val dim = if (lightTheme) Color.argb(166, 75, 90, 86) else Color.argb(166, 183, 196, 192)
        val mint = if (lightTheme) Color.argb(204, 15, 118, 110) else Color.argb(204, 94, 234, 212)
        val titleView = TextView(this).apply {
            textSize = 10f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(mint)
        }
        val reasonLabelView = TextView(this).apply {
            textSize = 10f
            setTextColor(dim)
            setPadding(0, dp(4), 0, 0)
        }
        val reasonView = TextView(this).apply {
            textSize = 11f
            setTextColor(dim)
            setLineSpacing(0f, 1.08f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val messageView = TextView(this).apply {
            textSize = 12f
            setTextColor(ink)
            setLineSpacing(0f, 1.1f)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(3), 0, 0)
        }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(11), dp(7), dp(11), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                if (lightTheme) {
                    setColor(Color.argb(188, 250, 252, 251))
                    setStroke(dp(1), Color.argb(64, 15, 118, 110))
                } else {
                    setColor(Color.argb(172, 24, 30, 28))
                    setStroke(dp(1), Color.argb(58, 94, 234, 212))
                }
            }
            elevation = dp(3).toFloat()
            addView(titleView)
            addView(reasonLabelView)
            addView(reasonView)
            addView(messageView)
        }
        val params = WindowManager.LayoutParams(
            (resources.displayMetrics.widthPixels * 0.78f).toInt().coerceAtLeast(dp(200)),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            x = 0
            y = systemBarHeight("navigation_bar_height", 20) + dp(6)
        }
        runCatching {
            getSystemService(WindowManager::class.java).addView(panel, params)
            hud = panel
            hudTitle = titleView
            hudReasonLabel = reasonLabelView
            hudReasoning = reasonView
            hudMessage = messageView
            updateHud()
        }
    }

    private fun updateHud() {
        val title = hudTitle ?: return
        val reasoning = PhoneHud.reasoning.trim()
        val message = PhoneHud.message.trim()
        val live = PhoneHud.live
        title.text = if (live) tr("NedoCode · агент работает…", "NedoCode · agent working…")
            else tr("NedoCode · агент", "NedoCode · agent")
        if (reasoning.isNotEmpty()) {
            hudReasonLabel?.visibility = View.VISIBLE
            hudReasoning?.visibility = View.VISIBLE
            val sec = PhoneHud.reasoningMs / 1000.0
            val secText = if (sec >= 10.0) String.format(Locale.US, "%.0f", sec) else String.format(Locale.US, "%.1f", sec)
            hudReasonLabel?.text = when {
                live -> tr("💭 Думает…", "💭 Thinking…")
                PhoneHud.reasoningMs > 0 -> tr("💭 Думал $secText с", "💭 Thought for $secText s")
                else -> tr("💭 Размышления", "💭 Thoughts")
            }
            hudReasoning?.text = reasoning
        } else {
            hudReasonLabel?.visibility = View.GONE
            hudReasoning?.visibility = View.GONE
        }
        if (message.isNotEmpty()) {
            hudMessage?.visibility = View.VISIBLE
            hudMessage?.text = message
        } else if (reasoning.isEmpty()) {
            hudMessage?.visibility = View.VISIBLE
            hudMessage?.text = if (live) tr("Думает…", "Thinking…") else tr("Управляет телефоном", "Controlling the phone")
        } else {
            hudMessage?.visibility = View.GONE
        }
    }

    private fun removePill() {
        val manager = getSystemService(WindowManager::class.java)
        pill?.let { view ->
            pill = null
            runCatching { manager.removeViewImmediate(view) }
        }
        hud?.let { view ->
            hud = null
            runCatching { manager.removeViewImmediate(view) }
        }
        hudTitle = null
        hudReasonLabel = null
        hudReasoning = null
        hudMessage = null
    }

    // ---- main-thread bridge -------------------------------------------------

    private fun <T> onMain(timeoutMs: Long = 5000, fallback: T, work: () -> T): T {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return try {
                work()
            } catch (_: Throwable) {
                fallback
            }
        }
        val box = AtomicReference<T>(fallback)
        val done = CountDownLatch(1)
        uiHandler.post {
            try {
                box.set(work())
            } catch (_: Throwable) {
                // keep the fallback value
            } finally {
                done.countDown()
            }
        }
        done.await(timeoutMs, TimeUnit.MILLISECONDS)
        return box.get()
    }

    // ---- screen -------------------------------------------------------------

    fun screenSize(): Point {
        val size = Point()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val bounds = getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
                size.set(bounds.width(), bounds.height())
            }
        }
        if (size.x <= 0 || size.y <= 0) {
            val dm = resources.displayMetrics
            size.set(dm.widthPixels, dm.heightPixels)
        }
        return size
    }

    fun uiTree(): String = onMain(6000, "Screen is not available.") {
        val root = rootInActiveWindow ?: return@onMain "No active window."
        val screen = screenSize()
        val text = StringBuilder()
        text.append("Screen: ${screen.x}x${screen.y} (tap/swipe coordinates are these pixels)\n")
        val counter = intArrayOf(0)
        appendNode(root, 0, text, counter)
        if (counter[0] >= NODE_LIMIT) text.append("… cut at $NODE_LIMIT nodes\n")
        text.toString()
    }

    private fun appendNode(node: AccessibilityNodeInfo, depth: Int, out: StringBuilder, counter: IntArray) {
        if (counter[0] >= NODE_LIMIT || depth > 40) return
        if (!node.isVisibleToUser) return
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        if (bounds.width() <= 0 || bounds.height() <= 0) return
        counter[0]++
        if (depth > 0) out.append("  ".repeat(depth.coerceAtMost(12)))
        val simple = node.className?.toString()?.substringAfterLast('.') ?: "View"
        out.append(simple)
        node.viewIdResourceName?.substringAfterLast('/')?.takeIf { it.isNotEmpty() }?.let { out.append(" #").append(it) }
        val spoken = if (node.isPassword) "•••" else clean(node.text)
        if (spoken.isNotEmpty()) out.append(" \"").append(spoken).append('"')
        val about = clean(node.contentDescription)
        if (about.isNotEmpty()) out.append(" about=\"").append(about).append('"')
        out.append(" [").append(bounds.left).append(',').append(bounds.top).append("][")
            .append(bounds.right).append(',').append(bounds.bottom).append(']')
        val marks = ArrayList<String>(6)
        if (node.isClickable) marks += "click"
        if (node.isLongClickable) marks += "hold"
        if (node.isEditable) marks += "edit"
        if (node.isFocusable) marks += "focus"
        if (node.isFocused) marks += "focused"
        if (node.isScrollable) marks += "scroll"
        if (node.isCheckable) marks += if (node.isChecked) "checked" else "unchecked"
        if (node.isSelected) marks += "selected"
        if (!node.isEnabled) marks += "disabled"
        if (marks.isNotEmpty()) out.append(' ').append(marks.joinToString(" "))
        out.append('\n')
        for (index in 0 until node.childCount) {
            val child = node.getChild(index) ?: continue
            appendNode(child, depth + 1, out, counter)
            if (counter[0] >= NODE_LIMIT) break
        }
    }

    private fun clean(raw: CharSequence?): String =
        raw?.toString()?.trim()?.replace(WHITESPACE, " ")?.take(140).orEmpty()

    // ---- gestures -----------------------------------------------------------

    private fun dispatch(gesture: GestureDescription, timeoutMs: Long): Boolean {
        val accepted = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val success = AtomicBoolean(false)
        uiHandler.post {
            try {
                val sent = dispatchGesture(gesture, object : GestureResultCallback() {
                    override fun onCompleted(description: GestureDescription?) {
                        success.set(true)
                        finished.countDown()
                    }

                    override fun onCancelled(description: GestureDescription?) {
                        finished.countDown()
                    }
                }, uiHandler)
                if (!sent) finished.countDown()
            } catch (_: Throwable) {
                finished.countDown()
            } finally {
                accepted.countDown()
            }
        }
        accepted.await(1500, TimeUnit.MILLISECONDS)
        return finished.await(timeoutMs, TimeUnit.MILLISECONDS) && success.get()
    }

    fun tap(x: Int, y: Int, hold: Boolean = false): Boolean {
        val bounds = screenSize()
        val sx = x.coerceIn(0, (bounds.x - 1).coerceAtLeast(0)).toFloat()
        val sy = y.coerceIn(0, (bounds.y - 1).coerceAtLeast(0)).toFloat()
        val duration = if (hold) 650L else 60L
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(Path().apply { moveTo(sx, sy) }, 0, duration))
            .build()
        return dispatch(gesture, duration + 4000)
    }

    fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, ms: Int): Boolean {
        val bounds = screenSize()
        val maxX = (bounds.x - 1).coerceAtLeast(0)
        val maxY = (bounds.y - 1).coerceAtLeast(0)
        val path = Path().apply {
            moveTo(x1.coerceIn(0, maxX).toFloat(), y1.coerceIn(0, maxY).toFloat())
            lineTo(x2.coerceIn(0, maxX).toFloat(), y2.coerceIn(0, maxY).toFloat())
        }
        val duration = ms.coerceIn(50, 3000).toLong()
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, duration))
            .build()
        return dispatch(gesture, duration + 4000)
    }

    fun hasText(query: String): Boolean = onMain(4000, false) {
        val root = rootInActiveWindow ?: return@onMain false
        searchText(root, query.trim()) != null
    }

    private class Target(val label: String, val x: Int, val y: Int, val clicked: Boolean)

    fun tapText(query: String): String {
        val needle = query.trim()
        val hit = onMain<Target?>(6000, null) {
            val root = rootInActiveWindow ?: return@onMain null
            val node = searchText(root, needle) ?: return@onMain null
            var clickable: AccessibilityNodeInfo? = node
            while (clickable != null && !clickable.isClickable) clickable = clickable.parent
            val chosen = clickable ?: node
            val rect = Rect()
            chosen.getBoundsInScreen(rect)
            val label = clean(node.text).ifEmpty { clean(node.contentDescription).ifEmpty { needle } }.take(80)
            val acted = chosen.isClickable && runCatching {
                chosen.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }.getOrDefault(false)
            Target(label, rect.centerX(), rect.centerY(), acted)
        } ?: return "Nothing on the screen has \"$query\" in its text or description."
        if (hit.clicked) return "Tapped \"${hit.label}\"."
        return if (tap(hit.x, hit.y)) {
            "Tapped \"${hit.label}\" at ${hit.x},${hit.y}."
        } else {
            "The tap didn't go through."
        }
    }

    private fun searchText(node: AccessibilityNodeInfo, query: String): AccessibilityNodeInfo? {
        if (query.isEmpty() || !node.isVisibleToUser) return null
        val text = node.text?.toString().orEmpty()
        val about = node.contentDescription?.toString().orEmpty()
        if (text.contains(query, ignoreCase = true) || about.contains(query, ignoreCase = true)) return node
        for (index in 0 until node.childCount) {
            val child = node.getChild(index) ?: continue
            searchText(child, query)?.let { return it }
        }
        return null
    }

    fun writeText(text: String, append: Boolean): String =
        onMain(5000, "No text field has focus. Tap one first.") {
            val root = rootInActiveWindow ?: return@onMain "No text field has focus. Tap one first."
            val field = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: firstFocusedEditable(root)
                ?: return@onMain "No text field has focus. Tap one first."
            if (!field.isEditable) return@onMain "No text field has focus. Tap one first."
            val previous = if (append) field.text?.toString().orEmpty() else ""
            val arguments = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, previous + text)
            }
            if (field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)) "Written."
            else "Couldn't write into the focused field."
        }

    private fun firstFocusedEditable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isFocused && node.isEditable) return node
        for (index in 0 until node.childCount) {
            val child = node.getChild(index) ?: continue
            firstFocusedEditable(child)?.let { return it }
        }
        return null
    }

    fun key(name: String): String {
        val action = when (name.trim().lowercase()) {
            "back" -> GLOBAL_ACTION_BACK
            "home" -> GLOBAL_ACTION_HOME
            "recents" -> GLOBAL_ACTION_RECENTS
            "notifications" -> GLOBAL_ACTION_NOTIFICATIONS
            "quick_settings" -> GLOBAL_ACTION_QUICK_SETTINGS
            else -> return "Unknown key \"$name\". Use back, home, recents, notifications or quick_settings."
        }
        val worked = onMain(4000, false) { performGlobalAction(action) }
        return if (worked) "Pressed $name." else "Android didn't do $name."
    }

    // ---- battery, torch, sound, clipboard ------------------------------------

    fun battery(): String {
        val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return "Battery status is not available."
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val percent = if (level >= 0 && scale > 0) level * 100 / scale else -1
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val temp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            .takeIf { it != Int.MIN_VALUE }?.let { "${it / 10.0}°C" }
        return buildString {
            append("Battery: ${if (percent >= 0) "$percent%" else "unknown"} (${if (charging) "charging" else "not charging"})")
            if (temp != null) append(", $temp")
        }
    }

    private var torchId: String? = null
    private var torchOn = false

    fun torch(on: Boolean): String {
        val manager = getSystemService(CameraManager::class.java) ?: return "No camera service."
        val id = torchId ?: manager.cameraIdList.firstOrNull { cam ->
            runCatching {
                manager.getCameraCharacteristics(cam).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }.getOrDefault(false)
        }?.also { torchId = it } ?: return "This phone has no flash."
        return try {
            manager.setTorchMode(id, on)
            torchOn = on
            if (on) "Torch is on." else "Torch is off."
        } catch (e: Throwable) {
            "Couldn't switch the torch: ${e.message ?: e.toString()}"
        }
    }

    fun volume(percent: Int?): String {
        val manager = getSystemService(AudioManager::class.java) ?: return "No audio service."
        val max = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (percent != null) {
            val min = if (Build.VERSION.SDK_INT >= 28) manager.getStreamMinVolume(AudioManager.STREAM_MUSIC) else 0
            val level = (percent.coerceIn(0, 100) * max / 100).coerceIn(min, max)
            runCatching { manager.setStreamVolume(AudioManager.STREAM_MUSIC, level, AudioManager.FLAG_SHOW_UI) }
                .onFailure { return "Couldn't change the volume: ${it.message ?: it.toString()}" }
        }
        val now = manager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val pct = if (max > 0) now * 100 / max else 0
        return "Media volume: $pct% ($now/$max)."
    }

    fun clipboard(action: String, text: String): String {
        val manager = getSystemService(ClipboardManager::class.java) ?: return "No clipboard service."
        return when (action.trim().lowercase()) {
            "get" -> {
                val clip = manager.primaryClip
                if (clip == null || clip.itemCount == 0) return "Clipboard is empty."
                val value = runCatching { clip.getItemAt(0).coerceToText(this)?.toString().orEmpty() }.getOrDefault("")
                if (value.isEmpty()) "Clipboard has no text." else value.take(4000)
            }
            "set" -> {
                if (text.isEmpty()) return "No text to copy."
                val saved = runCatching { manager.setPrimaryClip(ClipData.newPlainText("NedoCode", text)) }
                saved.fold(
                    onSuccess = { "Copied to clipboard." },
                    onFailure = { "Couldn't write to the clipboard: ${it.message ?: it.toString()}" },
                )
            }
            else -> "Unknown action \"$action\". Use get or set."
        }
    }

    // ---- media, timers, sharing, speech, notification access ----------------

    fun media(action: String): String {
        val manager = getSystemService(AudioManager::class.java) ?: return "No audio service."
        val key = when (action.trim().lowercase(Locale.US)) {
            "play_pause", "play-pause", "toggle" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "next", "skip_next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "prev", "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
            else -> return "Unknown media action \"$action\". Use play_pause, play, pause, next, previous or stop."
        }
        return runCatching {
            manager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
            manager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
            "Media: $action sent."
        }.getOrElse { "Couldn't control media: ${it.message ?: it}" }
    }

    fun alarmTimer(action: String, seconds: Int, hour: Int, minute: Int, label: String): String {
        val kind = action.trim().lowercase(Locale.US)
        val intent = when (kind) {
            "timer" -> {
                if (seconds <= 0) return "Seconds must be greater than zero for a timer."
                Intent(AlarmClock.ACTION_SET_TIMER)
                    .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
                    .putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "NedoCode" })
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            }
            "alarm" -> {
                if (hour !in 0..23 || minute !in 0..59) return "Set hour 0-23 and minute 0-59 for an alarm."
                Intent(AlarmClock.ACTION_SET_ALARM)
                    .putExtra(AlarmClock.EXTRA_HOUR, hour)
                    .putExtra(AlarmClock.EXTRA_MINUTES, minute)
                    .putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "NedoCode" })
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            }
            "show" -> Intent(AlarmClock.ACTION_SHOW_ALARMS)
            else -> return "Unknown action \"$action\". Use timer, alarm or show."
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            startActivity(intent)
            when (kind) {
                "timer" -> "Timer set for $seconds s."
                "alarm" -> "Alarm set for ${String.format(Locale.US, "%02d:%02d", hour, minute)}."
                else -> "Opened alarms."
            }
        }.getOrElse { "Couldn't set it: ${it.message ?: it}" }
    }

    fun shareText(text: String): String {
        if (text.isBlank()) return "No text to share."
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        return runCatching {
            startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "Opened the share sheet."
        }.getOrElse { "Couldn't open sharing: ${it.message ?: it}" }
    }

    @Volatile
    private var tts: TextToSpeech? = null
    @Volatile
    private var ttsReady = false

    fun speak(text: String, stop: Boolean): String {
        if (stop) {
            runCatching { tts?.stop() }
            return "Stopped speaking."
        }
        if (text.isBlank()) return "No text to say."
        var engine = tts
        if (engine == null) {
            val latch = CountDownLatch(1)
            val created = TextToSpeech(applicationContext) { status ->
                ttsReady = status == TextToSpeech.SUCCESS
                latch.countDown()
            }
            tts = created
            engine = created
            try {
                latch.await(5, TimeUnit.SECONDS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
            if (ttsReady) runCatching { created.setLanguage(Locale.getDefault()) }
        }
        val active = engine ?: return "Text-to-speech isn't available on this phone."
        if (!ttsReady) return "Text-to-speech isn't available on this phone."
        val result = active.speak(text.take(4000), TextToSpeech.QUEUE_FLUSH, null, "ras4-${System.currentTimeMillis()}")
        return if (result == TextToSpeech.SUCCESS) "Speaking." else "Text-to-speech failed."
    }

    fun openNotificationAccess(): String = try {
        startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        "Открыл настройки доступа к уведомлениям."
    } catch (e: Throwable) {
        "Не удалось открыть настройки: ${e.message ?: e}"
    }

    // ---- apps, links, screenshots, APKs -------------------------------------

    fun apps(): String {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val entries = LinkedHashMap<String, String>()
        for (info in packageManager.queryIntentActivities(launcher, 0)) {
            val pkg = info.activityInfo?.packageName ?: continue
            if (pkg == packageName) continue
            val title = runCatching { info.loadLabel(packageManager).toString() }.getOrDefault(pkg)
            val old = entries[pkg]
            if (old == null || title.length < old.length) entries[pkg] = title
        }
        if (entries.isEmpty()) return "No apps to open."
        return entries.entries.sortedBy { it.value.lowercase() }.joinToString("\n") { "${it.value} — ${it.key}" }
    }

    private fun launchIntent(target: String): Intent? {
        val clean = target.trim()
        if (clean.isEmpty()) return null
        if (clean.startsWith("http://") || clean.startsWith("https://") || clean.contains("://")) {
            return Intent(Intent.ACTION_VIEW, Uri.parse(clean)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val byName = if (!clean.contains('.')) {
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val match = packageManager.queryIntentActivities(launcher, 0).firstOrNull { info ->
                val label = runCatching { info.loadLabel(packageManager).toString() }.getOrDefault("")
                label.equals(clean, ignoreCase = true) || label.contains(clean, ignoreCase = true)
            }
            match?.activityInfo?.packageName
        } else null
        return packageManager.getLaunchIntentForPackage(byName ?: clean)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
    }

    fun open(target: String, label: String = target): String {
        val intent = launchIntent(target) ?: return "There's no such app, or it can't be opened."
        if (runCatching { startActivity(intent) }.isSuccess) {
            return "Opened $label."
        }
        notifyToOpen(intent, label)
        return "Android didn't let this open $label from the background, so the person has a notification to tap. Tell them, then try again."
    }

    private fun notifyToOpen(intent: Intent, label: String) {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(OPEN_CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    OPEN_CHANNEL,
                    tr("Открыть приложение", "Open an app"),
                    NotificationManager.IMPORTANCE_HIGH,
                ),
            )
        }
        val tap = PendingIntent.getActivity(
            this, OPEN_NOTIF, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val note = Notification.Builder(this, OPEN_CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(tr("Нажмите, чтобы открыть ", "Tap to open ") + label)
            .setContentText(tr("Android не дал агенту открыть приложение из фона.", "Android didn't let the agent open it from the background."))
            .setContentIntent(tap)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_CALL)
            .setPriority(Notification.PRIORITY_HIGH)
            .build()
        runCatching { manager.notify(OPEN_NOTIF, note) }
    }

    fun installApk(path: String): String {
        val clean = path.trim().removePrefix("file://")
        val apk = File(clean)
        if (!apk.isFile) return "There's no apk at $clean."
        if (!packageManager.canRequestPackageInstalls()) {
            runCatching {
                startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            return "NedoCode needs permission to install apps. Allow \"Install unknown apps\" for NedoCode on the screen that opened, then call phone_install_apk again."
        }
        val installer = packageManager.packageInstaller
        var sessionId = -1
        try {
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setSize(apk.length())
            sessionId = installer.createSession(params)
            installer.openSession(sessionId).use { session ->
                session.openWrite("base.apk", 0, apk.length()).use { out ->
                    apk.inputStream().use { input -> input.copyTo(out) }
                    session.fsync(out)
                }
                val callback = Intent(this, InstallResult::class.java)
                    .setAction(ACTION_INSTALL_RESULT)
                    .putExtra(PackageInstaller.EXTRA_SESSION_ID, sessionId)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
                val pi = PendingIntent.getBroadcast(this, sessionId, callback, flags)
                session.commit(pi.intentSender)
            }
            return "Android is now asking to confirm the install. Check with phone_ui."
        } catch (e: Throwable) {
            runCatching { if (sessionId >= 0) installer.abandonSession(sessionId) }
            return "Couldn't start the install: ${e.message ?: e}"
        }
    }

    fun screenshot(): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val done = CountDownLatch(1)
        val picture = AtomicReference<Bitmap?>(null)
        uiHandler.post {
            removePill()
            try {
                takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        try {
                            val buffer = screenshot.hardwareBuffer
                            val wrapped = Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)
                            picture.set(wrapped?.copy(Bitmap.Config.ARGB_8888, false))
                            buffer.close()
                        } catch (_: Throwable) {
                            // an unreadable frame is reported as a null bitmap
                        } finally {
                            refreshPill()
                            done.countDown()
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        refreshPill()
                        done.countDown()
                    }
                })
            } catch (_: Throwable) {
                refreshPill()
                done.countDown()
            }
        }
        done.await(10, TimeUnit.SECONDS)
        return picture.get()
    }

    companion object {
        const val ACTION_INSTALL_RESULT = "com.ras4ek.ras4code.INSTALL_RESULT"
        private const val OPEN_CHANNEL = "phone_open"
        private const val OPEN_NOTIF = 7002
        private const val NODE_LIMIT = 400
        private val WHITESPACE = Regex("\\s+")

        @Volatile
        var instance: PhoneService? = null
            private set

        @Volatile
        private var WantedIndicator = false

        fun setIndicator(on: Boolean) {
            WantedIndicator = on
            val service = instance ?: return
            val action = { runCatching { service.refreshPill() } }
            if (Looper.myLooper() == Looper.getMainLooper()) {
                action()
            } else {
                Handler(Looper.getMainLooper()).post { action() }
            }
        }

        fun refreshHud() {
            val service = instance ?: return
            val action = { runCatching { service.updateHud() } }
            if (Looper.myLooper() == Looper.getMainLooper()) {
                action()
            } else {
                Handler(Looper.getMainLooper()).post { action() }
            }
        }

        fun connected(): Boolean = instance != null
    }
}
