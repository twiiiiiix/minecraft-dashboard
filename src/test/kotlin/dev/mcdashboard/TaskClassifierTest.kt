package dev.mcdashboard

import dev.mcdashboard.gradle.TaskClassifier
import dev.mcdashboard.gradle.TaskClassifier.BUILD
import dev.mcdashboard.gradle.TaskClassifier.DATAGEN
import dev.mcdashboard.gradle.TaskClassifier.MINECRAFT
import dev.mcdashboard.gradle.TaskClassifier.OTHER
import dev.mcdashboard.gradle.TaskClassifier.TESTING
import dev.mcdashboard.model.DashboardTask
import dev.mcdashboard.model.TaskVariant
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
        // Le reste suit le groupe déclaré par Loom.
        assertEquals("group:fabric", classify("genSources", "fabric"))
        assertEquals("group:loom", classify("downloadAssets", "loom"))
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
        assertEquals("group:application", classify("run", "application"))
        // Tout le groupe « build » de Gradle va dans Build : rien n'est masqué.
        assertEquals(BUILD, classify("classes", "build"))
        assertEquals(BUILD, classify("buildNeeded", "build"))
        // Tâches sans groupe : « Autres tâches », comme dans le panneau Gradle natif.
        assertEquals(OTHER, classify("compileJava", null))
        assertEquals(OTHER, classify("compileJava", "other"))
        assertEquals("group:publishing", classify("publishToMavenLocal", "publishing"))
        assertEquals("group:help", classify("dependencies", "help"))
        assertEquals("group:ide", classify("idea", "ide"))
        // Groupe inventé par l'utilisateur : une section créée automatiquement.
        assertEquals("group:deploy", classify("deployToServer", "Deploy"))
    }

    @Test
    fun automaticGroupCategoriesHaveReadableTitles() {
        assertEquals("Mon Deploy", TaskClassifier.definitionFor("group:mon-deploy")!!.title)
        assertEquals("Publication", TaskClassifier.definitionFor("group:publishing")!!.title)
        assertEquals("Aide Gradle", TaskClassifier.definitionFor("group:help")!!.title)
        assertEquals("Autres tâches", TaskClassifier.definitionFor(OTHER)!!.title)
        assertEquals(null, TaskClassifier.definitionFor("inconnu"))
    }

    @Test
    fun groupSectionsOrder() {
        val ids = listOf("group:help", "group:deploy", "group:loom", "group:publishing", "group:fabric", "group:alpha")
        val sorted = ids.sortedWith(compareBy({ TaskClassifier.groupOrder(it).first }, { TaskClassifier.groupOrder(it).second }))
        // Plugins Minecraft d'abord, puis groupes du projet, puis groupes standard de Gradle.
        assertEquals(listOf("group:fabric", "group:loom", "group:alpha", "group:deploy", "group:publishing", "group:help"), sorted)
        assertEquals(true, TaskClassifier.isPrimary(BUILD))
        assertEquals(false, TaskClassifier.isPrimary("group:loom"))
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
        val root = TaskVariant("/p", "my-mod", "runClient", isRoot = true, isInherited = true)
        val client = TaskVariant("/p/client", ":client", ":client:runClient", isRoot = false, isInherited = false)
        val server = TaskVariant("/p/server", ":server", ":server:runClient", isRoot = false, isInherited = false)
        val t = DashboardTask("runClient", null, "fabric", false, listOf(root, client, server))
        assertEquals(client, TaskClassifier.preferredVariant(t, MINECRAFT))
    }

    @Test
    fun preferredVariantForBuildUsesRoot() {
        val root = TaskVariant("/p", "my-mod", "build", isRoot = true, isInherited = false)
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
