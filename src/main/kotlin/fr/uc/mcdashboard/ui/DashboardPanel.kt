package fr.uc.mcdashboard.ui

import com.intellij.icons.AllIcons
import com.intellij.openapi.Disposable
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.ui.AnimatedIcon
import com.intellij.ui.DocumentAdapter
import com.intellij.ui.SearchTextField
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.util.ui.JBFont
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.UIUtil
import fr.uc.mcdashboard.gradle.GradleTaskProvider
import fr.uc.mcdashboard.gradle.GradleTaskProvider.SyncState
import fr.uc.mcdashboard.gradle.GradleTaskRunner
import fr.uc.mcdashboard.gradle.TaskClassifier
import fr.uc.mcdashboard.model.CategoryDef
import fr.uc.mcdashboard.model.DashboardTask
import fr.uc.mcdashboard.state.DashboardSettings
import fr.uc.mcdashboard.state.DashboardStateService
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Cursor
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.Graphics
import java.awt.Rectangle
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.BoxLayout
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.ScrollPaneConstants
import javax.swing.SwingConstants
import javax.swing.Timer
import javax.swing.event.DocumentEvent

/**
 * Contenu de la fenêtre « Minecraft Dashboard » : en-tête (titre, badge de synchronisation),
 * recherche, puis une carte par catégorie. Reconstruit après chaque changement de tâches ou de
 * préférences ; les changements d'état d'exécution ne font que rafraîchir les cartes.
 */
class DashboardPanel(private val project: Project) : JPanel(BorderLayout()), Disposable {

    private val provider = GradleTaskProvider.getInstance(project)
    private val settings = DashboardSettings.getInstance(project)
    private val stateService = DashboardStateService.getInstance(project)
    private val runner = GradleTaskRunner.getInstance(project)

    private val badge = SyncBadge { provider.requestSync() }
    private val search = SearchTextField(false).apply {
        textEditor.emptyText.text = "Filtrer les tâches…"
    }
    private val content = ScrollableStack(JBUI.scale(12)).apply {
        border = JBUI.Borders.empty(4, 12, 16, 12)
    }
    private var taskCards: List<TaskCard> = emptyList()
    private val ticker = Timer(1000) { if (stateService.activeRuns().isNotEmpty()) refreshStates() }

    init {
        background = UIUtil.getPanelBackground()
        add(buildHeader(), BorderLayout.NORTH)
        add(JBScrollPane(content).apply {
            border = JBUI.Borders.empty()
            viewportBorder = null
            horizontalScrollBarPolicy = ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER
            isOpaque = false
            viewport.isOpaque = false
        }, BorderLayout.CENTER)

        // La hauteur des grilles dépend de la largeur : on relance la mise en page quand elle change.
        content.addComponentListener(object : ComponentAdapter() {
            private var lastWidth = -1
            override fun componentResized(e: ComponentEvent) {
                if (content.width != lastWidth) {
                    lastWidth = content.width
                    content.revalidate()
                }
            }
        })
        search.addDocumentListener(object : DocumentAdapter() {
            override fun textChanged(e: DocumentEvent) = rebuild()
        })
        provider.addListener(this) { rebuild() }
        settings.addListener(this) { rebuild() }
        stateService.addListener(this) { refreshStates() }
        ticker.start()
        Disposer.register(this) { ticker.stop() }

        rebuild()
        if (!provider.loaded) provider.reload()
    }

    private fun buildHeader(): JComponent {
        val title = JBLabel("Minecraft Dashboard").apply { font = JBFont.h1().asBold() }
        val subtitle = JBLabel("Gérez facilement vos tâches Gradle").apply {
            font = JBFont.regular()
            foreground = DashboardColors.secondaryText()
        }
        val texts = JPanel().apply {
            isOpaque = false
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            add(title)
            add(subtitle)
        }
        val top = JPanel(BorderLayout(JBUI.scale(12), 0)).apply {
            isOpaque = false
            add(JBLabel(DashboardIcons.GRASS_BLOCK), BorderLayout.WEST)
            add(texts, BorderLayout.CENTER)
            add(JPanel(FlowLayout(FlowLayout.RIGHT, 0, 0)).apply {
                isOpaque = false
                add(badge)
            }, BorderLayout.EAST)
        }
        return JPanel(BorderLayout(0, JBUI.scale(10))).apply {
            isOpaque = false
            border = JBUI.Borders.empty(14, 14, 10, 14)
            add(top, BorderLayout.NORTH)
            add(search, BorderLayout.CENTER)
        }
    }

