package com.stopscroll.app

import android.Manifest
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Button
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.stopscroll.app.data.AccountRole
import com.stopscroll.app.data.fetchTodayUsageMillis
import com.stopscroll.app.data.hasUsageStatsAccess
import com.stopscroll.app.data.local.StopScrollDatabase
import com.stopscroll.app.data.remote.SessionStore
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.max

fun canPostUsageNotifications(context: Context): Boolean {
    val runtimePermissionGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    return runtimePermissionGranted && NotificationManagerCompat.from(context).areNotificationsEnabled()
}

fun isAppLimitAccessibilityServiceEnabled(context: Context): Boolean {
    val enabledServices = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ) ?: return false
    val serviceName = ComponentName(context, AppLimitAccessibilityService::class.java)
        .flattenToString()
    return enabledServices.split(':').any { it.equals(serviceName, ignoreCase = true) }
}

class AppLimitAccessibilityService : AccessibilityService() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private var foregroundPackage: String? = null
    private var foregroundStartedElapsed = 0L
    private var foregroundUsageAtStart = 0L
    private var foregroundDayStart = 0L
    private var foregroundGeneration = 0
    private var foregroundUsageLoaded = false
    private var checkInFlight = false
    private var lastUsageEventQueryMillis = 0L
    private var blockingOverlay: View? = null
    private var blockingPackage: String? = null
    private var migratedLegacyAccountId: Long? = null

    override fun onCreate() {
        super.onCreate()
        createUsageAlertChannel()
    }

    private val pollForegroundApp = object : Runnable {
        override fun run() {
            refreshForegroundPackageFromUsageEvents()
            evaluateForegroundApp()
            mainHandler.postDelayed(this, CHECK_INTERVAL_MILLIS)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        mainHandler.removeCallbacks(pollForegroundApp)
        mainHandler.post(pollForegroundApp)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            return
        }

        val packageName = event.packageName?.toString()?.takeIf(String::isNotBlank) ?: return
        if (
            blockingOverlay != null &&
            packageName != this.packageName &&
            isTransientSystemPackage(packageName)
        ) {
            return
        }
        if (packageName == this.packageName) {
            if (blockingOverlay != null) return
            updateForegroundPackage(null)
            return
        }

        updateForegroundPackage(packageName)
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        mainHandler.removeCallbacks(pollForegroundApp)
        removeBlockingOverlay()
        ioExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun evaluateForegroundApp() {
        val packageName = foregroundPackage ?: return
        val todayStart = startOfTodayMillis()
        if (!foregroundUsageLoaded || checkInFlight) return

        if (todayStart != foregroundDayStart) {
            foregroundDayStart = todayStart
            foregroundStartedElapsed =
                SystemClock.uptimeMillis() - (System.currentTimeMillis() - todayStart)
            foregroundUsageAtStart = 0L
        }

        val generation = foregroundGeneration
        val startedElapsed = foregroundStartedElapsed
        val usageAtStart = foregroundUsageAtStart
        checkInFlight = true
        ioExecutor.execute {
            val limit = loadLimit(packageName)
            val today = currentDateString()
            val isAlreadyBlocked = limit?.blockedDate == today
            val usageAccessGranted = !isAlreadyBlocked && hasUsageStatsAccess(this)
            val measuredUsage = if (usageAccessGranted) {
                fetchTodayUsageMillis(this)[packageName] ?: 0L
            } else {
                0L
            }
            val estimatedUsage = usageAtStart +
                (SystemClock.uptimeMillis() - startedElapsed).coerceAtLeast(0L)
            val usedMillis = max(measuredUsage, estimatedUsage)
            val limitMillis = limit?.limitMinutes?.toLong()?.times(60_000L) ?: 0L
            val isLimitReached = limit?.let {
                !isAlreadyBlocked &&
                    usageAccessGranted &&
                    it.limitMinutes > 0 &&
                    usedMillis >= limitMillis
            } ?: false
            val isNearLimit = limit?.let {
                usageAccessGranted &&
                    it.limitMinutes > 0 &&
                    usedMillis * 100L >= limitMillis * 80L &&
                    !isLimitReached
            } ?: false
            if (isLimitReached) {
                limit?.let { persistBlockedDate(packageName, it, today) }
            }

            mainHandler.post {
                if (foregroundGeneration != generation || foregroundPackage != packageName) {
                    checkInFlight = false
                    return@post
                }
                checkInFlight = false
                if (isAlreadyBlocked) {
                    limit?.let { showBlockingOverlay(packageName, it.appName) }
                } else if (isLimitReached) {
                    limit?.let {
                        sendUsageNotification(packageName, it, usedMillis, limitReached = true)
                        showBlockingOverlay(packageName, it.appName)
                    }
                } else {
                    if (isNearLimit) {
                        limit?.let {
                            sendUsageNotification(packageName, it, usedMillis, limitReached = false)
                        }
                    }
                    removeBlockingOverlay()
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun refreshForegroundPackageFromUsageEvents() {
        if (!hasUsageStatsAccess(this)) return

        val now = System.currentTimeMillis()
        val queryAfter = lastUsageEventQueryMillis
        val start = if (queryAfter == 0L) {
            (now - USAGE_EVENT_LOOKBACK_MILLIS).coerceAtLeast(0L)
        } else {
            queryAfter
        }
        lastUsageEventQueryMillis = now

        ioExecutor.execute {
            val usageStatsManager = getSystemService(USAGE_STATS_SERVICE) as UsageStatsManager
            val events = usageStatsManager.queryEvents(start, now)
            val event = UsageEvents.Event()
            var candidatePackage = foregroundPackage
            var foregroundStateChanged = false

            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                if (event.timeStamp <= queryAfter) continue
                val eventPackage = event.packageName ?: continue
                val isResume = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    event.eventType == UsageEvents.Event.ACTIVITY_RESUMED
                } else {
                    event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
                }
                val isPause = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    event.eventType == UsageEvents.Event.ACTIVITY_PAUSED
                } else {
                    event.eventType == UsageEvents.Event.MOVE_TO_BACKGROUND
                }

                when {
                    isResume && !isTransientSystemPackage(eventPackage) -> {
                        candidatePackage = eventPackage
                        foregroundStateChanged = true
                    }
                    isPause && candidatePackage == eventPackage -> {
                        candidatePackage = null
                        foregroundStateChanged = true
                    }
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                        event.eventType == UsageEvents.Event.KEYGUARD_SHOWN -> {
                        candidatePackage = null
                        foregroundStateChanged = true
                    }
                }
            }

            if (foregroundStateChanged) {
                mainHandler.post {
                    if (candidatePackage == this.packageName) {
                        if (blockingOverlay == null) updateForegroundPackage(null)
                    } else if (candidatePackage != null || foregroundPackage != null) {
                        updateForegroundPackage(candidatePackage)
                    }
                }
            }
        }
    }

    private fun updateForegroundPackage(packageName: String?) {
        if (packageName == foregroundPackage) {
            evaluateForegroundApp()
            return
        }

        removeBlockingOverlay()
        foregroundPackage = packageName
        foregroundGeneration += 1
        foregroundUsageLoaded = false
        checkInFlight = false
        if (packageName == null) return

        foregroundStartedElapsed = SystemClock.uptimeMillis()
        foregroundDayStart = startOfTodayMillis()
        foregroundUsageAtStart = 0L
        val generation = foregroundGeneration
        ioExecutor.execute {
            val usageAtStart = if (hasUsageStatsAccess(this)) {
                fetchTodayUsageMillis(this)[packageName] ?: 0L
            } else {
                0L
            }
            mainHandler.post {
                if (foregroundGeneration == generation && foregroundPackage == packageName) {
                    foregroundUsageAtStart = usageAtStart
                    foregroundUsageLoaded = true
                    evaluateForegroundApp()
                }
            }
        }
    }

    private fun isTransientSystemPackage(packageName: String): Boolean {
        if (packageName == "com.android.systemui") return true
        val inputMethodPackage = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.DEFAULT_INPUT_METHOD
        )?.substringBefore('/')
        return packageName == inputMethodPackage
    }

    private fun loadLimit(packageName: String): BlockingLimit? {
        val account = SessionStore(this).account ?: return null
        val role = runCatching { AccountRole.valueOf(account.role) }.getOrNull() ?: return null
        val database = StopScrollDatabase.getInstance(this)

        return if (role == AccountRole.CHILD) {
            database.familyLimitCacheDao()
                .getForChild(account.id)
                .firstOrNull { it.packageName == packageName && it.limited }
                ?.let {
                    BlockingLimit(
                        it.appName,
                        it.limitMinutes,
                        account.id,
                        it.blockedDate,
                        isFamilyLimit = true
                    )
                }
        } else {
            val dao = database.appLimitCacheDao()
            if (migratedLegacyAccountId != account.id) {
                dao.migrateLegacyLimits(account.id)
                migratedLegacyAccountId = account.id
            }
            dao.getForAccount(account.id)
                .firstOrNull { it.packageName == packageName && it.limited }
                ?.let {
                    BlockingLimit(
                        it.appName,
                        it.limitMinutes,
                        account.id,
                        it.blockedDate,
                        isFamilyLimit = false
                    )
                }
        }
    }

    private fun persistBlockedDate(
        packageName: String,
        limit: BlockingLimit,
        blockedDate: String
    ) {
        val database = StopScrollDatabase.getInstance(this)
        if (limit.isFamilyLimit) {
            database.familyLimitCacheDao()
                .setBlockedDate(limit.accountId, packageName, blockedDate)
        } else {
            database.appLimitCacheDao()
                .setBlockedDate(limit.accountId, packageName, blockedDate)
        }
    }

    private fun sendUsageNotification(
        packageName: String,
        limit: BlockingLimit,
        usedMillis: Long,
        limitReached: Boolean
    ) {
        if (!canPostUsageNotifications(this)) return

        val alertType = if (limitReached) ALERT_LIMIT_REACHED else ALERT_NEAR_LIMIT
        val alertKey = "${limit.accountId}:$packageName:$alertType"
        val todayKey = startOfTodayMillis().toString()
        val preferences = getSharedPreferences(ALERT_PREFERENCES, MODE_PRIVATE)
        val savedDay = preferences.getString(ALERT_DAY_KEY, null)
        val sentToday = if (savedDay == todayKey) {
            preferences.getStringSet(ALERT_SENT_KEY, emptySet()).orEmpty().toSet()
        } else {
            emptySet()
        }
        if (alertKey in sentToday) return

        val usedMinutes = ((usedMillis + 59_999L) / 60_000L).toInt()
        val message = if (limitReached) {
            "Limite de ${limit.limitMinutes} min atteinte. L’application est bloquée jusqu’à demain."
        } else {
            "$usedMinutes min utilisées sur ${limit.limitMinutes} min. La limite approche."
        }
        val notificationId = alertKey.hashCode()
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val contentIntent = PendingIntent.getActivity(
            this,
            notificationId,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(limit.appName)
            .setContentText(message)
            .setContentIntent(contentIntent)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()

        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
            .notify(notificationId, notification)
        preferences.edit()
            .putString(ALERT_DAY_KEY, todayKey)
            .putStringSet(ALERT_SENT_KEY, sentToday + alertKey)
            .apply()
    }

    private fun createUsageAlertChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            ALERT_CHANNEL_ID,
            getString(R.string.usage_alert_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = getString(R.string.usage_alert_channel_description)
        }
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
            .createNotificationChannel(channel)
    }

    private fun showBlockingOverlay(packageName: String, appName: String) {
        if (blockingPackage == packageName && blockingOverlay != null) return
        removeBlockingOverlay()

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
            setBackgroundColor(Color.rgb(17, 24, 39))
            isClickable = true
            setOnTouchListener { _, _ -> true }
        }
        content.addView(
            TextView(this).apply {
                text = "Limite quotidienne atteinte"
                setTextColor(Color.WHITE)
                textSize = 26f
                gravity = Gravity.CENTER
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        content.addView(
            TextView(this).apply {
                text = "$appName : limite atteinte, retour demain."
                setTextColor(Color.LTGRAY)
                textSize = 18f
                gravity = Gravity.CENTER
                setPadding(0, 24, 0, 0)
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        content.addView(
            Button(this).apply {
                text = "Retour à l’accueil"
                setOnClickListener {
                    startActivity(
                        Intent(Intent.ACTION_MAIN).apply {
                            addCategory(Intent.CATEGORY_HOME)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    )
                }
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = 32
            }
        )

        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }
        windowManager.addView(content, layoutParams)
        blockingOverlay = content
        blockingPackage = packageName
    }

    private fun removeBlockingOverlay() {
        val overlay = blockingOverlay ?: return
        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        windowManager.removeView(overlay)
        blockingOverlay = null
        blockingPackage = null
    }

    private fun startOfTodayMillis(): Long =
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    private fun currentDateString(): String =
        Calendar.getInstance().let { calendar ->
            String.format(
                Locale.US,
                "%04d-%02d-%02d",
                calendar.get(Calendar.YEAR),
                calendar.get(Calendar.MONTH) + 1,
                calendar.get(Calendar.DAY_OF_MONTH)
            )
        }

    private data class BlockingLimit(
        val appName: String,
        val limitMinutes: Int,
        val accountId: Long,
        val blockedDate: String?,
        val isFamilyLimit: Boolean
    )

    private companion object {
        const val ALERT_CHANNEL_ID = "usage_limit_alerts"
        const val ALERT_PREFERENCES = "usage_alert_notifications"
        const val ALERT_DAY_KEY = "alert_day"
        const val ALERT_SENT_KEY = "sent_alerts"
        const val ALERT_NEAR_LIMIT = "near_limit"
        const val ALERT_LIMIT_REACHED = "limit_reached"
        const val CHECK_INTERVAL_MILLIS = 2_000L
        const val USAGE_EVENT_LOOKBACK_MILLIS = 60_000L
    }
}
