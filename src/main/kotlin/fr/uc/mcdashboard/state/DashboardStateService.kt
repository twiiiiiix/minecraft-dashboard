package fr.uc.mcdashboard.state

import com.intellij.execution.ExecutionListener
import com.intellij.execution.ExecutionManager
import com.intellij.openapi.wm.ToolWindowId
import com.intellij.execution.process.ProcessHandler
import com.intellij.execution.runners.ExecutionEnvironment
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.externalSystem.service.execution.ExternalSystemRunConfiguration
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.util.containers.ContainerUtil
import fr.uc.mcdashboard.gradle.GradleTaskRunner
import fr.uc.mcdashboard.gradle.TaskClassifier
import fr.uc.mcdashboard.model.TaskVariant
import fr.uc.mcdashboard.ui.DashboardNotifier
import org.jetbrains.plugins.gradle.util.GradleConstants

enum class RunStatus {
    STARTING, RUNNING, SUCCESS, FAILED, CANCELLED;

    val isActive: Boolean get() = this == STARTING || this == RUNNING
}

/** Une exécution (en cours ou terminée) d'une tâche du tableau de bord. */
class TaskRun(
    val taskName: String,
    val variant: TaskVariant?,
    val projectPath: String,
    val executorId: String,
) {
    var status: RunStatus = RunStatus.STARTING
        internal set
    val startedAt: Long = System.currentTimeMillis()
    var finishedAt: Long = 0
        internal set
    var handler: ProcessHandler? = null
        internal set
    internal var stopRequested = false
    internal var restartRequested = false

    val isDebug: Boolean get() = executorId == ToolWindowId.DEBUG
}

/**
 * État d'exécution des tâches pour la session (non persistant) : lancement, exécution, succès, échec.
 * Suit aussi les tâches Gradle lancées hors du tableau de bord (panneau Gradle natif, configurations
 * d'exécution) grâce à [ExecutionManager.EXECUTION_TOPIC]. Toutes les mutations ont lieu sur l'EDT.
 */
@Service(Service.Level.PROJECT)
class DashboardStateService(private val project: Project) : Disposable {

    private val runs = HashMap<String, TaskRun>()
    private val listeners = ContainerUtil.createLockFreeCopyOnWriteList<() -> Unit>()

    init {
        project.messageBus.connect(this).subscribe(ExecutionManager.EXECUTION_TOPIC, object : ExecutionListener {
            override fun processStarted(executorId: String, env: ExecutionEnvironment, handler: ProcessHandler) {
                val (path, names) = gradleTasksOf(env) ?: return
                names.forEach { onProcessStarted(it, path, executorId, handler) }
            }

            override fun processNotStarted(executorId: String, env: ExecutionEnvironment) {
                val (_, names) = gradleTasksOf(env) ?: return
                names.forEach { name -> runs[name]?.takeIf { it.handler == null }?.let { finish(it, RunStatus.FAILED) } }
            }

            override fun processTerminated(executorId: String, env: ExecutionEnvironment, handler: ProcessHandler, exitCode: Int) {
                val (_, names) = gradleTasksOf(env) ?: return
                names.forEach { name ->
                    val run = runs[name] ?: return@forEach
                    if (run.handler != null && run.handler !== handler) return@forEach
                    finish(run, terminalStatus(run, exitCode == 0))
                }
            }
        })
    }

    fun addListener(parent: Disposable, listener: () -> Unit) {
        listeners.add(listener)
        Disposer.register(parent) { listeners.remove(listener) }
    }

    fun runFor(taskName: String): TaskRun? = runs[taskName]

    fun activeRuns(): List<TaskRun> = runs.values.filter { it.status.isActive }

    /** Vrai si la tâche tourne déjà (protection contre les doubles lancements). */
    fun isActive(taskName: String): Boolean {
        val run = runs[taskName] ?: return false
        if (!run.status.isActive) return false
        // Garde-fou : un lancement jamais démarré ne bloque pas indéfiniment.
        val stale = run.status == RunStatus.STARTING && run.handler == null &&
            System.currentTimeMillis() - run.startedAt > STARTING_TIMEOUT_MS
        return !stale
    }

    fun markStarting(taskName: String, variant: TaskVariant, executorId: String): TaskRun {
        val run = TaskRun(taskName, variant, variant.externalProjectPath, executorId)
        runs[taskName] = run
        fireChanged()
        return run
    }

    /** Résultat rapporté par le callback de l'API External System (filet de sécurité). */
    fun onCallback(run: TaskRun, success: Boolean) = onEdt {
        if (runs[run.taskName] === run) finish(run, terminalStatus(run, success))
    }

    fun requestStop(taskName: String): Boolean {
        val run = runs[taskName] ?: return false
        val handler = run.handler ?: return false
        run.stopRequested = true
        handler.destroyProcess()
        return true
    }

    fun requestRestart(taskName: String): Boolean {
        val run = runs[taskName] ?: return false
        val handler = run.handler ?: return false
        if (!run.status.isActive) return false
        run.restartRequested = true
        run.stopRequested = true
        handler.destroyProcess()
        return true
    }

    private fun onProcessStarted(name: String, path: String, executorId: String, handler: ProcessHandler) {
        val existing = runs[name]
        val run = if (existing != null && existing.status == RunStatus.STARTING && existing.handler == null) {
            existing
        } else {
            // Lancement extérieur au tableau de bord (panneau Gradle, configuration d'exécution…).
            TaskRun(name, null, path, executorId).also { runs[name] = it }
        }
        run.handler = handler
        run.status = RunStatus.RUNNING
        fireChanged()
    }

    private fun terminalStatus(run: TaskRun, success: Boolean): RunStatus = when {
        run.stopRequested -> RunStatus.CANCELLED
        success -> RunStatus.SUCCESS
        else -> RunStatus.FAILED
    }

    private fun finish(run: TaskRun, status: RunStatus) {
        if (!run.status.isActive) return
        run.status = status
        run.finishedAt = System.currentTimeMillis()
        fireChanged()
        if (run.restartRequested) {
            GradleTaskRunner.getInstance(project).relaunch(run.taskName, run.variant, run.executorId)
            return
        }
        if (status != RunStatus.CANCELLED && DashboardSettings.getInstance(project).notifications) {
            DashboardNotifier.notifyFinished(project, run)
        }
    }

    private fun gradleTasksOf(env: ExecutionEnvironment): Pair<String, List<String>>? {
        val configuration = env.runProfile as? ExternalSystemRunConfiguration ?: return null
        val settings = configuration.settings
        if (settings.externalSystemId != GradleConstants.SYSTEM_ID) return null
        val names = settings.taskNames.filter { !it.startsWith("-") }.map(TaskClassifier::simpleName).distinct()
        if (names.isEmpty()) return null
        return (settings.externalProjectPath ?: "") to names
    }

    private fun fireChanged() {
        listeners.forEach { it() }
    }

    private fun onEdt(block: () -> Unit) {
        val app = ApplicationManager.getApplication()
        if (app.isDispatchThread) block() else app.invokeLater({ block() }, { project.isDisposed })
    }

    override fun dispose() {
        listeners.clear()
    }

    companion object {
        private const val STARTING_TIMEOUT_MS = 60_000L

        fun getInstance(project: Project): DashboardStateService = project.service()
    }
}
