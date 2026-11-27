package fr.uc.mcdashboard.gradle

import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.externalSystem.model.DataNode
import com.intellij.openapi.externalSystem.model.ProjectKeys
import com.intellij.openapi.externalSystem.model.project.ModuleData
import com.intellij.openapi.externalSystem.model.project.ProjectData
import com.intellij.openapi.externalSystem.model.task.ExternalSystemTaskId
import com.intellij.openapi.externalSystem.model.task.ExternalSystemTaskNotificationListener
import com.intellij.openapi.externalSystem.model.task.ExternalSystemTaskType
import com.intellij.openapi.externalSystem.model.task.TaskData
import com.intellij.openapi.externalSystem.service.notification.ExternalSystemProgressNotificationManager
import com.intellij.openapi.externalSystem.service.project.ProjectDataManager
import com.intellij.openapi.externalSystem.service.project.manage.ExternalProjectsManager
import com.intellij.openapi.externalSystem.service.project.manage.ProjectDataImportListener
import com.intellij.openapi.externalSystem.util.ExternalSystemApiUtil
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.util.containers.ContainerUtil
import fr.uc.mcdashboard.model.DashboardTask
import fr.uc.mcdashboard.model.TaskVariant
import org.jetbrains.plugins.gradle.settings.GradleSettings
import org.jetbrains.plugins.gradle.util.GradleConstants
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicLong

/**
 * Détecte les projets Gradle liés à l'IDE et leurs tâches (multi-modules, tâches personnalisées),
 * fusionne les doublons et s'actualise après chaque synchronisation Gradle.
 *
 * La lecture du modèle se fait sur un thread d'arrière-plan ; les écouteurs sont toujours appelés sur l'EDT.
 */
@Service(Service.Level.PROJECT)
class GradleTaskProvider(private val project: Project) : Disposable {

    enum class SyncState { UNKNOWN, NOT_LINKED, SYNCING, SYNCED, FAILED }

    @Volatile
    var tasks: List<DashboardTask> = emptyList()
        private set

    @Volatile
    var syncState: SyncState = SyncState.UNKNOWN
        private set

    @Volatile
    var loaded: Boolean = false
        private set

    /** Source du modèle Gradle ; remplaçable dans les tests. */
    @Volatile
    internal var dataSource: () -> Collection<DataNode<ProjectData>> = ::readGradleProjects

    /** Indique si un projet Gradle est lié ; remplaçable dans les tests. */
    @Volatile
    internal var linkedCheck: () -> Boolean = {
        GradleSettings.getInstance(project).linkedProjectsSettings.isNotEmpty()
    }

    private val listeners = ContainerUtil.createLockFreeCopyOnWriteList<() -> Unit>()
    private val generation = AtomicLong()
    private var syncing = false

    init {
        val connection = project.messageBus.connect(this)
        connection.subscribe(ProjectDataImportListener.TOPIC, object : ProjectDataImportListener {
            override fun onImportStarted(projectPath: String?) = onEdt { setSyncing(true) }
            override fun onImportFinished(projectPath: String?) = onEdt { setSyncing(false); reload() }
            override fun onImportFailed(projectPath: String?, t: Throwable) = onEdt { markFailed() }
        })
        ExternalSystemProgressNotificationManager.getInstance().addNotificationListener(
            object : ExternalSystemTaskNotificationListener {
                override fun onStart(projectPath: String, id: ExternalSystemTaskId) {
                    if (isOurSync(id)) onEdt { setSyncing(true) }
                }

                override fun onFailure(projectPath: String, id: ExternalSystemTaskId, exception: Exception) {
                    if (isOurSync(id)) onEdt { markFailed() }
                }

                override fun onCancel(projectPath: String, id: ExternalSystemTaskId) {
                    if (isOurSync(id)) onEdt { setSyncing(false); reload() }
                }
            },
            this,
        )
        if (!ApplicationManager.getApplication().isUnitTestMode) {
            // Le modèle mis en cache est rechargé de façon asynchrone à l'ouverture du projet.
            ExternalProjectsManager.getInstance(project).runWhenInitialized { reload() }
        }
    }

    private fun isOurSync(id: ExternalSystemTaskId): Boolean =
        id.type == ExternalSystemTaskType.RESOLVE_PROJECT &&
            id.projectSystemId == GradleConstants.SYSTEM_ID &&
            id.findProject() == project

    private var failed = false

    private fun setSyncing(value: Boolean) {
        syncing = value
        if (value) failed = false
        updateSyncState()
        fireChanged()
    }

    private fun markFailed() {
        syncing = false
        failed = true
        updateSyncState()
        fireChanged()
    }

    private fun updateSyncState() {
        syncState = when {
            syncing -> SyncState.SYNCING
            failed -> SyncState.FAILED
            tasks.isNotEmpty() -> SyncState.SYNCED
            !linkedCheck() -> SyncState.NOT_LINKED
            loaded -> SyncState.UNKNOWN
            else -> SyncState.UNKNOWN
        }
    }

    fun addListener(parent: Disposable, listener: () -> Unit) {
        listeners.add(listener)
        Disposer.register(parent) { listeners.remove(listener) }
    }

