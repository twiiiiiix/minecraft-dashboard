import org.jetbrains.intellij.platform.gradle.TestFrameworkType

plugins {
    id("org.jetbrains.kotlin.jvm") version "2.4.20"
    id("org.jetbrains.intellij.platform") version "2.20.1"
}

group = "dev.mcdashboard"
version = "1.0.1"

repositories {
    mavenCentral()
    intellijPlatform {
        defaultRepositories()
    }
}

dependencies {
    intellijPlatform {
        val localPath = providers.gradleProperty("platformLocalPath")
        if (localPath.isPresent && file(localPath.get()).exists()) {
            local(localPath)
        } else {
            intellijIdea(providers.gradleProperty("platformVersion"))
        }
        // Plugin Gradle intégré à IntelliJ : modèle des projets Gradle et exécution des tâches.
        bundledPlugin("com.intellij.gradle")
        testFramework(TestFrameworkType.Platform)
    }
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.opentest4j:opentest4j:1.3.0")
}

kotlin {
    jvmToolchain(25)
    compilerOptions {
        // Pas de méthodes relais générées pour les méthodes par défaut des interfaces de la plateforme
        // (sinon le Plugin Verifier signale des usages d'API dépréciées / expérimentales jamais appelées).
        jvmDefault.set(org.jetbrains.kotlin.gradle.dsl.JvmDefaultMode.NO_COMPATIBILITY)
    }
}

intellijPlatform {
    buildSearchableOptions = false
    pluginConfiguration {
        ideaVersion {
            sinceBuild = providers.gradleProperty("pluginSinceBuild")
            untilBuild = provider { null }
        }
        changeNotes = """
            <ul>
              <li>Every Gradle task is shown: one section per Gradle group, nothing hidden.</li>
              <li>Pin tasks with the star button; pinned tasks stay on top.</li>
              <li>Run, debug, stop, rerun and open logs from each card.</li>
              <li>1.0.1: no internal, deprecated or experimental IntelliJ API usage left.</li>
            </ul>
        """.trimIndent()
    }

    // Publication sur le JetBrains Marketplace : secrets lus dans les variables d'environnement,
    // jamais écrits dans le dépôt. Voir le README, section « Publier sur le Marketplace ».
    signing {
        certificateChain = providers.environmentVariable("CERTIFICATE_CHAIN")
        privateKey = providers.environmentVariable("PRIVATE_KEY")
        password = providers.environmentVariable("PRIVATE_KEY_PASSWORD")
    }
    publishing {
        token = providers.environmentVariable("PUBLISH_TOKEN")
    }

    // `./gradlew verifyPlugin` : vérifie la compatibilité avec les IDE recommandés (téléchargement de plusieurs IDE).
    pluginVerification {
        ides {
            // -PverifyLocal : vérifie seulement contre l'IDE local (aucun téléchargement d'IDE).
            if (providers.gradleProperty("verifyLocal").isPresent) {
                local(providers.gradleProperty("platformLocalPath"))
            } else {
                recommended()
            }
        }
    }
}

tasks {
    runIde {
        // Ouvre un projet Gradle dans la sandbox si -PsandboxProject=<chemin> est fourni.
        providers.gradleProperty("sandboxProject").orNull?.let { args(listOf(it)) }
        jvmArgs("-Xmx2g")
    }
}
