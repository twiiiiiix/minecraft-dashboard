package fr.uc.mcdashboard.ui

import com.intellij.notification.NotificationAction
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.project.Project
import fr.uc.mcdashboard.gradle.GradleTaskRunner
import fr.uc.mcdashboard.state.RunStatus
import fr.uc.mcdashboard.state.TaskRun

/** Notifications natives de l'IDE (elles suivent le thème actif) : fin de tâche, double lancement. */
object DashboardNotifier {
    private const val GROUP_ID = "Minecraft Dashboard"

    private fun group() = NotificationGroupManager.getInstance().getNotificationGroup(GROUP_ID)

    fun notifyFinished(project: Project, run: TaskRun) {
        val success = run.status == RunStatus.SUCCESS
        val title = if (success) "${run.taskName} terminé avec succès" else "${run.taskName} a échoué"
        val duration = TaskCard.duration(run.finishedAt - run.startedAt)
        val module = run.variant?.moduleLabel?.let { " · $it" } ?: ""
        val runner = GradleTaskRunner.getInstance(project)
        group()
            .createNotification(title, "Durée : $duration$module", if (success) NotificationType.INFORMATION else NotificationType.ERROR)
            .setIcon(DashboardIcons.task(run.taskName, ""))
            .addAction(NotificationAction.createSimple("Voir les logs →") { runner.showLogs(run.taskName) })
            .addAction(NotificationAction.createSimpleExpiring("Relancer") { runner.rerun(run.taskName) })
            .notify(project)
    }

    fun notifyAlreadyRunning(project: Project, taskName: String) {
        group()
            .createNotification("$taskName est déjà en cours", "Arrêtez-la ou utilisez « Relancer » pour la redémarrer.", NotificationType.WARNING)
            .addAction(NotificationAction.createSimpleExpiring("Relancer") { GradleTaskRunner.getInstance(project).rerun(taskName) })
            .notify(project)
    }
}
