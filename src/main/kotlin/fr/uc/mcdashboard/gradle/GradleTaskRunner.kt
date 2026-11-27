package fr.uc.mcdashboard.gradle

import com.intellij.execution.ExecutorRegistry
import com.intellij.openapi.wm.ToolWindowId
import com.intellij.execution.executors.DefaultRunExecutor
import com.intellij.execution.ui.RunContentManager
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.externalSystem.importing.ImportSpecBuilder
import com.intellij.openapi.externalSystem.model.execution.ExternalSystemTaskExecutionSettings
import com.intellij.openapi.externalSystem.service.execution.ProgressExecutionMode
import com.intellij.openapi.externalSystem.task.TaskCallback
import com.intellij.openapi.externalSystem.util.ExternalSystemUtil
import com.intellij.openapi.externalSystem.util.task.TaskExecutionSpec
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindowManager
import fr.uc.mcdashboard.model.DashboardTask
import fr.uc.mcdashboard.model.TaskVariant
import fr.uc.mcdashboard.state.DashboardSettings
import fr.uc.mcdashboard.state.DashboardStateService
import fr.uc.mcdashboard.ui.DashboardNotifier
import org.jetbrains.plugins.gradle.util.GradleConstants

/**
 * Exécute les tâches via l'API officielle External System d'IntelliJ (même chemin que le panneau
 * Gradle natif : configuration d'exécution temporaire, console dans la fenêtre Run / Debug).
 * Aucune commande shell n'est lancée.
 */
@Service(Service.Level.PROJECT)
class GradleTaskRunner(private val project: Project) {

    private val state get() = DashboardStateService.getInstance(project)
    private val settings get() = DashboardSettings.getInstance(project)

    /** Catégorie effective : choix de l'utilisateur, sinon classement automatique. */
    fun categoryOf(task: DashboardTask): String =
        settings.categoryOverride(task.name) ?: TaskClassifier.classify(task.name, task.group, task.isTest)

    /** Module dans lequel la tâche sera exécutée. */
    fun variantOf(task: DashboardTask): TaskVariant {
        val chosen = settings.selectedVariantPath(task.name)
        return task.variants.firstOrNull { it.externalProjectPath == chosen }
            ?: TaskClassifier.preferredVariant(task, TaskClassifier.classify(task.name, task.group, task.isTest))
    }

    /** Lance la tâche (ou la débogue). Refuse un second lancement tant que la tâche tourne. */
    fun run(task: DashboardTask, debug: Boolean = false): Boolean {
        if (state.isActive(task.name)) {
            DashboardNotifier.notifyAlreadyRunning(project, task.name)
            showLogs(task.name)
            return false
        }
        val executorId = if (debug) ToolWindowId.DEBUG else DefaultRunExecutor.EXECUTOR_ID
        execute(task.name, variantOf(task), executorId)
        return true
    }

    fun execute(taskName: String, variant: TaskVariant, executorId: String) {
        val executionSettings = ExternalSystemTaskExecutionSettings().apply {
            externalProjectPath = variant.externalProjectPath
            taskNames = listOf(variant.gradleTaskName)
            externalSystemIdString = GradleConstants.SYSTEM_ID.id
        }
        val run = state.markStarting(taskName, variant, executorId)
        val spec = TaskExecutionSpec.create()
            .withProject(project)
            .withSystemId(GradleConstants.SYSTEM_ID)
            .withExecutorId(executorId)
            .withSettings(executionSettings)
            .withProgressExecutionMode(ProgressExecutionMode.IN_BACKGROUND_ASYNC)
            .withActivateToolWindowBeforeRun(true)
            .withCallback(object : TaskCallback {
                override fun onSuccess() = state.onCallback(run, true)
                override fun onFailure() = state.onCallback(run, false)
            })
            .build()
        ExternalSystemUtil.runTask(spec)
    }

    fun stop(taskName: String) {
        state.requestStop(taskName)
    }

    /** Relance : arrête l'exécution en cours puis relance, ou relance la dernière exécution terminée. */
    fun rerun(taskName: String) {
        if (state.requestRestart(taskName)) return
        val last = state.runFor(taskName)
        if (last != null && last.status.isActive) {
            showLogs(taskName)
            return
        }
        relaunch(taskName, last?.variant, last?.executorId ?: DefaultRunExecutor.EXECUTOR_ID)
    }

    /** Relance avec la même variante, ou celle par défaut si la tâche avait été lancée hors du tableau de bord. */
    fun relaunch(taskName: String, variant: TaskVariant?, executorId: String) {
        val target = variant
            ?: GradleTaskProvider.getInstance(project).tasks.firstOrNull { it.name == taskName }?.let(::variantOf)
            ?: return
        execute(taskName, target, executorId)
    }

    /** Affiche la console de la dernière exécution de la tâche (fenêtre Run ou Debug). */
    fun showLogs(taskName: String) {
        val run = state.runFor(taskName)
        val handler = run?.handler
        val contentManager = RunContentManager.getInstance(project)
        val descriptors = contentManager.allDescriptors
        // Console de cette exécution, sinon la plus récente dont le titre cite la tâche (ex. « demo [:client:runClient] »).
        val descriptor = handler?.let { h -> descriptors.firstOrNull { it.processHandler === h } }
            ?: descriptors.lastOrNull { d -> d.displayName?.let { it.contains(":$taskName]") || it.contains("[$taskName]") } == true }
        if (descriptor != null) {
            val executor = run?.let { ExecutorRegistry.getInstance().getExecutorById(it.executorId) }
            val toolWindow = contentManager.getToolWindowByDescriptor(descriptor)
            if (toolWindow != null) {
                toolWindow.activate { contentManager.selectRunContent(descriptor) }
            } else if (executor != null) {
                contentManager.toFrontRunContent(executor, descriptor)
            }
            return
        }
        val id = if (run?.isDebug == true) ToolWindowId.DEBUG else ToolWindowId.RUN
        ToolWindowManager.getInstance(project).getToolWindow(id)?.activate(null)
    }

    /** Synchronisation Gradle de tous les projets liés (en arrière-plan). */
    fun syncProjects() {
        ExternalSystemUtil.refreshProjects(
            ImportSpecBuilder(project, GradleConstants.SYSTEM_ID).use(ProgressExecutionMode.IN_BACKGROUND_ASYNC),
        )
    }

    companion object {
        fun getInstance(project: Project): GradleTaskRunner = project.service()
    }
}
