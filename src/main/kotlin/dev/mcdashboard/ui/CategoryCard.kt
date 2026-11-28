package dev.mcdashboard.ui

import com.intellij.icons.AllIcons
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.ui.components.JBLabel
import com.intellij.util.ui.JBFont
import com.intellij.ui.scale.JBUIScale
import com.intellij.util.ui.JBUI
import dev.mcdashboard.gradle.TaskClassifier
import dev.mcdashboard.model.CategoryDef
import dev.mcdashboard.model.DashboardTask
import dev.mcdashboard.state.DashboardSettings
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Cursor
import java.awt.Dimension
import java.awt.Graphics
import java.awt.Rectangle
import java.awt.event.MouseEvent
import javax.swing.BoxLayout
import javax.swing.JPanel
import javax.swing.SwingUtilities

/**
 * Carte repliable d'une catégorie : en-tête (icône, titre, sous-titre, chevron) et grille de tâches.
 * Bordure et fond teintés discrètement par la couleur de la catégorie.
 */
class CategoryCard(
    private val project: Project,
    val definition: CategoryDef,
    tasks: List<DashboardTask>,
    private val forceExpanded: Boolean,
    categories: () -> List<CategoryDef>,
    subtitleOverride: String? = null,
) : JPanel(null), HeightForWidth {

    private val settings = DashboardSettings.getInstance(project)
    private val accent: Color get() = DashboardColors.accent(definition.id)
    private val expanded: Boolean get() = forceExpanded || !settings.isCollapsed(definition.id)
    private val compact = settings.compactMode
    /** Les sections de groupes Gradle utilisent des cartes d'une ligne ; les principales gardent le style détaillé. */
    private val compactTasks = compact || (definition.builtin && !TaskClassifier.isPrimary(definition.id))

    val taskCards: List<TaskCard>
    private val grid = TaskGrid({ if (compactTasks) 175 else 215 }, { if (compactTasks) 6 else 4 })
    private val emptyLabel = JBLabel("Aucune tâche dans cette catégorie").apply {
        font = JBFont.small()
        foreground = DashboardColors.secondaryText()
    }
    private val chevron = JBLabel()
    private val header: JPanel

    init {
        isOpaque = false
        val background = { DashboardColors.categoryBackground(accent) }
        taskCards = tasks.map { TaskCard(project, it, definition.id, background, categories, compactTasks) }
        taskCards.forEach(grid::add)
        if (tasks.isEmpty()) grid.add(emptyLabel)

        val title = JBLabel(definition.title).apply { font = if (compact) JBFont.label().asBold() else JBFont.h3().asBold() }
        val subtitle = JBLabel(subtitleOverride ?: definition.subtitle).apply {
            font = JBFont.small()
            foreground = DashboardColors.secondaryText()
        }
        val texts = JPanel().apply {
            isOpaque = false
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            add(title)
            if (!compact) add(subtitle)
        }
        header = JPanel(BorderLayout(JBUI.scale(12), 0)).apply {
            isOpaque = false
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            add(JBLabel(DashboardIcons.category(definition.id, if (compact) 20 else 30)), BorderLayout.WEST)
            add(texts, BorderLayout.CENTER)
            add(chevron, BorderLayout.EAST)
            toolTipText = if (forceExpanded) null else "Cliquer pour replier / déplier · clic droit : options"
        }
        add(header)
        add(grid)
        installClickHandler(header) { e ->
            when {
                SwingUtilities.isRightMouseButton(e) -> showMenu(e)
                SwingUtilities.isLeftMouseButton(e) && !forceExpanded -> settings.setCollapsed(definition.id, expanded)
            }
        }
        updateChevron()
    }

    private fun updateChevron() {
        chevron.icon = if (expanded) AllIcons.General.ChevronUp else AllIcons.General.ChevronDown
        grid.isVisible = expanded
    }

    private fun showMenu(e: MouseEvent) {
        val group = DefaultActionGroup()
        if (!forceExpanded) {
            group.add(simpleAction(if (expanded) "Replier" else "Déplier") { settings.setCollapsed(definition.id, expanded) })
        }
        group.add(simpleAction("Nouvelle catégorie…", AllIcons.General.Add) { promptNewCategory(project) })
        if (!definition.builtin) {
            group.add(simpleAction("Renommer…", AllIcons.Actions.Edit) {
                val name = Messages.showInputDialog(project, "Nouveau nom :", "Renommer la catégorie", null, definition.title, null)
                if (!name.isNullOrBlank()) settings.renameCategory(definition.id, name)
            })
            group.add(simpleAction("Supprimer la catégorie", AllIcons.General.Remove) {
                settings.removeCategory(definition.id)
            })
        }
        showPopupMenu(group, header, e.x, e.y)
    }

    private val padding: Int get() = JBUI.scale(if (compact) 10 else 14)
    private val headerGap: Int get() = JBUI.scale(if (compact) 8 else 12)

    override fun heightForWidth(width: Int): Int {
        val inner = width - 2 * padding
        var h = padding + header.preferredSize.height + padding
        if (expanded) h += headerGap + grid.heightForWidth(inner)
        return h
    }

    override fun doLayout() {
        val inner = width - 2 * padding
        val headerHeight = header.preferredSize.height
        header.setBounds(padding, padding, inner, headerHeight)
        if (expanded) {
            grid.setBounds(padding, padding + headerHeight + headerGap, inner, grid.heightForWidth(inner))
        }
    }

    override fun getPreferredSize(): Dimension {
        val w = if (width > 0) width else JBUI.scale(480)
        return Dimension(w, heightForWidth(w))
    }

    override fun paintComponent(g: Graphics) {
        val g2 = g.antialiased()
        try {
            g2.roundedBox(
                Rectangle(0, 0, width, height),
                JBUI.scale(14),
                DashboardColors.categoryBackground(accent),
                DashboardColors.categoryBorder(accent),
                JBUIScale.scale(1.2f),
            )
        } finally {
            g2.dispose()
        }
    }

    companion object {
        fun promptNewCategory(project: Project) {
            val name = Messages.showInputDialog(project, "Nom de la catégorie :", "Nouvelle catégorie", null)
            if (!name.isNullOrBlank()) DashboardSettings.getInstance(project).addCategory(name)
        }
    }
}
