import com.google.gson.JsonParser
import org.jose4j.json.internal.json_simple.JSONObject
import java.io.DataInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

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

abstract class FetchTranslatorsTask : DefaultTask() {

    @get:Input
    @get:Optional
    abstract val crowdinProjectId: Property<String>

    @get:Input
    @get:Optional
    abstract val crowdinApiKey: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun fetch() {
        val translators = mutableMapOf(
            // I used GitHub to get translations before moving to Crowdin.
            // Since nearly all of GitHub translators are listed in Crowdin
            // too, I wanted to add one profile here.

            "cvnertnc" to "https://avatars.githubusercontent.com/u/148134890?v=4",
        )

        val apiKey = crowdinApiKey.orNull.orEmpty()
        val useCrowdin = apiKey.isNotBlank()

        val downloaded = runCatching {
            val url = if (useCrowdin) {
                URL("https://crowdin.com/api/v2/projects/${crowdinProjectId.orNull}/members")
            } else {
                URL("https://github.com/frknkrc44/HMA-OSS/releases/latest/download/translators.json")
            }

            val connection = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 15000

                if (useCrowdin) setRequestProperty("authorization", "Bearer $apiKey")
            }

            try {
                DataInputStream(connection.inputStream).use { String(it.readAllBytes()) }
            } finally {
                connection.disconnect()
            }
        }.getOrElse { cause ->
            logger.warn("Cannot fetch the translator list (${cause.message}), using the local one")
            null
        }

        if (downloaded != null) {
            val json = JsonParser.parseString(downloaded).asJsonObject

            if (useCrowdin) {
                for (item in json.getAsJsonArray("data")) {
                    val translator = item.asJsonObject.getAsJsonObject("data")
                    val avatarUrl = translator.get("avatarUrl").asString
                    val username = translator.get("username").asString
                    val fullName = runCatching { translator.get("fullName").asString }.getOrNull()

                    if (!fullName.isNullOrEmpty() && fullName != username) {
                        translators["$fullName ($username)"] = avatarUrl
                    } else {
                        translators[username] = avatarUrl
                    }
                }
            } else {
                json.keySet().forEach { translators[it] = json.get(it).asString }
            }
        }

        outputDir.get().file("translators.json").asFile
            .writeText(JSONObject(translators).toJSONString())
    }
}

val crowdinProject = crowdinProjectId
val crowdinKey = crowdinApiKey

androidComponents {
    onVariants { variant ->
        val variantCapped = variant.name.replaceFirstChar { it.titlecase(Locale.ROOT) }

        val fetchTranslators = tasks.register<FetchTranslatorsTask>(
            "fetch${variantCapped}Translators"
        ) {
            description = "Fetches the translator list shown on the about screen"

            crowdinProjectId.set(crowdinProject)
            crowdinApiKey.set(crowdinKey)
        }
        variant.sources.assets?.addGeneratedSourceDirectory(
            fetchTranslators,
            FetchTranslatorsTask::outputDir,
        )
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
