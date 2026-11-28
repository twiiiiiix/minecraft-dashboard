package dev.mcdashboard.ui

import com.intellij.openapi.util.IconLoader
import com.intellij.util.IconUtil
import dev.mcdashboard.gradle.TaskClassifier
import javax.swing.Icon

object DashboardIcons {
    private fun load(name: String): Icon = IconLoader.getIcon("/icons/$name.svg", DashboardIcons::class.java)

    private val scaled = HashMap<Pair<String, Float>, Icon>()

    /** Les SVG sont dessinés sur une grille 24 px ; on les met à l'échelle voulue (et à celle de l'écran). */
    private fun sized(name: String, size: Int): Icon =
        scaled.getOrPut(name to size.toFloat()) { IconUtil.scale(load(name), null, size / 24f) }

    val GRASS_BLOCK: Icon by lazy { load("grassBlock") }

    fun category(id: String, size: Int = 30): Icon = sized(
        when (id) {
            TaskClassifier.MINECRAFT -> "catMinecraft"
            TaskClassifier.BUILD -> "catBuild"
            TaskClassifier.TESTING -> "catTesting"
            TaskClassifier.DATAGEN -> "catDatagen"
            TaskClassifier.OTHER -> "catOther"
            TaskClassifier.FAVORITES -> "catFavorites"
            else -> groupIcon(id)
        },
        size,
    )

    private fun groupIcon(id: String): String {
        if (!id.startsWith(TaskClassifier.GROUP_PREFIX)) return "catCustom"
        val group = id.removePrefix(TaskClassifier.GROUP_PREFIX)
        return when {
            TaskClassifier.isMinecraftGroup(group) -> "catTools"
            group == "publishing" || group == "distribution" -> "catPublish"
            group == "documentation" -> "catDocs"
            group == "help" || group == "ide" || group == "build setup" -> "catOther"
            else -> "catCustom"
        }
    }

    fun task(name: String, category: String, size: Int = 20): Icon {
        val n = TaskClassifier.simpleName(name).lowercase()
        val file = when {
            n == "runclient" -> "taskPlay"
            n.contains("gametest") -> "taskGameTest"
            category == TaskClassifier.DATAGEN || n.contains("datagen") -> "taskDatagen"
            n.startsWith("runclient") -> "taskPlayAlt"
            n.startsWith("runserver") -> "taskServer"
            n == "build" || n.startsWith("compile") || n == "classes" -> "taskBuild"
            n == "assemble" -> "taskServer"
            n == "clean" -> "taskClean"
            n.endsWith("jar") -> "taskJar"
            n == "check" -> "taskCheck"
            n == "test" || n.endsWith("test") -> "taskTest"
            n.startsWith("gen") || n.contains("sources") || n.contains("javadoc") -> "taskCode"
            n.startsWith("download") -> "taskPublish"
            n.startsWith("publish") -> "taskPublish"
            category == TaskClassifier.MINECRAFT -> "taskPlayAlt"
            category == TaskClassifier.TESTING -> "taskTest"
            category == TaskClassifier.BUILD -> "taskBuild"
            else -> "taskGeneric"
        }
        return sized(file, size)
    }
}
