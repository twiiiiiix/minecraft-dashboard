package fr.uc.mcdashboard

import com.intellij.openapi.externalSystem.model.DataNode
import com.intellij.openapi.externalSystem.model.ProjectKeys
import com.intellij.openapi.externalSystem.model.project.ModuleData
import com.intellij.openapi.externalSystem.model.project.ProjectData
import com.intellij.openapi.externalSystem.model.task.TaskData
import com.intellij.openapi.externalSystem.service.project.manage.ProjectDataImportListener
import com.intellij.openapi.externalSystem.util.ExternalSystemApiUtil
import com.intellij.testFramework.PlatformTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import fr.uc.mcdashboard.gradle.GradleTaskProvider
import fr.uc.mcdashboard.gradle.TaskClassifier
import org.jetbrains.plugins.gradle.util.GradleConstants
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

class GradleTaskProviderTest : BasePlatformTestCase() {

    private val system = GradleConstants.SYSTEM_ID

    /** Construit un modèle Gradle équivalent à celui qu'IntelliJ produit après une synchronisation. */
    private fun gradleProject(rootPath: String, name: String, modules: Map<String, List<String>>, rootTasks: List<String>): DataNode<ProjectData> {
        val project = DataNode(ProjectKeys.PROJECT, ProjectData(system, name, rootPath, rootPath), null)
        val rootModule = project.createChild(ProjectKeys.MODULE, ModuleData(":", system, "JAVA_MODULE", name, rootPath, rootPath))
        rootTasks.forEach { task -> rootModule.createChild(ProjectKeys.TASK, TaskData(system, task, rootPath, "desc $task")) }
        for ((module, tasks) in modules) {
            val path = "$rootPath/$module"
            val node = project.createChild(ProjectKeys.MODULE, ModuleData(":$module", system, "JAVA_MODULE", module, path, path))
            tasks.forEach { task ->
                node.createChild(ProjectKeys.TASK, TaskData(system, task, path, null).also { it.group = groupOf(task) })
            }
        }
        return project
    }

    private fun groupOf(task: String) = when {
        task.startsWith("run") -> "fabric"
        task == "test" || task == "check" -> "verification"
        task in setOf("build", "assemble", "clean", "jar", "remapJar") -> "build"
        task == "deployLocal" -> "uc"
        else -> "other"
    }

    fun testMultiModuleTasksAreMergedWithoutDuplicates() {
        val tasks = GradleTaskProvider.extractTasks(
            listOf(
                gradleProject(
                    "E:/DEV/UC-GTS", "UC-GTS",
                    mapOf(
                        "common" to listOf("build", "clean", "jar", "test"),
                        "client" to listOf("build", "clean", "jar", "remapJar", "runClient", "runDatagen", "test"),
                        "server" to listOf("build", "clean", "jar", "runServer", "deployLocal"),
                    ),
                    rootTasks = listOf("build", "clean", "tasks"),
                ),
            ),
        )
        val names = tasks.map { it.name }
        assertEquals("aucun doublon", names.toSet().size, names.size)
        assertContainsElements(names, "build", "clean", "jar", "remapJar", "runClient", "runServer", "runDatagen", "test", "deployLocal", "tasks")

        val build = tasks.single { it.name == "build" }
        assertEquals(4, build.variants.size)
        assertTrue("le projet racine vient en premier", build.variants.first().isRoot)
        assertEquals(listOf("UC-GTS", ":client", ":common", ":server"), build.variants.map { it.moduleLabel })

        val runClient = tasks.single { it.name == "runClient" }
        assertEquals(listOf(":client"), runClient.variants.map { it.moduleLabel })
        assertEquals("E:/DEV/UC-GTS/client", runClient.variants.single().externalProjectPath)
        assertEquals(TaskClassifier.MINECRAFT, TaskClassifier.classify(runClient.name, runClient.group, runClient.isTest))

        // Tâche personnalisée : détectée et rangée dans la carte automatique de son groupe Gradle.
        val deploy = tasks.single { it.name == "deployLocal" }
        assertEquals("group:uc", TaskClassifier.classify(deploy.name, deploy.group, deploy.isTest))
    }

