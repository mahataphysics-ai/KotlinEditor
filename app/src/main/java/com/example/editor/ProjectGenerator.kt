package com.example.editor

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.documentfile.provider.DocumentFile

object ProjectGenerator {

    // Base64 one-liner for AndroidManifest.xml
    private const val MANIFEST_B64 =
        "PD94bWwgdmVyc2lvbj0iMS4wIiBlbmNvZGluZz0idXRmLTgiPz4KPG1hbmlmZXN0IHhtbG5zOmFuZHJvaWQ9Imh0dHA6Ly9zY2hlbWFzLmFuZHJvaWQuY29tL2Fway9yZXMvYW5kcm9pZCI+CiAgICA8YXBwbGljYXRpb24KICAgICAgICBhbmRyb2lkOmFsbG93QmFja3VwPSJ0cnVlIgogICAgICAgIGFuZHJvaWQ6bGFiZWw9IkhlbGxvV29ybGQiCiAgICAgICAgYW5kcm9pZDp0aGVtZT0iQHN0eWxlL1RoZW1lLk1hdGVyaWFsQ29tcG9uZW50cy5EYXlOaWdodC5EYXJrQWN0aW9uQmFyIj4KICAgICAgICA8YWN0aXZpdHkKICAgICAgICAgICAgYW5kcm9pZDpuYW1lPSIuTWFpbkFjdGl2aXR5IgogICAgICAgICAgICBhbmRyb2lkOmV4cG9ydGVkPSJ0cnVlIj4KICAgICAgICAgICAgPGludGVudC1maWx0ZXI+CiAgICAgICAgICAgICAgICA8YWN0aW9uIGFuZHJvaWQ6bmFtZT0iYW5kcm9pZC5pbnRlbnQuYWN0aW9uLk1BSU4iIC8+CiAgICAgICAgICAgICAgICA8Y2F0ZWdvcnkgYW5kcm9pZDpuYW1lPSJhbmRyb2lkLmludGVudC5jYXRlZ29yeS5MQVVOQ0hFUiIgLz4KICAgICAgICAgICAgPC9pbnRlbnQtZmlsdGVyPgogICAgICAgIDwvYWN0aXZpdHk+CiAgICA8L2FwcGxpY2F0aW9uPgo8L21hbmlmZXN0Pgo="

    // Base64 one-liner for activity_main.xml (Centered Hello World!)
    private const val ACTIVITY_MAIN_B64 =
        "PD94bWwgdmVyc2lvbj0iMS4wIiBlbmNvZGluZz0idXRmLTgiPz4KPFJlbGF0aXZlTGF5b3V0IHhtbG5zOmFuZHJvaWQ9Imh0dHA6Ly9zY2hlbWFzLmFuZHJvaWQuY29tL2Fway9yZXMvYW5kcm9pZCIKICAgIGFuZHJvaWQ6bGF5b3V0X3dpZHRoPSJtYXRjaF9wYXJlbnQiCiAgICAgYW5kcm9pZDpsYXlvdXRfaGVpZ2h0PSJtYXRjaF9wYXJlbnQiPgogICAgPFRleHRWaWV3CiAgICAgICAgYW5kcm9pZDppZD0iQCNpZC90dkhlbGxvIgogICAgICAgIGFuZHJvaWQ6bGF5b3V0X3dpZHRoPSJ3cmFwX2NvbnRlbnQiCiAgICAgICAgYW5kcm9pZDpsYXlvdXRfaGVpZ2h0PSJ3cmFwX2NvbnRlbnQiCiAgICAgICAgYW5kcm9pZDpsYXlvdXRfY2VudGVySW5QYXJlbnQ9InRydWUiCiAgICAgICAgYW5kcm9pZDp0ZXh0PSJIZWxsbyBXb3JsZCEiCiAgICAgICAgYW5kcm9pZDp0ZXh0U2l6ZT0iMjRzcCIgLz4KPC9SZWxhdGl2ZUxheW91dD4K"