    /**
     * Catégories, dans l'ordre : Minecraft, Build, Testing, Datagen, Outils Minecraft, une carte par groupe
     * Gradle personnalisé (créée automatiquement), catégories de l'utilisateur, Publication, Documentation, techniques.
     */
    fun categories(includeTechnical: Boolean = settings.showTechnicalTasks): List<CategoryDef> {
        val groups = provider.tasks.map { runner.categoryOf(it) }
            .filter { it.startsWith(TaskClassifier.GROUP_PREFIX) }
            .distinct()
            .sorted()
            .mapNotNull(TaskClassifier::definitionFor)
        return TaskClassifier.LEADING + groups + settings.customCategories() +
            TaskClassifier.TRAILING.filter { it.id != TaskClassifier.TECHNICAL || includeTechnical }
    }

    private fun matches(task: DashboardTask, query: String): Boolean =
        query.isBlank() ||
            task.name.contains(query, ignoreCase = true) ||
            TaskClassifier.displayDescription(task).contains(query, ignoreCase = true) ||
            (task.group?.contains(query, ignoreCase = true) ?: false)

    fun rebuild() {
        val query = search.text.trim()
        content.removeAll()
        badge.update(provider.syncState)

        val tasks = provider.tasks.filter { matches(it, query) }
        val cards = mutableListOf<TaskCard>()
        if (provider.tasks.isEmpty()) {
            content.add(emptyState())
        } else {
            val searching = query.isNotEmpty()
            // Les tâches épinglées remontent dans leur propre section, en tête, au lieu d'être en double.
            val pinned = tasks.filter { settings.isFavorite(it.name) }.sortedWith(TaskClassifier.taskComparator)
            val byCategory = tasks.filterNot { settings.isFavorite(it.name) }.groupBy { runner.categoryOf(it) }
            val menuCategories = { categories() }
            if (pinned.isNotEmpty()) {
                val def = CategoryDef(TaskClassifier.FAVORITES, "Épinglées", "Vos tâches favorites, toujours en haut", true)
                content.add(CategoryCard(project, def, pinned, searching, menuCategories).also { cards += it.taskCards })
            }
            // Pendant une recherche, toutes les tâches sont cherchées, y compris les techniques.
            for (def in categories(includeTechnical = settings.showTechnicalTasks || searching)) {
                val list = byCategory[def.id].orEmpty().sortedWith(TaskClassifier.taskComparator)
                val automatic = def.id.startsWith(TaskClassifier.GROUP_PREFIX)
                if (list.isEmpty() && (settings.hideEmptyCategories || searching || automatic)) continue
                val subtitle = if (def.id == TaskClassifier.TECHNICAL) "${def.subtitle} (${list.size})" else null
                content.add(CategoryCard(project, def, list, searching, menuCategories, subtitle).also { cards += it.taskCards })
            }
            val hiddenTechnical = if (settings.showTechnicalTasks || searching) 0 else byCategory[TaskClassifier.TECHNICAL].orEmpty().size
            if (hiddenTechnical > 0) content.add(technicalHint(hiddenTechnical))
            if (searching && tasks.isEmpty()) {
                content.add(message("Aucune tâche ne correspond à « $query »", null))
            }
        }
        taskCards = cards
        content.revalidate()
        content.repaint()
    }

    /** Lien discret sous les cartes : « 42 tâches techniques masquées · Afficher ». */
    private fun technicalHint(count: Int): JComponent =
        JBLabel("$count tâches techniques masquées (aide Gradle, IDE, étapes internes) · Afficher", SwingConstants.CENTER).apply {
            font = JBFont.small()
            foreground = DashboardColors.secondaryText()
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            toolTipText = "Afficher la carte « Tâches techniques » (réglable dans la roue dentée)"
            border = JBUI.Borders.empty(2, 0, 6, 0)
            addMouseListener(object : MouseAdapter() {
                override fun mouseReleased(e: MouseEvent) {
                    settings.showTechnicalTasks = true
                }
            })
        }