    fun testQualifiedTaskNamesAndCompositeBuilds() {
        val main = gradleProject("/ws/mod", "mod", mapOf("fabric" to listOf(":fabric:runClient")), listOf("build"))
        val included = gradleProject("/ws/lib", "lib", emptyMap(), listOf("build", "publishToMavenLocal"))
        val tasks = GradleTaskProvider.extractTasks(listOf(main, included))
        val build = tasks.single { it.name == "build" }
        assertEquals(setOf("/ws/mod", "/ws/lib"), build.variants.map { it.externalProjectPath }.toSet())
        val runClient = tasks.single { it.name == "runClient" }
        assertEquals(":fabric:runClient", runClient.variants.single().gradleTaskName)
    }

    fun testQualifiedSubprojectTasksUnderRootGetTheirModuleLabel() {
        // Forme réellement observée dans IntelliJ 2026.3 : tâches des sous-projets sous le module racine.
        val project = gradleProject("/ws/demo", "demo", mapOf("client" to listOf("runClient")), listOf(":client:runClient", ":server:runServer"))
        val rootModule = ExternalSystemApiUtil.findAll(project, ProjectKeys.MODULE).first { it.data.id == ":" }
        rootModule.createChild(ProjectKeys.TASK, TaskData(system, "runClient", "/ws/demo", null).also { it.isInherited = true })

        val tasks = GradleTaskProvider.extractTasks(listOf(project))
        val runClient = tasks.single { it.name == "runClient" }
        assertEquals("un seul :client malgré les deux nœuds", 1, runClient.variants.count { it.moduleLabel == ":client" })
        assertEquals(TaskClassifier.MINECRAFT, TaskClassifier.classify(runClient.name, "fabric", false))
        assertEquals(":client", TaskClassifier.preferredVariant(runClient, TaskClassifier.MINECRAFT).moduleLabel)
        val runServer = tasks.single { it.name == "runServer" }
        assertEquals(":server", runServer.variants.single().moduleLabel)
        assertFalse(runServer.variants.single().isRoot)
    }

    fun testIgnoredNodesAreSkipped() {
        val project = gradleProject("/ws/p", "p", mapOf("a" to listOf("hidden")), listOf("build"))
        com.intellij.openapi.externalSystem.util.ExternalSystemApiUtil.findAllRecursively(project, ProjectKeys.TASK)
            .filter { it.data.name == "hidden" }
            .forEach { it.isIgnored = true }
        assertFalse(GradleTaskProvider.extractTasks(listOf(project)).any { it.name == "hidden" })
    }

    fun testTasksAreReloadedAfterGradleSync() {
        val provider = GradleTaskProvider.getInstance(project)
        var model: List<DataNode<ProjectData>> = emptyList()
        provider.dataSource = { model }
        provider.linkedCheck = { true }
        waitFor(provider.reload())
        assertTrue(provider.tasks.isEmpty())

        var notified = 0
        provider.addListener(testRootDisposable) { notified++ }

        // La synchronisation se termine avec un nouveau modèle contenant runClient.
        model = listOf(gradleProject("/ws/p", "p", mapOf("client" to listOf("runClient")), listOf("build")))
        project.messageBus.syncPublisher(ProjectDataImportListener.TOPIC).onImportStarted("/ws/p")
        assertEquals(GradleTaskProvider.SyncState.SYNCING, provider.syncState)
        project.messageBus.syncPublisher(ProjectDataImportListener.TOPIC).onImportFinished("/ws/p")

        waitUntil { provider.tasks.any { it.name == "runClient" } }
        assertEquals(GradleTaskProvider.SyncState.SYNCED, provider.syncState)
        assertTrue("les écouteurs de l'interface sont prévenus", notified > 0)

        // Une seconde synchronisation qui retire une tâche met la liste à jour.
        model = listOf(gradleProject("/ws/p", "p", emptyMap(), listOf("build")))
        project.messageBus.syncPublisher(ProjectDataImportListener.TOPIC).onImportFinished("/ws/p")
        waitUntil { provider.tasks.none { it.name == "runClient" } }
        assertEquals(listOf("build"), provider.tasks.map { it.name })
    }

    private fun waitFor(future: Future<*>) = waitUntil { future.isDone }

    private fun waitUntil(condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!condition()) {
            if (System.nanoTime() > deadline) fail("délai dépassé")
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue()
            Thread.sleep(10)
        }
    }
}
