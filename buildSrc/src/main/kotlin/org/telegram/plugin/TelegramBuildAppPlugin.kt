/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package org.telegram.plugin

import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import com.android.build.api.variant.ApplicationVariant
import com.android.build.api.variant.FilterConfiguration
import com.android.build.gradle.internal.res.LinkApplicationAndroidResourcesTask
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.provider.Property
import org.gradle.kotlin.dsl.register
import org.telegram.tasks.GenerateStringResourceIdsAssetTask
import org.telegram.tasks.GenerateLottieMetadataAssetFileTask
import org.telegram.tasks.PrepareEmojiPackTask
import org.telegram.tasks.TelegramStringsTask

abstract class TelegramAppExtension {
    abstract val apkName: Property<String>
}

class TelegramBuildAppPlugin : Plugin<Project> {

    override fun apply(project: Project) {
        val telegramModule = project.project(":TMessagesProj")
        val androidComponents =
            project.extensions.findByType(ApplicationAndroidComponentsExtension::class.java)
                ?: error("Apply com.android.application before org.telegram.build-app-plugin")
        val telegramApp = project.extensions.create("telegramApp", TelegramAppExtension::class.java)

        androidComponents.beforeVariants { variant ->
            val flavors = variant.productFlavors.map { it.second }
            if (variant.buildType != "release" && "afat" !in flavors) {
                variant.enable = false
            }
        }

        androidComponents.onVariants { variant ->
            val baseVersionCode = project.extensions.getByType(ApplicationExtension::class.java)
                .defaultConfig.versionCode
                ?: error("defaultConfig.versionCode is not set in ${project.path}")
            val fgVer = project.findProperty("APP_VERSION_NAME_FINEGRAM")?.toString() ?: ""
            val tgVer = project.findProperty("APP_VERSION_NAME")?.toString() ?: ""
            (variant as ApplicationVariant).outputs.forEach { output ->
                output.versionCode.set(baseVersionCode * 10)
                if (telegramApp.apkName.isPresent) {
                    output.outputFileName.set(telegramApp.apkName)
                } else if (fgVer.isNotEmpty() && tgVer.isNotEmpty()) {
                    val abi = output.filters.find {
                        it.filterType == FilterConfiguration.FilterType.ABI
                    }?.identifier ?: "universal"
                    output.outputFileName.set("Finegram-${fgVer}-TG-${tgVer}-${abi}.apk")
                }
            }
        }

        androidComponents.onVariants { variant ->
            val suffix = variant.name.replaceFirstChar { it.uppercase() }

            val task = project.tasks.register<TelegramStringsTask>(
                "generate${suffix}TelegramStrings"
            ) {
                stringsXml.from(
                    telegramModule.fileTree("src/main/res/values") {
                        include("strings.xml", "fg_*.xml", "finegram_*.xml")
                    },
                    telegramModule.fileTree("src/main/res-finegram/values") {
                        include("fg_*.xml")
                        exclude("fg_background.xml", "fg_drawables.xml")
                    },
                    project.fileTree("src/main/res/values") {
                        include("strings.xml")
                    }
                )

                localizationFiles.from(
                    telegramModule.fileTree("src/main/res") {
                        include("values-*/strings.xml", "values-*/fg_*.xml", "values-*/finegram_*.xml")
                        exclude("values-night*/**")
                    },
                    telegramModule.fileTree("src/main/res-finegram") {
                        include("values-*/fg_*.xml")
                        exclude("values-night*/**")
                    },
                    project.fileTree("src/main/res") {
                        include("values-*/strings.xml")
                    }
                )

                stringsOutputDir.set(
                    project.layout.buildDirectory.dir(
                        "generated/telegramStrings/${variant.name}/res"
                    )
                )

                assetsOutputDir.set(
                    project.layout.buildDirectory.dir(
                        "generated/telegramStrings/${variant.name}/assets"
                    )
                )

                stableIdsFile.set(
                    project.layout.buildDirectory.file(
                        "generated/telegramStrings/${variant.name}/stable-ids.txt"
                    )
                )

                resourcePackageName.set((variant as ApplicationVariant).applicationId)
            }

            variant.sources.res?.addGeneratedSourceDirectory(
                task,
                TelegramStringsTask::stringsOutputDir
            )

            variant.sources.assets?.addGeneratedSourceDirectory(
                task,
                TelegramStringsTask::assetsOutputDir
            )

            (variant as ApplicationVariant).androidResources.aaptAdditionalParameters.addAll(
                task.flatMap { telegramStringsTask ->
                    telegramStringsTask.stableIdsFile.map { stableIdsFile ->
                        listOf(
                            "--stable-ids",
                            stableIdsFile.asFile.absolutePath
                        )
                    }
                }
            )

            project.tasks.withType(LinkApplicationAndroidResourcesTask::class.java).configureEach {
                if (name == "process${suffix}Resources") {
                    dependsOn(task)
                }
            }
        }

        androidComponents.onVariants { variant ->
            val suffix = variant.name.replaceFirstChar { it.uppercase() }
            val task = project.tasks.register<GenerateStringResourceIdsAssetTask>("generate${suffix}StringResourceIdsAsset") {
                runtimeSymbolList.set(variant.artifacts.get(SingleArtifact.RUNTIME_SYMBOL_LIST))
                outputDir.set(project.layout.buildDirectory.dir("generated/stringResourceIds/${variant.name}/assets"))
            }
            variant.sources.assets?.addGeneratedSourceDirectory(task, GenerateStringResourceIdsAssetTask::outputDir)

            val packEmoji = project.tasks.register<PrepareEmojiPackTask>("prepare${suffix}EmojiPack") {
                emojiPack.set(project.layout.projectDirectory.file("../TMessagesProj/src/main/assets/emoji.pack"))
                outputDir.set(project.layout.buildDirectory.dir("generated/emojiPack/${variant.name}/assets"))
            }
            variant.sources.assets?.addGeneratedSourceDirectory(packEmoji, PrepareEmojiPackTask::outputDir)
        }

        androidComponents.onVariants { variant ->
            val suffix = variant.name.replaceFirstChar { it.uppercase() }
            val lottieTask = project.tasks.register<GenerateLottieMetadataAssetFileTask>("generate${suffix}LottieMeta") {
                runtimeSymbolList.set(variant.artifacts.get(SingleArtifact.RUNTIME_SYMBOL_LIST))
                variant.sources.res?.all?.let {
                    rawResourceDirs.from(
                        telegramModule.fileTree("src/main/res") {
                            include("raw*/*.json")
                        },
                        project.fileTree("src/main/res") {
                            include("raw*/*.json")
                        }
                    )
                }
            }

            variant.sources.assets?.addGeneratedSourceDirectory(lottieTask, GenerateLottieMetadataAssetFileTask::outputDir)
        }
    }
}