    /**
     * Relit le modèle Gradle en arrière-plan. Le futur se termine après la publication sur l'EDT.
     * Plusieurs appels rapprochés : seul le plus récent publie son résultat.
     */
    fun reload(): CompletableFuture<List<DashboardTask>> {
        val gen = generation.incrementAndGet()
        val result = CompletableFuture<List<DashboardTask>>()
        ApplicationManager.getApplication().executeOnPooledThread {
            val computed = try {
                extractTasks(dataSource())
            } catch (e: Throwable) {
                LOG.warn("Lecture des tâches Gradle impossible", e)
                null
            }
            val linked = runCatching { linkedCheck() }.getOrDefault(false)
            ApplicationManager.getApplication().invokeLater({
                if (computed != null && gen == generation.get()) {
                    tasks = computed
                    loaded = true
                    updateSyncState()
                    if (!linked && computed.isEmpty()) syncState = SyncState.NOT_LINKED
                    fireChanged()
                }
                result.complete(computed ?: tasks)
            }, { project.isDisposed })
        }
        return result
    }

    /** Lance une synchronisation Gradle (équivalent du bouton « Reload All Gradle Projects »). */
    fun requestSync() {
        GradleTaskRunner.getInstance(project).syncProjects()
    }

    private fun fireChanged() {
        listeners.forEach { runCatching(it).onFailure { e -> LOG.warn(e) } }
    }

    private fun onEdt(block: () -> Unit) {
        val app = ApplicationManager.getApplication()
        if (app.isDispatchThread) block() else app.invokeLater({ block() }, { project.isDisposed })
    }

    private fun readGradleProjects(): Collection<DataNode<ProjectData>> =
        ProjectDataManager.getInstance()
            .getExternalProjectsData(project, GradleConstants.SYSTEM_ID)
            .mapNotNull { it.externalProjectStructure }

    override fun dispose() {
        listeners.clear()
    }

    companion object {
        private val LOG = logger<GradleTaskProvider>()

        fun getInstance(project: Project): GradleTaskProvider = project.service()

        /**
         * Extrait les tâches de tous les builds Gradle (y compris composites et multi-modules),
         * fusionnées par nom : une tâche `build` présente dans 4 modules donne une seule entrée à 4 variantes.
         */
        fun extractTasks(projects: Collection<DataNode<ProjectData>>): List<DashboardTask> {
            data class Raw(val task: TaskData, val variant: TaskVariant)

            val raws = mutableListOf<Raw>()
            for (projectNode in projects) {
                val projectData = projectNode.data
                val rootPath = normalize(projectData.linkedExternalProjectPath)
                val rootName = projectData.externalName
                for (taskNode in ExternalSystemApiUtil.findAllRecursively(projectNode, ProjectKeys.TASK)) {
                    if (taskNode.isIgnored) continue
                    val task = taskNode.data
                    val moduleData: ModuleData? = ExternalSystemApiUtil.findParent(taskNode, ProjectKeys.MODULE)?.data
                    val path = normalize(task.linkedExternalProjectPath.ifBlank { moduleData?.linkedExternalProjectPath ?: rootPath })
                    // IntelliJ peut ranger les tâches des sous-projets sous le projet racine, avec un nom
                    // qualifié (`:client:runClient`) : le module est alors donné par ce préfixe.
                    val qualifier = task.name.substringBeforeLast(':', "")
                    val isRoot = path == rootPath && qualifier.isEmpty()
                    val label = when {
                        qualifier.isNotEmpty() -> qualifier
                        isRoot -> rootName
                        else -> moduleLabel(rootPath, path, moduleData)
                    }
                    raws += Raw(task, TaskVariant(path, label, task.name, isRoot, task.isInherited))
                }
            }
            return raws
                .groupBy { TaskClassifier.simpleName(it.task.name) }
                .map { (name, group) ->
                    val variants = group.map { it.variant }
                        .distinctBy { it.externalProjectPath to it.gradleTaskName }
                        // Même module vu deux fois (nœud du module et nom qualifié sous la racine).
                        .distinctBy { it.moduleLabel to it.isInherited }
                        .sortedWith(compareBy<TaskVariant> { !it.isRoot }.thenBy { it.moduleLabel })
                    val described = group.firstOrNull { !it.task.description.isNullOrBlank() && !it.task.isInherited }?.task
                        ?: group.firstOrNull { !it.task.description.isNullOrBlank() }?.task
                    DashboardTask(
                        name = name,
                        description = described?.description,
                        group = group.firstNotNullOfOrNull { it.task.group?.takeIf { g -> g.isNotBlank() } },
                        isTest = group.any { it.task.isTest },
                        variants = variants,
                    )
                }
                .sortedWith(TaskClassifier.taskComparator)
        }

        private fun normalize(path: String): String = path.replace('\\', '/').trimEnd('/')

        private fun moduleLabel(rootPath: String, path: String, module: ModuleData?): String {
            if (path.startsWith("$rootPath/")) {
                return ":" + path.removePrefix("$rootPath/").replace('/', ':')
            }
            return module?.id?.takeIf { it.startsWith(":") } ?: module?.externalName ?: path.substringAfterLast('/')
        }
    }
}
