package org.frknkrc44.hma_oss.zygote.util

import android.os.Build
import android.os.ServiceManager
import android.os.SystemClock
import android.provider.Settings
import android.webkit.IWebViewUpdateService
import com.android.server.pm.PackageManagerService
import icu.nullptr.hidemyapplist.common.Utils.binderLocalScope
import org.frknkrc44.hma_oss.zygote.util.ContextUtils.contentResolver
import org.frknkrc44.hma_oss.zygote.util.ContextUtils.packageManager
import org.frknkrc44.hma_oss.zygote.util.Logcat.logD
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.callMethodWithTypes
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.getObjectField
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.WEBVIEW_PROVIDER_KEY
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.WEBVIEW_UPDATE_SERVICE
import java.util.concurrent.ConcurrentHashMap

object BrowserUtils {
    const val TAG = "BrowserUtils"

    private const val CACHE_TTL_MS = 10_000L

    @Volatile
    private var useAltMethodForBrowserCheck = false

    private class CachedPackage(val packageName: String?) {
        val time = SystemClock.uptimeMillis()

        val isFresh get() = SystemClock.uptimeMillis() - time < CACHE_TTL_MS
    }

    @Volatile
    private var webviewProviderCache: CachedPackage? = null

    private val defaultBrowserCache = ConcurrentHashMap<Int, CachedPackage>()

    fun invalidateCaches() {
        webviewProviderCache = null
        defaultBrowserCache.clear()
    }

    fun getDefaultBrowser(pmn: Any?, userId: Int): String? {
        defaultBrowserCache[userId]?.let { if (it.isFresh) return it.packageName }

        val found = findDefaultBrowser(pmn, userId)
        defaultBrowserCache[userId] = CachedPackage(found)

        return found
    }

    private fun findDefaultBrowser(pmn: Any?, userId: Int): String? {
        if (!useAltMethodForBrowserCheck) {
            val pmnMethod = getDefaultBrowserPMN(pmn, userId)

            return if (useAltMethodForBrowserCheck) {
                getDefaultBrowserPM(userId)
            } else {
                pmnMethod
            }
        }

        return getDefaultBrowserPM(userId)
    }

    fun getWebviewProvider(): String? {
        webviewProviderCache?.let { if (it.isFresh) return it.packageName }

        val found = findWebviewProvider()
        webviewProviderCache = CachedPackage(found)

        return found
    }

    private fun findWebviewProvider(): String? = binderLocalScope {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                webViewService.currentWebViewPackage?.packageName
            } else {
                webViewService.currentWebViewPackageName
            }
        } catch (_: Throwable) {
            Settings.Global.getString(contentResolver, WEBVIEW_PROVIDER_KEY)
        }
    }

    /**
     * This method is mainly called on non-Samsung devices
     */
    private fun getDefaultBrowserPMN(pmn: Any?, userId: Int): String? {
        return try {
            val pms = getObjectField(
                pmn ?: return null,
                "mPm",
            ) as? PackageManagerService ?: return null

            when (Build.VERSION.SDK_INT) {
                Build.VERSION_CODES.Q -> pms.getDefaultBrowserPackageName(userId)
                Build.VERSION_CODES.R -> pms.getPermissionManagerServiceInternal().getDefaultBrowser(userId)
                else -> pms.defaultAppProvider.getDefaultBrowser(userId)
            }
        } catch (e: Throwable) {
            logD(TAG, e) { "Getting default browser failed through PMN" }

            useAltMethodForBrowserCheck = true

            null
        }
    }

    /**
     * This method is mainly called on Samsung devices
     */
    private fun getDefaultBrowserPM(userId: Int): String? {
        return try {
            callMethodWithTypes(
                packageManager,
                "getDefaultBrowserPackageNameAsUser",
                arrayOf(Int::class.javaPrimitiveType!!),
                arrayOf(userId),
            ) as? String
        } catch (x: Throwable) {
            logD(TAG, x) { "Getting default browser failed through PM" }

            null
        }
    }

    private val webViewService by lazy {
        IWebViewUpdateService.Stub.asInterface(
            ServiceManager.getService(WEBVIEW_UPDATE_SERVICE)
        )
    }
}