    fun decodeB64(b64: String): String {
        return String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8)
            .replace("@#id/", "@+id/")
    }

    fun generateAndroidProject(
        context: Context,
        treeUri: Uri,
        appName: String,
        packageName: String
    ): DocumentFile? {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return null
        val pkgPath = packageName.replace('.', '/')

        val settingsGradle = """
            pluginManagement {
                repositories {
                    google()
                    mavenCentral()
                    gradlePluginPortal()
                }
            }
            dependencyResolutionManagement {
                repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
                repositories {
                    google()
                    mavenCentral()
                }
            }
            rootProject.name = "$appName"
            include(":app")
        """.trimIndent() + "\n"

        val rootBuildGradle = """
            plugins {
                id("com.android.application") version "8.2.2" apply false
                id("org.jetbrains.kotlin.android") version "1.9.22" apply false
            }
        """.trimIndent() + "\n"

        val gradleProps = """
            org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8
            android.useAndroidX=true
            kotlin.code.style=official
        """.trimIndent() + "\n"

        val appBuildGradle = """
            plugins {
                id("com.android.application")
                id("org.jetbrains.kotlin.android")
            }

            android {
                namespace = "$packageName"
                compileSdk = 34

                defaultConfig {
                    applicationId = "$packageName"
                    minSdk = 24
                    targetSdk = 34
                    versionCode = 1
                    versionName = "1.0"
                }

                buildTypes {
                    release {
                        isMinifyEnabled = false
                    }
                }
                compileOptions {
                    sourceCompatibility = JavaVersion.VERSION_17
                    targetCompatibility = JavaVersion.VERSION_17
                }
                kotlinOptions {
                    jvmTarget = "17"
                }
            }

            dependencies {
                implementation("androidx.core:core-ktx:1.12.0")
                implementation("androidx.appcompat:appcompat:1.6.1")
                implementation("com.google.android.material:material:1.11.0")
            }
        """.trimIndent() + "\n"

        val mainActivityKt = """
            package $packageName

            import android.os.Bundle
            import androidx.appcompat.app.AppCompatActivity

            class MainActivity : AppCompatActivity() {
                override fun onCreate(savedInstanceState: Bundle?) {
                    super.onCreate(savedInstanceState)
                    setContentView(R.layout.activity_main)
                }
            }
        """.trimIndent() + "\n"

        val workflowYml = """
            name: Build Android APK
            on:
              push:
                branches: [ main ]
              workflow_dispatch:
            jobs:
              build:
                runs-on: ubuntu-latest
                steps:
                  - uses: actions/checkout@v4
                  - name: Set up JDK 17
                    uses: actions/setup-java@v4
                    with:
                      java-version: '17'
                      distribution: 'temurin'
                  - name: Setup Gradle
                    uses: gradle/actions/setup-gradle@v4
                    with:
                      gradle-version: "8.5"
                  - name: Build Debug APK
                    run: gradle assembleDebug
                  - name: Upload APK
                    uses: actions/upload-artifact@v4
                    with:
                      name: $appName-debug
                      path: app/build/outputs/apk/debug/app-debug.apk
        """.trimIndent() + "\n"

        val manifestXml = decodeB64(MANIFEST_B64).replace("HelloWorld", appName)
        val layoutXml = decodeB64(ACTIVITY_MAIN_B64)

        writeFile(context, root, "settings.gradle.kts", settingsGradle)
        writeFile(context, root, "build.gradle.kts", rootBuildGradle)
        writeFile(context, root, "gradle.properties", gradleProps)
        writeFile(context, root, "app/build.gradle.kts", appBuildGradle)
        writeFile(context, root, "app/src/main/AndroidManifest.xml", manifestXml)
        writeFile(context, root, "app/src/main/res/layout/activity_main.xml", layoutXml)
        writeFile(context, root, "app/src/main/java/$pkgPath/MainActivity.kt", mainActivityKt)
        writeFile(context, root, ".github/workflows/build.yml", workflowYml)

        return root
    }

    private fun writeFile(context: Context, root: DocumentFile, relativePath: String, content: String) {
        val parts = relativePath.split("/")
        var current = root
        for (i in 0 until parts.size - 1) {
            val dirName = parts[i]
            current = current.findFile(dirName) ?: current.createDirectory(dirName) ?: return
        }
        val fileName = parts.last()
        current.findFile(fileName)?.delete()
        val file = current.createFile("application/octet-stream", fileName) ?: return
        context.contentResolver.openOutputStream(file.uri)?.bufferedWriter()?.use {
            it.write(content)
        }
    }
}
