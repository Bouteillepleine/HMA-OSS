import com.google.gson.JsonParser
import org.jose4j.json.internal.json_simple.JSONObject
import java.io.DataInputStream
import java.net.HttpURLConnection
import java.net.URL

plugins {
    alias(libs.plugins.agp.app)
    alias(libs.plugins.refine)
    alias(libs.plugins.kotlin)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.nav.safeargs.kotlin)
    alias(libs.plugins.materialthemebuilder)
}

materialThemeBuilder {
    themes {
        for ((name, color) in listOf(
            "Red" to "F44336",
            "Pink" to "E91E63",
            "Purple" to "9C27B0",
            "DeepPurple" to "673AB7",
            "Indigo" to "3F51B5",
            "Blue" to "2196F3",
            "LightBlue" to "03A9F4",
            "Cyan" to "00BCD4",
            "Teal" to "009688",
            "Green" to "4FAF50",
            "LightGreen" to "8BC3A4",
            "Lime" to "CDDC39",
            "Yellow" to "FFEB3B",
            "Amber" to "FFC107",
            "Orange" to "FF9800",
            "DeepOrange" to "FF5722",
            "Brown" to "795548",
            "BlueGrey" to "607D8F",
            "Sakura" to "FF9CA8"
        )) {
            create("Material$name") {
                lightThemeFormat = "ThemeOverlay.Light.%s"
                darkThemeFormat = "ThemeOverlay.Dark.%s"
                primaryColor = "#$color"
            }
        }
    }
    // Add Material Design 3 color tokens (such as palettePrimary100) in generated theme
    // rikka.material >= 2.0.0 provides such attributes
    generatePalette = false
}

val appPackageName: String by rootProject.extra
val crowdinProjectId: String by rootProject.extra
val crowdinApiKey: String by rootProject.extra
val localBuild: Boolean by rootProject.extra
val officialBuild: Boolean by rootProject.extra

@Suppress("DEPRECATION")
afterEvaluate {
    val srcDir = android.sourceSets["main"].assets.srcDirs.first()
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
        (it.name.startsWith("merge") && it.name.endsWith("Assets")) ||
                it.name.contains("lint", ignoreCase = true)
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

    base {
        archivesName = "${rootProject.name}-${defaultConfig.versionName!!.replace("/", "_")}"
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

    fileTree(android.sourceSets["main"].res.srcDirs.first()).files.mapNotNull {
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
    implementation(libs.dev.rikka.hidden.compat)

    implementation(libs.androidx.appcompat.appcompat)
    implementation(libs.material)
}
