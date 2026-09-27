import com.google.gson.JsonParser
import org.jose4j.json.internal.json_simple.JSONObject
import java.io.DataInputStream
import java.net.HttpURLConnection
import java.net.URL

plugins {
    alias(libs.plugins.agp.app)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.nav.safeargs.kotlin)
}

val appPackageName = rootProject.extra["appPackageName"] as String
val crowdinProjectId = rootProject.extra["crowdinProjectId"] as String
val crowdinApiKey = rootProject.extra["crowdinApiKey"] as String
val localBuild = rootProject.extra["localBuild"] as Boolean
val officialBuild = rootProject.extra["officialBuild"] as Boolean

@Suppress("DEPRECATION")
afterEvaluate {
    val srcDir = file(android.sourceSets["main"].assets.directories.first())
    logger.lifecycle("Asset dir: $srcDir")

    val translatorsFile = File(srcDir, "translators.json")

    val fetchTranslators = tasks.register("fetchTranslators") {
        description = "Fetch the translator list shown on the about screen"

        outputs.file(translatorsFile)
        outputs.upToDateWhen { translatorsFile.exists() }

        doLast {
            if (!srcDir.exists()) srcDir.mkdirs()

            val translatorsMap = mutableMapOf(
                // I used GitHub to get translations before moving to Crowdin.
                // Since nearly all of GitHub translators are listed in Crowdin
                // too, I wanted to add one profile here.

                "cvnertnc" to "https://avatars.githubusercontent.com/u/148134890?v=4",
            )

            val useCrowdin = crowdinApiKey.isNotBlank()

            val downloaded = runCatching {
                val url = if (useCrowdin) {
                    logger.lifecycle("Found Crowdin API key")

                    URL("https://crowdin.com/api/v2/projects/$crowdinProjectId/members")
                } else {
                    URL("https://github.com/frknkrc44/HMA-OSS/releases/latest/download/translators.json")
                }

                val urlConnection = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000
                    readTimeout = 15000

                    if (useCrowdin) {
                        setRequestProperty("authorization", "Bearer $crowdinApiKey")
                    }
                }

                try {
                    DataInputStream(urlConnection.inputStream).use { String(it.readAllBytes()) }
                } finally {
                    urlConnection.disconnect()
                }
            }.getOrElse { cause ->
                logger.warn("Cannot fetch the translator list (${cause.message}), keeping the local one")

                if (!translatorsFile.exists()) {
                    translatorsFile.writeText(JSONObject(translatorsMap).toJSONString())
                }

                return@doLast
            }

            val json = JsonParser.parseString(downloaded).asJsonObject

            if (useCrowdin) {
                val translators = json.getAsJsonArray("data")

                for (item in translators) {
                    val translator = item.asJsonObject.getAsJsonObject("data")
                    val avatarUrl = translator.get("avatarUrl").asString
                    val username = translator.get("username").asString
                    val fullName = try {
                        translator.get("fullName").asString
                    } catch (_: Throwable) {
                        ""
                    }

                    if (fullName.isNotEmpty() && fullName != username) {
                        translatorsMap["$fullName ($username)"] = avatarUrl
                    } else {
                        translatorsMap[username] = avatarUrl
                    }
                }
            } else {
                json.keySet().forEach { translatorsMap[it] = json.get(it).asString }
            }

            translatorsFile.writeText(JSONObject(translatorsMap).toJSONString())
        }
    }

    tasks.matching {
        it.name.startsWith("merge") && it.name.endsWith("Assets")
    }.configureEach {
        dependsOn(fetchTranslators)
    }
}

android {
    namespace = appPackageName

    defaultConfig {
        buildConfigField("String[]", "SUPPORTED_LOCALES", generateSupportedLocales())
    }

    buildFeatures {
        buildConfig = true
        viewBinding = true
    }

    packaging {
        dex.useLegacyPackaging = true
        resources {
            excludes += arrayOf(
                "/META-INF/*",
                "/META-INF/androidx/**",
                "/kotlin/**",
                "/okhttp3/**",
            )
        }
    }
}

base {
    archivesName = "${rootProject.name}-${android.defaultConfig.versionName!!.replace("/", "_")}"
}

kotlin {
    jvmToolchain(21)
}

// Inspired from https://github.com/XayahSuSuSu/Android-DataBackup/pull/260
fun generateSupportedLocales(): String {
    val foundLocales = StringBuilder()
    foundLocales.append("new String[]{")

    fun appendLangCode(code: String) {
        foundLocales.append("\"").append(code).append("\"").append(",")
    }

    appendLangCode("SYSTEM")

    fileTree(android.sourceSets["main"].res.directories.first()).files.mapNotNull {
        if (it.name == "strings.xml") {
            val baseName = it.parent.substringAfterLast(File.separator)
            if (baseName == "values") {
                "en"
            } else {
                baseName.substringAfter('-')
                    .replace("-r", "-")
            }
        } else {
            null
        }
    }.sortedWith { file1, file2 ->
        file1.compareTo(file2)
    }.forEach { appendLangCode(it) }

    return "${foundLocales.removeSuffix(",")}}"
}

dependencies {
    implementation(projects.common)

    implementation(libs.androidx.navigation.fragment.ktx)
    implementation(libs.androidx.navigation.ui.ktx)
    implementation(libs.androidx.preference.ktx)
    implementation(libs.androidx.swiperefreshlayout)
    implementation(libs.io.coilkt.coil3.coil)
    implementation(libs.io.coilkt.coil3.coil.network.okhttp)
    implementation(libs.dev.androidbroadcast.vbpd)
    implementation(libs.dev.androidbroadcast.vbpd.reflection)

    implementation(libs.androidx.appcompat.appcompat)
    implementation(libs.material)
}
