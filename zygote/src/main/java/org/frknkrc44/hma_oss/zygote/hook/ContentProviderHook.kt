package org.frknkrc44.hma_oss.zygote.hook

import android.content.AttributionSource
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import com.v7878.unsafe.invoke.EmulatedStackFrame
import icu.nullptr.hidemyapplist.common.CollectionUtils.firstWithType
import org.frknkrc44.hma_oss.zygote.util.ContentProviderUtils.getOverriddenDatabaseName
import org.frknkrc44.hma_oss.zygote.util.Logcat.logD
import org.frknkrc44.hma_oss.zygote.util.ServiceUtils
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.args
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.CONTENT_PROVIDER_TRANSPORT_CLASS

class ContentProviderHook : IFrameworkHook {
    override val TAG = "ContentProviderHook"

    companion object {
        private val NV_PAIR = arrayOf("name", "value")
    }

    @Suppress("UNCHECKED_CAST")
    override fun load() {
        hooker.apply {
            hookAfter(
                CONTENT_PROVIDER_TRANSPORT_CLASS,
                "query",
            ) { _, frame, returnValue ->
                val callingApps = getCallingPackages(frame)

                val caller = callingApps.firstOrNull { service.isAnySettingsReplacementsEnabled(it) }
                if (caller == null) return@hookAfter

                val uriIdx = frame.args.indexOfFirst { it is Uri }
                val uri = frame.args[uriIdx] as Uri

                if (uri.authority != "settings") return@hookAfter

                val segments = uri.pathSegments
                if (segments.isEmpty()) return@hookAfter

                val projection = frame.args[uriIdx + 1] as? Array<String>
                val args = frame.args[uriIdx + 2] as? Bundle

                logD(TAG) {
                    "@spoofSettings QUERY in ${callingApps.contentToString()}: $uri, ${projection?.contentToString()}, $args"
                }

                var database = segments[0]

                if (segments.size >= 2) {
                    val name = segments[1]

                    logD(TAG) { "@spoofSettings QUERY received caller: $caller, database: $database, name: $name, args: $args" }

                    database = getOverriddenDatabaseName(database, name)

                    val replacement = service.getSpoofedSetting(caller, name, database)
                    if (replacement != null) {
                        val columnNames = projection ?: arrayOf("name", "value")
                        val nameInColumns = "name" in columnNames
                        val valueInColumns = "value" in columnNames

                        val returnedArray = when {
                            nameInColumns && valueInColumns -> arrayOf(replacement.name, replacement.value)
                            valueInColumns -> arrayOf(replacement.value)
                            nameInColumns -> arrayOf(replacement.name)
                            else -> return@hookAfter
                        }

                        logD(TAG) { "@spoofSettings QUERY $name in $database replaced for $caller" }
                        returnValue.result = MatrixCursor(columnNames, 1).apply {
                            addRow(returnedArray)
                        }

                        service.increaseSettingsFilterCount(caller)
                    }
                } else {
                    logD(TAG) { "@spoofSettings LIST_QUERY received caller: $caller, database: $database" }

                    val result = returnValue.result as? Cursor ?: return@hookAfter

                    val columnNames = Array(result.columnCount) { result.getColumnName(it) }
                    val nameIndex = columnNames.indexOf(NV_PAIR[0])
                    val valueIndex = columnNames.indexOf(NV_PAIR[1])

                    logD(TAG) { "@spoofSetting LIST_QUERY columns: ${columnNames.contentToString()}" }

                    if (nameIndex < 0 || valueIndex < 0) {
                        logD(TAG) { "@spoofSettings LIST_QUERY invalid query: $caller ($nameIndex, $valueIndex)" }
                        return@hookAfter
                    }

                    var filteredEntryCount = 0
                    val rows = ArrayList<Array<String?>>(result.count.coerceAtLeast(0))

                    while (result.moveToNext()) {
                        val row = Array<String?>(columnNames.size) { result.getString(it) }
                        val name = row[nameIndex]

                        val replacement = name?.let {
                            service.getSpoofedSetting(caller, it, getOverriddenDatabaseName(database, it))
                        }

                        if (replacement != null) {
                            logD(TAG) { "@spoofSettings QUERY $name in $database replaced for $caller" }

                            row[valueIndex] = replacement.value
                            filteredEntryCount++
                        }

                        rows.add(row)
                    }

                    if (filteredEntryCount == 0) {
                        result.moveToPosition(-1)
                        return@hookAfter
                    }

                    service.increaseSettingsFilterCount(caller, filteredEntryCount)

                    returnValue.result = MatrixCursor(columnNames, rows.size).apply {
                        rows.forEach(::addRow)
                    }

                    result.close()
                }
            }

            hookBefore(
                CONTENT_PROVIDER_TRANSPORT_CLASS,
                "call",
            ) { _, frame, returnValue ->
                val callingApps = getCallingPackages(frame)
                val caller = callingApps.firstOrNull { service.isAnySettingsReplacementsEnabled(it) }
                if (caller == null) return@hookBefore

                val nameIdx = frame.args.indexOfLast { it is String }
                val name = frame.args[nameIdx] as? String
                val method = frame.args[nameIdx - 1] as? String

                logD(TAG) { "@spoofSettings CALL received caller: ${callingApps.contentToString()}, method: $method, name: $name" }

                when (method) {
                    "GET_global", "GET_secure", "GET_system" -> {
                        val database = method.substring(method.indexOf('_') + 1)
                        val replacement = service.getSpoofedSetting(caller, name, database)
                        if (replacement != null) {
                            logD(TAG) { "@spoofSettings CALL $name in $database replaced for $caller" }
                            returnValue.result = Bundle().apply {
                                putString(Settings.NameValueTable.VALUE, replacement.value)
                                putInt("_generation_index", -1)
                            }

                            service.increaseSettingsFilterCount(caller)
                        }
                    }
                }
            }
        }
    }

    private fun getCallingPackages(frame: EmulatedStackFrame): Array<String> {
        // the caller picks this value and the framework validates it after us
        val claimed = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                frame.args.firstWithType<AttributionSource>().packageName
            } else {
                frame.args.firstWithType<String>()
            }
        }.getOrNull()

        val uidPackages = ServiceUtils.getCallingApps(pms)

        if (uidPackages.isEmpty()) {
            return if (claimed != null) arrayOf(claimed) else uidPackages
        }

        if (claimed != null && claimed in uidPackages) {
            return arrayOf(claimed)
        }

        logD(TAG) { "@spoofSettings dropping the unowned package name $claimed" }

        return uidPackages
    }
}
