package icu.nullptr.hidemyapplist.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class UpdateInfo(
    val versionName: String,
    val content: String,
    val downloadUrl: String,
)

private const val UPDATE_TIMEOUT_MS = 10_000

fun fetchLatestUpdate(scope: CoroutineScope, onGetUpdateInfo: suspend (UpdateInfo) -> Unit) {
    scope.launch {
        val updateInfo = withContext(Dispatchers.IO) {
            runCatching {
                val connection = URL(AppConstants.UPDATE_CHECK_URL)
                    .openConnection() as HttpURLConnection

                val jsonText = connection.runCatching {
                    connectTimeout = UPDATE_TIMEOUT_MS
                    readTimeout = UPDATE_TIMEOUT_MS
                    setRequestProperty("accept", "application/vnd.github+json")

                    inputStream.bufferedReader().use { it.readText() }
                }

                connection.disconnect()

                val json = JSONObject(jsonText.getOrThrow())

                UpdateInfo(
                    versionName = json.getString("tag_name"),
                    content = json.getString("body"),
                    downloadUrl = json.getString("html_url"),
                )
            }.getOrNull()
        } ?: return@launch

        onGetUpdateInfo(updateInfo)
    }
}