    private fun refreshStates() {
        badge.update(provider.syncState)
        taskCards.forEach(TaskCard::refresh)
    }

    private fun emptyState(): JComponent = when (provider.syncState) {
        SyncState.NOT_LINKED -> message(
            "Aucun projet Gradle détecté",
            "Ouvrez un projet contenant build.gradle(.kts) ou liez-le depuis la fenêtre Gradle.",
        )
        SyncState.SYNCING -> message("Synchronisation Gradle en cours…", "Les tâches apparaîtront à la fin de la synchronisation.")
        SyncState.FAILED -> message("La synchronisation Gradle a échoué", "Consultez la fenêtre Build, puis relancez la synchronisation.", true)
        else -> message(
            if (provider.loaded) "Aucune tâche Gradle chargée" else "Chargement des tâches…",
            "Synchronisez le projet Gradle pour charger ses tâches.",
            provider.loaded,
        )
    }

    private fun message(title: String, detail: String?, withSyncButton: Boolean = false): JComponent =
        JPanel().apply {
            isOpaque = false
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            border = JBUI.Borders.empty(24, 8)
            add(JBLabel(title, SwingConstants.CENTER).apply {
                font = JBFont.label().asBold()
                alignmentX = CENTER_ALIGNMENT
            })
            if (detail != null) {
                add(JBLabel(detail, SwingConstants.CENTER).apply {
                    foreground = DashboardColors.secondaryText()
                    alignmentX = CENTER_ALIGNMENT
                })
            }
            if (withSyncButton) {
                add(JButton("Synchroniser Gradle", AllIcons.Actions.Refresh).apply {
                    alignmentX = CENTER_ALIGNMENT
                    addActionListener { provider.requestSync() }
                })
            }
        }

    override fun dispose() = Unit
}

/** Pastille d'état de synchronisation (« Projet synchronisé »…). Cliquer relance une synchronisation. */
class SyncBadge(private val onClick: () -> Unit) : JPanel(BorderLayout(JBUI.scale(6), 0)) {
    private val label = JBLabel().apply { font = JBFont.small().asBold() }
    private var accent: Color = DashboardColors.SUCCESS

    init {
        isOpaque = false
        border = JBUI.Borders.empty(5, 10)
        add(label, BorderLayout.CENTER)
        cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        addMouseListener(object : MouseAdapter() {
            override fun mouseReleased(e: MouseEvent) = onClick()
        })
    }

    fun update(state: SyncState) {
        val (text, icon, color) = when (state) {
            SyncState.SYNCED -> Triple("Projet synchronisé", AllIcons.General.InspectionsOK, DashboardColors.SUCCESS)
            SyncState.SYNCING -> Triple("Synchronisation…", AnimatedIcon.Default.INSTANCE, DashboardColors.RUNNING)
            SyncState.FAILED -> Triple("Échec de la synchronisation", AllIcons.General.Error, DashboardColors.FAILURE)
            SyncState.NOT_LINKED -> Triple("Aucun projet Gradle", AllIcons.General.Information, DashboardColors.secondaryText())
            SyncState.UNKNOWN -> Triple("Synchroniser", AllIcons.Actions.Refresh, DashboardColors.secondaryText())
        }
        label.text = text
        label.icon = icon
        label.foreground = color
        accent = color
        toolTipText = "Cliquer pour synchroniser les projets Gradle"
        repaint()
    }

    override fun getMaximumSize(): Dimension = preferredSize

    override fun paintComponent(g: Graphics) {
        val g2 = g.antialiased()
        try {
            g2.roundedBox(
                Rectangle(0, 0, width, height),
                JBUI.scale(10),
                accent.withAlpha(if (DashboardColors.isDark()) 0.12 else 0.08),
                accent.withAlpha(0.55),
            )
        } finally {
            g2.dispose()
        }
    }
}
