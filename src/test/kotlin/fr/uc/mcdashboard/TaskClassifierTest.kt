package fr.uc.mcdashboard

import fr.uc.mcdashboard.gradle.TaskClassifier
import fr.uc.mcdashboard.gradle.TaskClassifier.BUILD
import fr.uc.mcdashboard.gradle.TaskClassifier.DATAGEN
import fr.uc.mcdashboard.gradle.TaskClassifier.MINECRAFT
import fr.uc.mcdashboard.gradle.TaskClassifier.OTHER
import fr.uc.mcdashboard.gradle.TaskClassifier.TESTING
import fr.uc.mcdashboard.model.DashboardTask
import fr.uc.mcdashboard.model.TaskVariant
import org.junit.Assert.assertEquals
import org.junit.Test

class TaskClassifierTest {

    private fun classify(name: String, group: String? = null, isTest: Boolean = false) =
        TaskClassifier.classify(name, group, isTest)

    @Test
    fun fabricLoomTasks() {
        assertEquals(MINECRAFT, classify("runClient", "fabric"))
        assertEquals(MINECRAFT, classify("runServer", "fabric"))
        assertEquals(MINECRAFT, classify("runGameTest", "fabric"))
        assertEquals(DATAGEN, classify("runDatagen", "fabric"))
        assertEquals(BUILD, classify("remapJar", "fabric"))
        assertEquals(OTHER, classify("genSources", "fabric"))
    }

    @Test
    fun forgeAndNeoGradleTasks() {
        assertEquals(MINECRAFT, classify("runClient", "forgegradle runs"))
        assertEquals(MINECRAFT, classify("runGameTestServer", "forgegradle runs"))
        assertEquals(DATAGEN, classify("runData", "forgegradle runs"))
        assertEquals(BUILD, classify("reobfJar", "forgegradle"))
        assertEquals(MINECRAFT, classify("runClient", "NeoGradle runs"))
        assertEquals(DATAGEN, classify("runClientData", "neogradle runs"))
        // Tâche « run » personnalisée regroupée par un plugin Minecraft.
        assertEquals(MINECRAFT, classify("runJunit", "neogradle runs"))
    }

    @Test
    fun plainJavaProject() {
        assertEquals(BUILD, classify("build", "build"))
        assertEquals(BUILD, classify("assemble", "build"))
        assertEquals(BUILD, classify("clean", "build"))
        assertEquals(BUILD, classify("jar", "build"))
        assertEquals(TESTING, classify("test", "verification", isTest = true))
        assertEquals(TESTING, classify("check", "verification"))
        assertEquals(TESTING, classify("integrationTest", null, isTest = true))
        assertEquals(OTHER, classify("run", "application"))
        // Étapes intermédiaires : gardées hors de la carte Build.
        assertEquals(OTHER, classify("classes", "build"))
        assertEquals(OTHER, classify("buildNeeded", "build"))
        assertEquals(BUILD, classify("customJar", "build"))
        assertEquals(OTHER, classify("dependencies", "help"))
        assertEquals(OTHER, classify("deployToServer", "custom"))
    }

    @Test
    fun qualifiedNamesAreSimplified() {
        assertEquals("runClient", TaskClassifier.simpleName(":client:runClient"))
        assertEquals(MINECRAFT, classify(":client:runClient"))
    }

    @Test
    fun preferredOrderThenAlphabetical() {
        val names = listOf("zeta", "clean", "build", "alpha", "assemble", "runServer", "runClient")
        val sorted = names.map { task(it) }.sortedWith(TaskClassifier.taskComparator).map { it.name }
        assertEquals(listOf("runClient", "runServer", "build", "assemble", "clean", "alpha", "zeta"), sorted)
    }

    @Test
    fun frenchDescriptionsWinOverGradleOnes() {
        assertEquals("Lancer le jeu", TaskClassifier.displayDescription(task("runClient", "Runs the client")))
        assertEquals("Deploys things", TaskClassifier.displayDescription(task("deploy", "Deploys things")))
    }

    @Test
    fun preferredVariantForMinecraftLaunchAvoidsInheritedAggregate() {
        val root = TaskVariant("/p", "UC-GTS", "runClient", isRoot = true, isInherited = true)
        val client = TaskVariant("/p/client", ":client", ":client:runClient", isRoot = false, isInherited = false)
        val server = TaskVariant("/p/server", ":server", ":server:runClient", isRoot = false, isInherited = false)
        val t = DashboardTask("runClient", null, "fabric", false, listOf(root, client, server))
        assertEquals(client, TaskClassifier.preferredVariant(t, MINECRAFT))
    }

    @Test
    fun preferredVariantForBuildUsesRoot() {
        val root = TaskVariant("/p", "UC-GTS", "build", isRoot = true, isInherited = false)
        val client = TaskVariant("/p/client", ":client", ":client:build", isRoot = false, isInherited = false)
        val t = DashboardTask("build", null, "build", false, listOf(client, root))
        assertEquals(root, TaskClassifier.preferredVariant(t, BUILD))
    }

    @Test
    fun preferredVariantForSingleModuleTask() {
        val client = TaskVariant("/p/client", ":client", "runClient", isRoot = false, isInherited = false)
        val t = DashboardTask("runClient", null, null, false, listOf(client))
        assertEquals(client, TaskClassifier.preferredVariant(t, MINECRAFT))
    }

    private fun task(name: String, description: String? = null) =
        DashboardTask(name, description, null, false, listOf(TaskVariant("/p", "p", name, isRoot = true, isInherited = false)))
}
