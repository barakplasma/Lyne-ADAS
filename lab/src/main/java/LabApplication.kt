package com.lyne.adas.lab

import android.app.Application
import io.sentry.Sentry
import io.sentry.android.core.SentryAndroid
import java.net.URI
import java.security.MessageDigest

internal fun validDsn(value: String): Boolean = runCatching {
    val uri = URI(value)
    uri.scheme == "https" && !uri.host.isNullOrBlank() &&
        uri.rawUserInfo?.matches(Regex("[a-zA-Z0-9_-]+")) == true &&
        uri.path.substringAfterLast('/').isNotBlank() &&
        uri.query == null && uri.fragment == null && uri.port in -1..65535 && uri.port != 0
}.getOrDefault(false)

class LabApplication : Application() {
    private val prefs by lazy { getSharedPreferences("telemetry", MODE_PRIVATE) }
    val dsn get() = prefs.getString("dsn", getString(R.string.rustrak_dsn)).orEmpty()

    override fun onCreate() {
        super.onCreate()
        if (validDsn(dsn)) configure(dsn)
    }

    fun configure(value: String): Boolean {
        if (value.isNotEmpty() && !validDsn(value)) return false
        if (value == dsn && Sentry.isEnabled()) return true
        if (Sentry.isEnabled()) Sentry.close()
        if (value.isNotEmpty()) {
            // Keep offline envelopes separate if the project changes.
            val key = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
                .joinToString("") { "%02x".format(it) }
            try {
                SentryAndroid.init(this) { options ->
                    options.dsn = value
                    options.cacheDirPath = cacheDir.resolve("rustrak-$key").path
                    options.environment = "detector-lab"
                    options.isSendDefaultPii = false
                    options.isAttachScreenshot = false
                    options.isAttachViewHierarchy = false
                    options.isEnableUserInteractionBreadcrumbs = false
                    options.isEnableSystemEventBreadcrumbs = false
                    options.isEnableNetworkEventBreadcrumbs = false
                    options.isEnableAutoActivityLifecycleTracing = false
                    options.isEnableAutoSessionTracking = false
                    options.isEnableNdk = true
                    options.isAnrEnabled = true
                    options.tracesSampleRate = 1.0 // Explicitly sampled by DetectorTelemetry.
                    options.setBeforeSend { event, _ -> event.apply { user = null } }
                    options.setBeforeSendTransaction { event, _ -> event.apply { user = null } }
                }
            } catch (_: Exception) {
                Sentry.close()
                return false
            }
            if (!Sentry.isEnabled()) return false
        }
        prefs.edit().putString("dsn", value).apply()
        return true
    }
}
