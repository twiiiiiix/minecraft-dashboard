package fr.uc.mcdashboard.ui

import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.ui.ColorUtil
import com.intellij.util.ui.JBUI
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Component
import java.awt.Container
import java.awt.Cursor
import java.awt.Dimension
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.LayoutManager
import java.awt.Point
import java.awt.Rectangle
import java.awt.RenderingHints
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.geom.RoundRectangle2D
import javax.swing.Icon
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.Scrollable
import javax.swing.SwingConstants
import javax.swing.SwingUtilities
import kotlin.math.max

const val ACTION_PLACE = "MinecraftDashboard"

/** Composant dont la hauteur dépend de la largeur disponible (grilles qui passent à la ligne). */
interface HeightForWidth {
    fun heightForWidth(width: Int): Int
}

fun Graphics.antialiased(): Graphics2D = (create() as Graphics2D).apply {
    setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
    setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
}

/** Remplit puis entoure un rectangle arrondi, avec un trait net quelle que soit l'échelle de l'écran. */
fun Graphics2D.roundedBox(bounds: Rectangle, arc: Int, fill: Color?, border: Color?, borderWidth: Float = 1f) {
    val inset = borderWidth / 2f
    val shape = RoundRectangle2D.Float(
        bounds.x + inset, bounds.y + inset, bounds.width - borderWidth, bounds.height - borderWidth,
        arc.toFloat(), arc.toFloat(),
    )
    if (fill != null) {
        color = fill
        fill(shape)
    }
    if (border != null) {
        color = border
        stroke = BasicStroke(borderWidth)
        draw(shape)
    }
}

/** Empile les enfants verticalement sur toute la largeur. */
class StackLayout(private val gap: Int) : LayoutManager {
    override fun addLayoutComponent(name: String?, comp: Component?) = Unit
    override fun removeLayoutComponent(comp: Component?) = Unit
    override fun minimumLayoutSize(parent: Container): Dimension = preferredLayoutSize(parent)

    private fun heightOf(c: Component, width: Int): Int =
        if (c is HeightForWidth) c.heightForWidth(width) else c.preferredSize.height

    override fun preferredLayoutSize(parent: Container): Dimension {
        val insets = parent.insets
        val width = max(parent.width, JBUI.scale(260)) - insets.left - insets.right
        val visible = parent.components.filter { it.isVisible }
        val height = visible.sumOf { heightOf(it, width) } + gap * max(0, visible.size - 1)
        return Dimension(JBUI.scale(260), height + insets.top + insets.bottom)
    }

    override fun layoutContainer(parent: Container) {
        val insets = parent.insets
        val width = parent.width - insets.left - insets.right
        var y = insets.top
        for (c in parent.components) {
            if (!c.isVisible) continue
            val h = heightOf(c, width)
            c.setBounds(insets.left, y, width, h)
            y += h + gap
        }
    }
}

/** Contenu défilant qui suit la largeur de la fenêtre (pas de défilement horizontal). */
class ScrollableStack(gap: Int) : JPanel(StackLayout(gap)), Scrollable {
    init {
        isOpaque = false
    }

    override fun getPreferredScrollableViewportSize(): Dimension = preferredSize
    override fun getScrollableUnitIncrement(visibleRect: Rectangle, orientation: Int, direction: Int) = JBUI.scale(24)
    override fun getScrollableBlockIncrement(visibleRect: Rectangle, orientation: Int, direction: Int) =
        if (orientation == SwingConstants.VERTICAL) visibleRect.height - JBUI.scale(24) else visibleRect.width

    override fun getScrollableTracksViewportWidth() = true
    override fun getScrollableTracksViewportHeight() = false
}

/** Grille responsive : autant de colonnes que la largeur le permet (plafonnées), cellules de largeur égale. */
class TaskGrid(private val minCellWidth: () -> Int, private val maxColumns: () -> Int = { 4 }) : JPanel(null), HeightForWidth {
    init {
        isOpaque = false
    }

    private val gap: Int get() = JBUI.scale(8)

    private fun columns(width: Int): Int = ((width + gap) / (JBUI.scale(minCellWidth()) + gap)).coerceIn(1, maxColumns())

    private fun rows(width: Int): List<List<Component>> =
        components.filter { it.isVisible }.chunked(columns(width))

