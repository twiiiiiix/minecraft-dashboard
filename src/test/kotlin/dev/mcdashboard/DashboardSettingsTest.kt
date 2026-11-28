package dev.mcdashboard

import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.util.xmlb.XmlSerializer
import dev.mcdashboard.gradle.TaskClassifier
import dev.mcdashboard.state.DashboardSettings
import com.intellij.openapi.util.JDOMUtil

class DashboardSettingsTest : BasePlatformTestCase() {

    /** Simule un redémarrage : état sérialisé en XML (comme dans workspace.xml) puis rechargé. */
    private fun restart(settings: DashboardSettings): DashboardSettings {
        val element = XmlSerializer.serialize(settings.state)
        val xml = JDOMUtil.write(element)
        assertTrue("l'état est bien sérialisé : $xml", xml.contains("runClient"))
        val restored = XmlSerializer.deserialize(element, DashboardSettings.SettingsState::class.java)
        return DashboardSettings().also { it.loadState(restored) }
    }

    fun testDefaults() {
        val settings = DashboardSettings()
        assertTrue(settings.isCollapsed(TaskClassifier.OTHER))
        assertFalse(settings.isCollapsed("group:loom"))
        assertFalse(settings.isCollapsed(TaskClassifier.MINECRAFT))
        assertTrue(settings.hideEmptyCategories)
        assertFalse(settings.compactMode)
        assertTrue(settings.notifications)
    }

    fun testPreferencesSurviveRestart() {
        val settings = DashboardSettings()
        settings.setCollapsed(TaskClassifier.BUILD, true)
        settings.setCollapsed(TaskClassifier.OTHER, false)
        settings.setCollapsed("group:help", true)
        settings.moveTask("runData", "group:deploy")
        settings.toggleFavorite("runClient")
        settings.compactMode = true
        settings.hideEmptyCategories = false
        settings.notifications = false
        val custom = settings.addCategory("Déploiement")
        settings.moveTask("deployLocal", custom)
        settings.moveTask("genSources", TaskClassifier.MINECRAFT)
        settings.selectVariant("runClient", "/work/my-mod/client")

        val reloaded = restart(settings)
        assertTrue(reloaded.isCollapsed(TaskClassifier.BUILD))
        assertFalse(reloaded.isCollapsed(TaskClassifier.OTHER))
        assertTrue(reloaded.isCollapsed("group:help"))
        assertEquals("group:deploy", reloaded.categoryOverride("runData"))
        assertTrue(reloaded.isFavorite("runClient"))
        assertTrue(reloaded.compactMode)
        assertFalse(reloaded.hideEmptyCategories)
        assertFalse(reloaded.notifications)
        assertEquals(listOf("Déploiement"), reloaded.customCategories().map { it.title })
        assertEquals(custom, reloaded.categoryOverride("deployLocal"))
        assertEquals(TaskClassifier.MINECRAFT, reloaded.categoryOverride("genSources"))
        assertEquals("/work/my-mod/client", reloaded.selectedVariantPath("runClient"))
    }

    fun testRemovingCustomCategoryReturnsTasksToAutomaticCategory() {
        val settings = DashboardSettings()
        val id = settings.addCategory("Outils")
        settings.moveTask("deployLocal", id)
        settings.removeCategory(id)
        assertNull(settings.categoryOverride("deployLocal"))
        assertTrue(settings.customCategories().isEmpty())
    }

    fun testListenersAreNotifiedAndProjectServiceExists() {
        val settings = DashboardSettings.getInstance(project)
        var calls = 0
        settings.addListener(testRootDisposable) { calls++ }
        settings.toggleFavorite("build")
        settings.toggleFavorite("build")
        assertEquals(2, calls)
        assertFalse(settings.isFavorite("build"))
    }
}
