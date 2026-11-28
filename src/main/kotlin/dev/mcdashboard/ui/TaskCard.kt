package dev.mcdashboard.ui

import com.intellij.icons.AllIcons
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.actionSystem.Separator
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.ui.AnimatedIcon
import com.intellij.ui.components.JBLabel
import com.intellij.util.ui.JBFont
import com.intellij.ui.scale.JBUIScale
import com.intellij.util.ui.EmptyIcon
import com.intellij.util.ui.JBUI
import dev.mcdashboard.gradle.GradleTaskRunner
import dev.mcdashboard.gradle.TaskClassifier
import dev.mcdashboard.model.CategoryDef
import dev.mcdashboard.model.DashboardTask
import dev.mcdashboard.state.DashboardSettings
import dev.mcdashboard.state.DashboardStateService
import dev.mcdashboard.state.RunStatus
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Cursor
import java.awt.Dimension
import java.awt.Graphics
import java.awt.Rectangle
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.JPanel
import javax.swing.SwingUtilities

/**
 * Carte d'une tâche : icône, nom, description, module ciblé, état d'exécution et boutons
 * exécuter / déboguer / arrêter. Double clic : exécuter. Clic droit : menu complet.
 */
class TaskCard(
    private val project: Project,
    val task: DashboardTask,
    private val categoryId: String,
    private val categoryBackground: () -> Color,
    private val categories: () -> List<CategoryDef>,
    /** Carte d'une ligne (mode compact, ou section secondaire tirée d'un groupe Gradle). */
    private val compact: Boolean,
) : JPanel(BorderLayout()) {

    private val settings = DashboardSettings.getInstance(project)
    private val runner = GradleTaskRunner.getInstance(project)
    private val stateService = DashboardStateService.getInstance(project)

    private var hover = false
    private val pinned: Boolean get() = settings.isFavorite(task.name)
    /** Catégorie réelle de la tâche (pour son icône), même affichée dans « Épinglées ». */
    private val iconCategory: String =
        if (categoryId == TaskClassifier.FAVORITES) runner.categoryOf(task) else categoryId

    private val nameLabel = JBLabel(task.name).apply { font = JBFont.label().asBold() }
    private val statusIcon = JBLabel()
    private val moduleChip = JBLabel().apply {
        font = JBFont.small()
        foreground = DashboardColors.secondaryText()
        cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
    }
    private val descriptionLabel = JBLabel(TaskClassifier.displayDescription(task)).apply {
        font = JBFont.small()
        foreground = DashboardColors.secondaryText()
    }
    private val statusLabel = JBLabel().apply { font = JBFont.small() }

    private val runButton = IconButton(AllIcons.Actions.Execute, "Exécuter ${task.name}", true, ::currentBackground) {
        if (stateService.isActive(task.name)) runner.stop(task.name) else runner.run(task)
    }
    private val pinButton = IconButton(AllIcons.Nodes.NotFavoriteOnHover, "Épingler en haut", false, ::currentBackground) {
        settings.toggleFavorite(task.name)
    }
    private val debugButton = IconButton(AllIcons.Actions.StartDebugger, "Déboguer ${task.name}", false, ::currentBackground) {
        runner.run(task, debug = true)
    }

    init {
        isOpaque = false
        val pad = if (compact) JBUI.insets(6, 10, 6, 6) else JBUI.insets(10, 12, 10, 8)
        border = JBUI.Borders.empty(pad)

        add(JBLabel(DashboardIcons.task(task.name, iconCategory, if (compact) 18 else 22)).apply {
            border = JBUI.Borders.emptyRight(10)
        }, BorderLayout.WEST)

        val titleRow = JPanel().apply {
            isOpaque = false
            layout = BoxLayout(this, BoxLayout.X_AXIS)
            add(nameLabel)
            add(Box.createHorizontalStrut(JBUI.scale(4)))
            add(statusIcon)
            add(Box.createHorizontalStrut(JBUI.scale(6)))
            add(moduleChip)
            add(Box.createHorizontalGlue())
            alignmentX = LEFT_ALIGNMENT
        }
        val texts = JPanel().apply {
            isOpaque = false
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            add(titleRow)
            if (!compact) {
                add(Box.createVerticalStrut(JBUI.scale(2)))
                add(descriptionLabel.apply { alignmentX = LEFT_ALIGNMENT })
                add(statusLabel.apply { alignmentX = LEFT_ALIGNMENT })
            }
        }
        add(texts, BorderLayout.CENTER)

        val buttons = JPanel().apply {
            isOpaque = false
            layout = BoxLayout(this, BoxLayout.X_AXIS)
            add(pinButton)
            add(debugButton)
            add(Box.createHorizontalStrut(JBUI.scale(2)))
            add(runButton)
        }
        add(JPanel(BorderLayout()).apply {
            isOpaque = false
            border = JBUI.Borders.emptyLeft(6)
            add(buttons, BorderLayout.CENTER)
        }, BorderLayout.EAST)

        moduleChip.addMouseListener(object : MouseAdapter() {
            override fun mouseReleased(e: MouseEvent) {
                if (SwingUtilities.isLeftMouseButton(e) && task.variants.size > 1) chooseModule()
            }
        })
        statusLabel.addMouseListener(object : MouseAdapter() {
            override fun mouseReleased(e: MouseEvent) {
                if (SwingUtilities.isLeftMouseButton(e) && stateService.runFor(task.name) != null) runner.showLogs(task.name)
            }
        })

        installHoverTracking(this) {
            hover = it
            debugButton.isVisible = it || compact.not()
            updatePinButton()
            repaint()
        }
        installClickHandler(this) { e ->
            when {
                SwingUtilities.isRightMouseButton(e) -> showMenu(e)
                SwingUtilities.isLeftMouseButton(e) && e.clickCount == 2 -> runner.run(task)
            }
        }
        debugButton.isVisible = !compact
        toolTipText = tooltip()
        refresh()
    }

    /** L'étoile garde sa place (pas de saut de mise en page) : pleine si épinglée, contour au survol. */
    private fun updatePinButton() {
        pinButton.icon = when {
            pinned -> AllIcons.Nodes.Favorite
            hover -> AllIcons.Nodes.NotFavoriteOnHover
            else -> EmptyIcon.ICON_16
        }
        pinButton.toolTipText = if (pinned) "Désépingler" else "Épingler en haut"
    }

    private fun currentBackground(): Color = DashboardColors.taskBackground(categoryBackground(), hover)

    private fun tooltip(): String {
        val variant = runner.variantOf(task)
        return buildString {
            append("<html><b>").append(task.name).append("</b>")
            task.description?.takeIf { it.isNotBlank() }?.let { append("<br>").append(escape(it)) }
            task.group?.let { append("<br><span style='color:gray'>Groupe : ").append(escape(it)).append("</span>") }
            append("<br><span style='color:gray'>Module : ").append(escape(variant.moduleLabel)).append("</span>")
            append("<br><span style='color:gray'>Double-clic : exécuter · clic droit : options</span></html>")
        }
    }

    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    /** Met à jour l'état affiché (exécution, favori, module). Appelé sur l'EDT. */
    fun refresh() {
        val run = stateService.runFor(task.name)
        val active = stateService.isActive(task.name)
        updatePinButton()

        val variant = runner.variantOf(task)
        val showModule = task.variants.size > 1 || !variant.isRoot
        moduleChip.isVisible = showModule
        moduleChip.text = variant.moduleLabel + if (task.variants.size > 1) " ▾" else ""
        moduleChip.toolTipText = if (task.variants.size > 1) "Choisir le module où exécuter la tâche" else "Module Gradle"

        runButton.icon = if (active) AllIcons.Actions.Suspend else AllIcons.Actions.Execute
        runButton.toolTipText = if (active) "Arrêter ${task.name}" else "Exécuter ${task.name}"

        statusIcon.icon = when {
            active -> AnimatedIcon.Default.INSTANCE
            run?.status == RunStatus.SUCCESS -> AllIcons.General.InspectionsOK
            run?.status == RunStatus.FAILED -> AllIcons.General.Error
            else -> null
        }
        statusIcon.isVisible = statusIcon.icon != null
        statusIcon.toolTipText = statusText(run?.status, run?.startedAt ?: 0, run?.finishedAt ?: 0)

        if (run == null) {
            statusLabel.isVisible = false
        } else {
            statusLabel.isVisible = true
            statusLabel.text = statusText(run.status, run.startedAt, run.finishedAt) + if (run.isDebug) " (debug)" else ""
            statusLabel.foreground = when (run.status) {
                RunStatus.STARTING, RunStatus.RUNNING -> DashboardColors.RUNNING
                RunStatus.SUCCESS -> DashboardColors.SUCCESS
                RunStatus.FAILED -> DashboardColors.FAILURE
                RunStatus.CANCELLED -> DashboardColors.secondaryText()
            }
            statusLabel.cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            statusLabel.toolTipText = "Voir les logs"
        }
        revalidate()
        repaint()
    }

    private fun statusText(status: RunStatus?, startedAt: Long, finishedAt: Long): String? = when (status) {
        null -> null
        RunStatus.STARTING -> "Démarrage…"
        RunStatus.RUNNING -> "En cours · " + duration(System.currentTimeMillis() - startedAt)
        RunStatus.SUCCESS -> "Réussi · " + ago(finishedAt)
        RunStatus.FAILED -> "Échec · voir les logs"
        RunStatus.CANCELLED -> "Arrêté · " + ago(finishedAt)
    }

    private fun chooseModule() {
        val labels = task.variants.map { v -> v.moduleLabel + if (v.isInherited) "  (tous les sous-projets)" else "" }
        JBPopupFactory.getInstance()
            .createPopupChooserBuilder(labels)
            .setTitle("Exécuter ${task.name} dans")
            .setItemChosenCallback { label ->
                val variant = task.variants[labels.indexOf(label)]
                settings.selectVariant(task.name, variant.externalProjectPath)
            }
            .createPopup()
            .showUnderneathOf(moduleChip)
    }

    private fun showMenu(e: MouseEvent) {
        val active = stateService.isActive(task.name)
        val run = stateService.runFor(task.name)
        val group = DefaultActionGroup()
        group.add(simpleAction("Exécuter", AllIcons.Actions.Execute, !active) { runner.run(task) })
        group.add(simpleAction("Déboguer", AllIcons.Actions.StartDebugger, !active) { runner.run(task, debug = true) })
        group.add(simpleAction("Arrêter", AllIcons.Actions.Suspend, active) { runner.stop(task.name) })
        group.add(simpleAction("Relancer", AllIcons.Actions.Restart, run != null) { runner.rerun(task.name) })
        group.add(simpleAction("Voir les logs", AllIcons.Actions.Show, run != null) { runner.showLogs(task.name) })
        group.add(Separator.getInstance())
        group.add(simpleAction(if (pinned) "Désépingler" else "Épingler en haut", AllIcons.Nodes.Favorite) {
            settings.toggleFavorite(task.name)
        })
        val move = DefaultActionGroup("Déplacer vers", true)
        val current = runner.categoryOf(task)
        categories().filter { it.id != TaskClassifier.FAVORITES && it.id != current }.forEach { def ->
            move.add(simpleAction(def.title, DashboardIcons.category(def.id, 16)) { settings.moveTask(task.name, def.id) })
        }
        if (settings.categoryOverride(task.name) != null) {
            move.add(Separator.getInstance())
            move.add(simpleAction("Catégorie automatique") { settings.moveTask(task.name, null) })
        }
        group.add(move)
        if (task.variants.size > 1) {
            group.add(simpleAction("Choisir le module…") { chooseModule() })
        }
        showPopupMenu(group, this, e.x, e.y)
    }

    override fun getPreferredSize(): Dimension {
        val size = super.getPreferredSize()
        return Dimension(size.width, size.height.coerceAtLeast(JBUI.scale(if (compact) 38 else 60)))
    }

    override fun paintComponent(g: Graphics) {
        val g2 = g.antialiased()
        try {
            val bg = currentBackground()
            val active = stateService.isActive(task.name)
            val border = if (active) DashboardColors.RUNNING.withAlpha(0.85) else DashboardColors.taskBorder(bg)
            g2.roundedBox(Rectangle(0, 0, width, height), JBUI.scale(10), bg, border, if (active) JBUIScale.scale(1.5f) else 1f)
        } finally {
            g2.dispose()
        }
    }

    companion object {
        fun duration(ms: Long): String {
            val s = (ms / 1000).coerceAtLeast(0)
            return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
        }

        fun ago(time: Long): String {
            val s = (System.currentTimeMillis() - time) / 1000
            return when {
                s < 60 -> "à l'instant"
                s < 3600 -> "il y a ${s / 60} min"
                else -> "il y a ${s / 3600} h"
            }
        }
    }
}