    override fun heightForWidth(width: Int): Int {
        val rows = rows(width)
        if (rows.isEmpty()) return 0
        return rows.sumOf { row -> row.maxOf { it.preferredSize.height } } + gap * (rows.size - 1)
    }

    override fun doLayout() {
        val cols = columns(width)
        val cellWidth = (width - gap * (cols - 1)) / cols
        var y = 0
        for (row in rows(width)) {
            val h = row.maxOf { it.preferredSize.height }
            row.forEachIndexed { i, c -> c.setBounds(i * (cellWidth + gap), y, cellWidth, h) }
            y += h + gap
        }
    }

    override fun getPreferredSize(): Dimension {
        val w = if (width > 0) width else JBUI.scale(minCellWidth()) * 2
        return Dimension(w, heightForWidth(w))
    }
}

/** Petit bouton icône arrondi, à fond discret, sans bordure Swing. */
class IconButton(
    icon: Icon,
    tooltip: String,
    private val filled: Boolean,
    private val baseColor: () -> Color,
    private val onClick: () -> Unit,
) : JComponent() {
    var icon: Icon = icon
        set(value) {
            field = value
            repaint()
        }

    private var hover = false

    init {
        toolTipText = tooltip
        cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        isOpaque = false
        addMouseListener(object : MouseAdapter() {
            override fun mouseEntered(e: MouseEvent) {
                hover = true
                repaint()
            }

            override fun mouseExited(e: MouseEvent) {
                hover = false
                repaint()
            }

            override fun mouseReleased(e: MouseEvent) {
                if (SwingUtilities.isLeftMouseButton(e) && contains(e.point) && isEnabled) onClick()
            }
        })
    }

    override fun getPreferredSize(): Dimension = JBUI.size(28, 28)
    override fun getMinimumSize(): Dimension = preferredSize
    override fun getMaximumSize(): Dimension = preferredSize

    override fun paintComponent(g: Graphics) {
        val g2 = g.antialiased()
        try {
            if (filled || hover) {
                g2.roundedBox(Rectangle(0, 0, width, height), JBUI.scale(9), DashboardColors.buttonBackground(baseColor(), hover), null)
            }
            icon.paintIcon(this, g2, (width - icon.iconWidth) / 2, (height - icon.iconHeight) / 2)
        } finally {
            g2.dispose()
        }
    }
}

/** Suit le survol d'un composant et de tous ses descendants (les enfants ne « volent » pas le survol). */
fun installHoverTracking(root: JComponent, onChange: (Boolean) -> Unit) {
    val listener = object : MouseAdapter() {
        override fun mouseEntered(e: MouseEvent) = onChange(true)
        override fun mouseExited(e: MouseEvent) {
            val p: Point = SwingUtilities.convertPoint(e.component, e.point, root)
            if (!Rectangle(0, 0, root.width, root.height).contains(p)) onChange(false)
        }
    }
    fun install(c: Component) {
        c.addMouseListener(listener)
        if (c is Container) c.components.forEach(::install)
    }
    install(root)
}

/** Applique un écouteur de clic (gauche, double clic, clic droit) à un composant et à ses enfants. */
fun installClickHandler(root: JComponent, handler: (MouseEvent) -> Unit) {
    val listener = object : MouseAdapter() {
        override fun mouseReleased(e: MouseEvent) {
            handler(SwingUtilities.convertMouseEvent(e.component, e, root))
        }
    }
    fun install(c: Component) {
        if (c is IconButton) return
        c.addMouseListener(listener)
        if (c is Container) c.components.forEach(::install)
    }
    install(root)
}

fun simpleAction(text: String, icon: Icon? = null, enabled: Boolean = true, block: () -> Unit): AnAction =
    object : DumbAwareAction(text, null, icon) {
        override fun actionPerformed(e: AnActionEvent) = block()
        override fun update(e: AnActionEvent) {
            e.presentation.isEnabled = enabled
        }

        override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.EDT
    }

fun showPopupMenu(group: DefaultActionGroup, component: Component, x: Int, y: Int) {
    ActionManager.getInstance().createActionPopupMenu(ACTION_PLACE, group).component.show(component, x, y)
}

fun Color.withAlpha(alpha: Double): Color = ColorUtil.withAlpha(this, alpha)
