package dev.mcdashboard.ui

import com.intellij.ui.ColorUtil
import com.intellij.ui.JBColor
import com.intellij.util.ui.UIUtil
import dev.mcdashboard.gradle.TaskClassifier
import java.awt.Color

/**
 * Couleurs dérivées du thème IntelliJ actif : tout est recalculé à chaque peinture, donc un changement
 * de thème (clair, sombre, contraste élevé) s'applique immédiatement.
 */
object DashboardColors {
    private val PURPLE = JBColor(Color(0x7C3AED), Color(0x8B6CF6))
    private val BLUE = JBColor(Color(0x2563EB), Color(0x4F8EF0))
    private val GREEN = JBColor(Color(0x16A34A), Color(0x3DBE63))
    private val AMBER = JBColor(Color(0xD97706), Color(0xE6A23C))
    private val GRAY = JBColor(Color(0x6B7280), Color(0x7C828C))
    private val GOLD = JBColor(Color(0xCA8A04), Color(0xE0B92E))
    private val TEAL = JBColor(Color(0x0D9488), Color(0x2DB8A6))
    private val LIME = JBColor(Color(0x65A30D), Color(0x8CC43C))
    private val INDIGO = JBColor(Color(0x4F46E5), Color(0x7C83F0))
    private val SLATE = JBColor(Color(0x64748B), Color(0x8B98AB))

    val SUCCESS = JBColor(Color(0x15803D), Color(0x4CC261))
    val FAILURE = JBColor(Color(0xDC2626), Color(0xF26D6D))
    val RUNNING = JBColor(Color(0x2563EB), Color(0x5B9BF0))

    fun isDark(): Boolean = !JBColor.isBright()

    fun accent(categoryId: String): Color = when (categoryId) {
        TaskClassifier.MINECRAFT -> PURPLE
        TaskClassifier.BUILD -> BLUE
        TaskClassifier.TESTING -> GREEN
        TaskClassifier.DATAGEN -> AMBER
        TaskClassifier.OTHER -> GRAY
        TaskClassifier.FAVORITES -> GOLD
        else -> groupAccent(categoryId)
    }

    /** Couleur d'une section de groupe Gradle (plugins Minecraft, publication, aide…) ou d'une catégorie perso. */
    private fun groupAccent(categoryId: String): Color {
        if (!categoryId.startsWith(TaskClassifier.GROUP_PREFIX)) return TEAL
        val group = categoryId.removePrefix(TaskClassifier.GROUP_PREFIX)
        return when {
            TaskClassifier.isMinecraftGroup(group) -> LIME
            group == "publishing" || group == "distribution" -> INDIGO
            group == "documentation" -> SLATE
            group == "help" || group == "ide" || group == "build setup" -> GRAY
            else -> TEAL
        }
    }

    fun panelBackground(): Color = UIUtil.getPanelBackground()

    fun foreground(): Color = UIUtil.getLabelForeground()

    fun secondaryText(): Color = UIUtil.getContextHelpForeground()

    fun categoryBackground(accent: Color): Color =
        ColorUtil.mix(panelBackground(), accent, if (isDark()) 0.075 else 0.045)

    fun categoryBorder(accent: Color): Color =
        ColorUtil.withAlpha(accent, if (isDark()) 0.62 else 0.5)

    fun taskBackground(categoryBackground: Color, hover: Boolean): Color =
        if (isDark()) ColorUtil.mix(categoryBackground, Color.WHITE, if (hover) 0.085 else 0.045)
        else ColorUtil.mix(categoryBackground, Color.WHITE, if (hover) 0.95 else 0.72)

    fun taskBorder(taskBackground: Color): Color =
        ColorUtil.mix(taskBackground, foreground(), if (isDark()) 0.11 else 0.13)

    fun buttonBackground(base: Color, hover: Boolean): Color =
        ColorUtil.mix(base, foreground(), if (hover) 0.16 else 0.075)
}
