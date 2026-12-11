package com.sexeducation.app

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Crash reporter: captures any uncaught exception (device info, stack trace,
 * the app's own logcat tail, launcher-alias state, and whether it happened
 * within seconds of launching) into a file. On the next launch the app offers
 * to share it (Telegram / WhatsApp / email / copy), so crashes can be
 * diagnosed from a single message.
 */
object CrashReporter {

    private const val FILE_NAME = "last_crash.txt"

    @Volatile
    private var processStartMs: Long = 0L

    /** Must run as early as possible (App.onCreate). */
    fun install(context: Context) {
        processStartMs = System.currentTimeMillis()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                write(context, thread.name, throwable)
            } catch (e: Exception) {
                // Never let the reporter itself crash the crash.
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    /**
     * Records a caught-but-serious problem (e.g. a startup failure we
     * swallowed so the user can still reach the report dialog).
     */
    fun log(context: Context, source: String, throwable: Throwable) {
        try {
            write(context, source, throwable)
        } catch (e: Exception) {
            // Best-effort.
        }
    }

    /**
     * Self-heal for launcher entries: if both launcher aliases somehow ended
     * up disabled (stuck toggle state carried over by an app update), the
     * home-screen icon would not start anything. Re-enable the default one.
     */
    fun ensureLauncherEntry(context: Context) {
        try {
            val pm = context.packageManager
            val heart = ComponentName(context, "${context.packageName}.ALIAS_HEART")
            val notes = ComponentName(context, "${context.packageName}.ALIAS_NOTES")
            val heartEnabled = pm.getComponentEnabledSetting(heart) !=
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            val notesEnabled = pm.getComponentEnabledSetting(notes) ==
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            if (!heartEnabled && !notesEnabled) {
                pm.setComponentEnabledSetting(
                    heart,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
            }
        } catch (e: Exception) {
            // Best-effort self-heal.
        }
    }

    fun hasReport(context: Context): Boolean = file(context).exists()

    fun readReport(context: Context): String =
        if (hasReport(context)) file(context).readText() else diagnostics(context)

    fun clear(context: Context) {
        file(context).delete()
    }

    /** Device + app info with (optionally) the last crash, for sharing. */
    fun diagnostics(context: Context): String = buildString {
        append("Sex Education diagnostic report\n")
        append("Time: ${now()}\n")
        append("Version: ${versionName(context)}\n")
        append("Device: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})\n")
        append("Launcher entries: ${aliasState(context, "ALIAS_HEART")}, ${aliasState(context, "ALIAS_NOTES")}\n")
        if (hasReport(context)) {
            append("\n")
            append(file(context).readText())
        }
    }

    private fun write(context: Context, who: String, throwable: Throwable) {
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val atLaunch = processStartMs > 0 &&
            System.currentTimeMillis() - processStartMs < 15_000

        val report = buildString {
            append("Sex Education crash report\n")
            append("Time: ${now()}\n")
            append("Version: ${versionName(context)}\n")
            append("Device: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})\n")
            append("Where: $who\n")
            append("Happened at app launch: $atLaunch\n")
            append("Launcher entries: ${aliasState(context, "ALIAS_HEART")}, ${aliasState(context, "ALIAS_NOTES")}\n")
            append("\n--- Stack trace ---\n")
            append(sw.toString())
            append("\n--- App log (tail) ---\n")
            append(logcatTail())
        }
        val f = file(context)
        f.parentFile?.mkdirs()
        f.writeText(report)
    }

    /** The app's own logcat lines (allowed without extra permissions). */
    private fun logcatTail(): String = try {
        val pid = android.os.Process.myPid()
        val process = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "--pid=$pid", "-v", "time"))
        process.inputStream.bufferedReader().use { reader ->
            reader.readText().lines().takeLast(120).joinToString("\n")
        }
    } catch (e: Exception) {
        "(logcat unavailable on this device)"
    }

    private fun aliasState(context: Context, name: String): String = try {
        val pm = context.packageManager
        when (pm.getComponentEnabledSetting(ComponentName(context, "${context.packageName}.$name"))) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> "$name=enabled"
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> "$name=disabled"
            else -> "$name=default"
        }
    } catch (e: Exception) {
        "$name=unknown"
    }

    private fun versionName(context: Context): String = try {
        context.packageManager
            .getPackageInfo(context.packageName, 0).versionName ?: "?"
    } catch (e: Exception) {
        "?"
    }

    private fun now(): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())

    private fun file(context: Context): File =
        File(context.filesDir, "crash/$FILE_NAME")
}
