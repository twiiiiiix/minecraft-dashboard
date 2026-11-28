package dev.mcdashboard.state

import com.intellij.openapi.Disposable
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.StoragePathMacros
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.util.containers.ContainerUtil
import com.intellij.util.xmlb.annotations.Tag
import dev.mcdashboard.gradle.TaskClassifier
import dev.mcdashboard.model.CategoryDef
import java.util.UUID

/**
 * Préférences du tableau de bord, sauvegardées par projet dans le fichier d'espace de travail
 * (`.idea/workspace.xml`) : elles survivent aux redémarrages sans être partagées via Git.
 * État simple sérialisé en XML par la plateforme, qui détecte elle-même les changements à l'enregistrement.
 */
@Service(Service.Level.PROJECT)
@State(name = "MinecraftDashboardSettings", storages = [Storage(StoragePathMacros.WORKSPACE_FILE)])
class DashboardSettings : PersistentStateComponent<DashboardSettings.SettingsState> {

    class SettingsState {
        /** Catégorie → repliée (true) / dépliée (false). Absente : valeur par défaut. */
        var collapsed: MutableMap<String, Boolean> = LinkedHashMap()
        var favorites: MutableSet<String> = LinkedHashSet()
        /** Tâche → catégorie choisie par l'utilisateur. */
        var taskCategory: MutableMap<String, String> = LinkedHashMap()
        /** Tâche → dossier du module Gradle choisi pour l'exécuter. */
        var selectedVariant: MutableMap<String, String> = LinkedHashMap()
        var customCategories: MutableList<CustomCategory> = ArrayList()
        var hideEmptyCategories: Boolean = true
        var compactMode: Boolean = false
        var notifications: Boolean = true
    }

    @Tag("category")
    class CustomCategory {
        var id: String? = null
        var title: String? = null
    }

    private var current = SettingsState()

    override fun getState(): SettingsState = current

    override fun loadState(state: SettingsState) {
        current = state
    }

    private val listeners = ContainerUtil.createLockFreeCopyOnWriteList<() -> Unit>()

    fun addListener(parent: Disposable, listener: () -> Unit) {
        listeners.add(listener)
        Disposer.register(parent) { listeners.remove(listener) }
    }

    private fun changed() {
        listeners.forEach { it() }
    }

    // --- Repli / dépli ---------------------------------------------------------------

    fun isCollapsed(categoryId: String): Boolean =
        state.collapsed[categoryId] ?: (categoryId == TaskClassifier.OTHER)

    fun setCollapsed(categoryId: String, value: Boolean) {
        state.collapsed[categoryId] = value
        changed()
    }

    // --- Tâches épinglées (favoris) ------------------------------------------------------

    fun isFavorite(task: String): Boolean = task in state.favorites

    fun toggleFavorite(task: String) {
        if (!state.favorites.remove(task)) state.favorites.add(task)
        changed()
    }

    // --- Déplacement de tâches -------------------------------------------------------------

    fun categoryOverride(task: String): String? =
        state.taskCategory[task]?.takeIf {
            it in TaskClassifier.BUILTIN_IDS || it.startsWith(TaskClassifier.GROUP_PREFIX) || customCategory(it) != null
        }

    /** Déplace une tâche vers une catégorie ; `null` la remet dans sa catégorie automatique. */
    fun moveTask(task: String, categoryId: String?) {
        if (categoryId == null) state.taskCategory.remove(task) else state.taskCategory[task] = categoryId
        changed()
    }

    // --- Catégories personnalisées --------------------------------------------------------

    fun customCategories(): List<CategoryDef> = state.customCategories.mapNotNull { c ->
        val id = c.id ?: return@mapNotNull null
        CategoryDef(id, c.title ?: id, "Catégorie personnalisée", builtin = false)
    }

    private fun customCategory(id: String): CustomCategory? = state.customCategories.firstOrNull { it.id == id }

    fun addCategory(title: String): String {
        val id = "custom-" + UUID.randomUUID().toString().substring(0, 8)
        state.customCategories.add(CustomCategory().also { it.id = id; it.title = title.trim() })
        changed()
        return id
    }

    fun renameCategory(id: String, title: String) {
        customCategory(id)?.title = title.trim()
        changed()
    }

    fun removeCategory(id: String) {
        state.customCategories.removeIf { it.id == id }
        state.taskCategory.entries.removeIf { it.value == id }
        state.collapsed.remove(id)
        changed()
    }

    // --- Module ciblé -------------------------------------------------------------------

    fun selectedVariantPath(task: String): String? = state.selectedVariant[task]

    fun selectVariant(task: String, externalProjectPath: String) {
        state.selectedVariant[task] = externalProjectPath
        changed()
    }

    // --- Options d'affichage -----------------------------------------------------------------

    var hideEmptyCategories: Boolean
        get() = state.hideEmptyCategories
        set(value) { state.hideEmptyCategories = value; changed() }

    var compactMode: Boolean
        get() = state.compactMode
        set(value) { state.compactMode = value; changed() }

    var notifications: Boolean
        get() = state.notifications
        set(value) { state.notifications = value; changed() }

    /** Remet la disposition par défaut (garde les favoris). */
    fun resetLayout() {
        state.collapsed.clear()
        state.taskCategory.clear()
        state.customCategories.clear()
        state.selectedVariant.clear()
        changed()
    }

    companion object {
        fun getInstance(project: Project): DashboardSettings = project.service()
    }
}
