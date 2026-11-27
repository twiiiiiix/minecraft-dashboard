package fr.uc.mcdashboard

import com.intellij.icons.AllIcons
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.actionSystem.Separator
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.project.DumbAwareToggleAction
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.content.ContentFactory
import fr.uc.mcdashboard.gradle.GradleTaskProvider
import fr.uc.mcdashboard.state.DashboardSettings
import fr.uc.mcdashboard.ui.CategoryCard
import fr.uc.mcdashboard.ui.DashboardPanel
import fr.uc.mcdashboard.ui.simpleAction

/** Crée la fenêtre « Minecraft Dashboard » et ses actions de barre de titre. */
class DashboardToolWindowFactory : ToolWindowFactory, DumbAware {

    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val panel = DashboardPanel(project)
        val content = ContentFactory.getInstance().createContent(panel, "", false)
        content.setDisposer(panel)
        toolWindow.contentManager.addContent(content)

        val settings = DashboardSettings.getInstance(project)
        val refresh = object : DumbAwareAction("Synchroniser Gradle", "Recharger les projets Gradle et leurs tâches", AllIcons.Actions.Refresh) {
            override fun actionPerformed(e: AnActionEvent) = GradleTaskProvider.getInstance(project).requestSync()
            override fun getActionUpdateThread() = ActionUpdateThread.BGT
        }
        val options = DefaultActionGroup("Options d'affichage", true).apply {
            templatePresentation.icon = AllIcons.General.GearPlain
            add(toggle("Mode compact", { settings.compactMode }) { settings.compactMode = it })
            add(toggle("Afficher les tâches techniques", { settings.showTechnicalTasks }) { settings.showTechnicalTasks = it })
            add(toggle("Masquer les catégories vides", { settings.hideEmptyCategories }) { settings.hideEmptyCategories = it })
            add(toggle("Notifications de fin de tâche", { settings.notifications }) { settings.notifications = it })
            add(Separator.getInstance())
            add(simpleAction("Nouvelle catégorie…", AllIcons.General.Add) { CategoryCard.promptNewCategory(project) })
            add(simpleAction("Réinitialiser la disposition") { settings.resetLayout() })
        }
        toolWindow.setTitleActions(listOf(refresh, options))
    }

    private fun toggle(text: String, get: () -> Boolean, set: (Boolean) -> Unit) = object : DumbAwareToggleAction(text) {
        override fun isSelected(e: AnActionEvent) = get()
        override fun setSelected(e: AnActionEvent, state: Boolean) = set(state)
        override fun getActionUpdateThread() = ActionUpdateThread.EDT
    }
}
