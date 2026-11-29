package org.frknkrc44.hma_oss.zygote.hook

import android.app.usage.AppStandbyInfo
import android.app.usage.UsageEvents
import android.app.usage.UsageStats
import android.content.pm.ParceledListSlice
import android.os.Build
import org.frknkrc44.hma_oss.zygote.util.CollectionUtils.firstOrNullWithType
import org.frknkrc44.hma_oss.zygote.util.CollectionUtils.lastOrNullWithType
import org.frknkrc44.hma_oss.zygote.util.Logcat.logD
import org.frknkrc44.hma_oss.zygote.util.Logcat.logI
import org.frknkrc44.hma_oss.zygote.util.ServiceUtils.getPackagesForUidLocal
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.dumpArgs
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.getBooleanField
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.getObjectField
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.setObjectField
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.USAGE_STATS_BINDER_SERVICE_CLASS
import java.util.concurrent.atomic.AtomicReference

class UsageStatsHook : IFrameworkHook {
    override val TAG = "UsageStatsHook"

    @PublishedApi
    internal val lastFilteredApp: AtomicReference<String?> = AtomicReference(null)

    override fun load() {
        hooker.apply {
            hookAfter(
                USAGE_STATS_BINDER_SERVICE_CLASS,
                "queryUsageStats",
            ) { methodName, frame, returnValue ->
                @Suppress("UNCHECKED_CAST")
                val result = returnValue.result as? ParceledListSlice<UsageStats> ?: return@hookAfter

                val args = frame.dumpArgs()
                val caller = args.lastOrNullWithType<String>() ?: return@hookAfter
                val isHookEnabled = service.isHookEnabled(caller)
                if (!isHookEnabled) return@hookAfter

                logD(TAG) { "@$methodName: $caller requested stats" }

                val filtered = result.list.filterTo(mutableListOf()) {
                    !service.shouldHide(caller, it.packageName)
                }

                val count = result.list.size - filtered.size
                if (count > 0) {
                    val last = lastFilteredApp.getAndSet(caller)
                    if (last != caller) logI(TAG) { "@$methodName: query from $caller" }
                    logD(TAG) { "@$methodName: $count entries hidden from $caller" }

                    service.increasePMFilterCount(caller, count)

                    returnValue.result = ParceledListSlice(filtered)
                }
            }

            val helperMethod = "queryEventsHelper"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                hookAfter(
                    USAGE_STATS_BINDER_SERVICE_CLASS,
                    helperMethod,
                ) { methodName, frame, returnValue ->
                    val result = returnValue.result as? UsageEvents ?: return@hookAfter
                    val args = frame.dumpArgs()

                    applyUsageEventsHiding(
                        methodName,
                        result,
                    ) { args.firstOrNullWithType() }
                }
            }

            if (!isHookAvailable(USAGE_STATS_BINDER_SERVICE_CLASS, helperMethod)) {
                hookAfter(
                    USAGE_STATS_BINDER_SERVICE_CLASS,
                    "queryEvents",
                ) { methodName, frame, returnValue ->
                    val result = returnValue.result as? UsageEvents ?: return@hookAfter
                    val args = frame.dumpArgs()

                    applyUsageEventsHiding(
                        methodName,
                        result,
                    ) { args.firstOrNullWithType() }
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                    hookAfter(
                        USAGE_STATS_BINDER_SERVICE_CLASS,
                        "queryEventsWithFilter",
                    ) { methodName, frame, returnValue ->
                        val result = returnValue.result as? UsageEvents ?: return@hookAfter
                        val args = frame.dumpArgs()

                        applyUsageEventsHiding(
                            methodName,
                            result,
                        ) { args.firstOrNullWithType() }
                    }
                }

                hookAfter(
                    USAGE_STATS_BINDER_SERVICE_CLASS,
                    "queryEventsForUser",
                ) { methodName, frame, returnValue ->
                    val result = returnValue.result as? UsageEvents ?: return@hookAfter
                    val args = frame.dumpArgs()

                    applyUsageEventsHiding(
                        methodName,
                        result,
                    ) { args.firstOrNullWithType() }
                }
            }

            hookAfter(
                USAGE_STATS_BINDER_SERVICE_CLASS,
                "queryEventsForPackageForUser",
            ) { methodName, frame, returnValue ->
                val result = returnValue.result as? UsageEvents ?: return@hookAfter
                val args = frame.dumpArgs()

                applyUsageEventsHiding(
                    methodName,
                    result,
                ) { args.lastOrNullWithType() }
            }

            hookAfter(
                USAGE_STATS_BINDER_SERVICE_CLASS,
                "getAppStandbyBuckets",
            ) { methodName, _, returnValue ->
                @Suppress("UNCHECKED_CAST") // I know what I do
                val result = returnValue.result as? ParceledListSlice<AppStandbyInfo> ?: return@hookAfter
                val list = result.list
                if (list.isEmpty()) return@hookAfter

                val caller = getPackagesForUidLocal(pms).firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAfter

                val filtered = list.filterTo(mutableListOf()) {
                    !service.shouldHide(caller, it.mPackageName)
                }

                val count = list.size - filtered.size
                if (count > 0) {
                    val last = lastFilteredApp.getAndSet(caller)
                    if (last != caller) logI(TAG) { "@$methodName: query from $caller" }
                    logD(TAG) { "@$methodName: $count entries hidden from $caller" }
                    service.increasePMFilterCount(caller, count)
                    returnValue.result = ParceledListSlice(filtered)
                }
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private inline fun applyUsageEventsHiding(
        methodName: String,
        events: UsageEvents,
        getCaller: () -> String?,
    ) {
        val eventsList = getObjectField(events, "mEventsToWrite") as? List<UsageEvents.Event> ?: return

        val caller = getCaller() ?: return
        val isHookEnabled = service.isHookEnabled(caller)
        if (!isHookEnabled) return

        val filtered = eventsList.filterTo(mutableListOf()) {
            !service.shouldHide(caller, it.packageName) &&
                    !service.shouldHide(caller, taskRootPackage(it))
        }

        val count = eventsList.size - filtered.size
        if (count > 0) {
            val last = lastFilteredApp.getAndSet(caller)
            if (last != caller) logI(TAG) { "@$methodName: query from $caller" }
            logD(TAG) { "@$methodName: $count entries hidden from $caller" }

            service.increasePMFilterCount(caller, count)

            // the pool and count are parcelled too, rebuild them from the kept events
            val includeTaskRoots = runCatching {
                getBooleanField(events, "mIncludeTaskRoots")
            }.getOrDefault(true)
            val pool = sortedSetOf<String>()
            for (event in filtered) {
                event.packageName?.let(pool::add)
                event.className?.let(pool::add)
                if (includeTaskRoots) {
                    taskRootPackage(event)?.let(pool::add)
                    (taskRootClassField?.get(event) as? String)?.let(pool::add)
                }
            }

            setObjectField(events, "mEventsToWrite", filtered)
            setObjectField(events, "mStringPool", pool.toTypedArray())
            setObjectField(events, "mEventCount", filtered.size)
        }
    }

    private val taskRootPackageField by lazy { eventField("mTaskRootPackage") }
    private val taskRootClassField by lazy { eventField("mTaskRootClass") }

    private fun eventField(name: String) = runCatching {
        UsageEvents.Event::class.java.getDeclaredField(name).apply { isAccessible = true }
    }.getOrNull()

    private fun taskRootPackage(event: UsageEvents.Event) = taskRootPackageField?.get(event) as? String
}
