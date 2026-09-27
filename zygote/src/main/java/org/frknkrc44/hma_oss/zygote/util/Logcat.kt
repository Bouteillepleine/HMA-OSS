package org.frknkrc44.hma_oss.zygote.util

import android.os.SystemProperties
import android.util.Log
import org.frknkrc44.hma_oss.common.BuildConfig
import org.frknkrc44.hma_oss.zygote.service.UserService.service
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

@Suppress("SpellCheckingInspection")
object Logcat {
    private const val MAX_PENDING_LOGS = 512

    private val logdReady: Boolean by lazy { SystemProperties.get("init.svc.logd") == "running" }

    private val dateFormat = ThreadLocal.withInitial {
        SimpleDateFormat("MM-dd HH:mm:ss", Locale.US)
    }

    private val executor = ThreadPoolExecutor(
        1, 1, 0L, TimeUnit.MILLISECONDS,
        ArrayBlockingQueue(MAX_PENDING_LOGS),
        ThreadPoolExecutor.DiscardPolicy(),
    )

    inline fun logV(tag: String, cause: Throwable? = null, msg: () -> String) = logWithLevel(Log.VERBOSE, tag, cause, msg)

    inline fun logD(tag: String, cause: Throwable? = null, msg: () -> String) = logWithLevel(Log.DEBUG, tag, cause, msg)

    inline fun logI(tag: String, cause: Throwable? = null, msg: () -> String) = logWithLevel(Log.INFO, tag, cause, msg)

    inline fun logW(tag: String, cause: Throwable? = null, msg: () -> String) = logWithLevel(Log.WARN, tag, cause, msg)

    inline fun logE(tag: String, cause: Throwable? = null, msg: () -> String) = logWithLevel(Log.ERROR, tag, cause, msg)

    @JvmStatic
    fun logILegacy(tag: String, msg: String) = logI(tag) { msg }

    @JvmStatic
    fun logELegacy(tag: String, msg: String, cause: Throwable?) = logE(tag, cause) { msg }

    inline fun logWithLevel(level: Int, tag: String, cause: Throwable? = null, msg: () -> String) {
        if (level != Log.ERROR && service?.config?.errorOnlyLog == true) return
        if (level <= Log.DEBUG && service?.config?.detailLog == false) return
        if (level == Log.VERBOSE && !BuildConfig.DEBUG) return

        logWithLevelInternal(level, tag, cause, msg())
    }

    @PublishedApi
    internal fun logWithLevelInternal(level: Int, tag: String, cause: Throwable? = null, msg: String) {
        val parsedMsg = buildString {
            val levelStr = when (level) {
                Log.VERBOSE -> "VERBS"
                Log.DEBUG   -> "DEBUG"
                Log.INFO    -> " INFO"
                Log.WARN    -> " WARN"
                Log.ERROR   -> "ERROR"
                else        -> "?WTF?"
            }
            val date = dateFormat.get()!!.format(Date())
            append("[$levelStr] <$date> ($tag) $msg")
            if (!endsWith('\n')) append('\n')
            if (cause != null) {
                append(cause.stackTraceToString())
                if (!endsWith('\n')) append('\n')
            }
        }

        // add into our log
        service?.apply {
            executor.execute {
                addLog(parsedMsg)
            }
        }

        // mirror into logcat, but keep the footprint minimal outside of debugging
        if (logdReady && (level >= Log.WARN || BuildConfig.DEBUG || service?.config?.detailLog == true)) {
            Log.println(level, "HMA-OSS", parsedMsg)
        }
    }
}
