package fr.uc.mcdashboard.gradle

import fr.uc.mcdashboard.model.CategoryDef
import fr.uc.mcdashboard.model.DashboardTask
import fr.uc.mcdashboard.model.TaskVariant

/**
 * Classement des tâches Gradle en catégories. Logique pure (aucune dépendance à l'IDE) :
 * elle ne suppose jamais qu'une tâche Minecraft existe, elle reconnaît seulement des motifs
 * de Fabric Loom, ForgeGradle, NeoGradle / ModDevGradle et des projets Java classiques.
 */
object TaskClassifier {
    const val MINECRAFT = "minecraft"
    const val BUILD = "build"
    const val TESTING = "testing"
    const val DATAGEN = "datagen"
    const val OTHER = "other"
    const val FAVORITES = "favorites"

    val BUILTIN: List<CategoryDef> = listOf(
        CategoryDef(MINECRAFT, "Minecraft Development", "Lancez et testez votre mod Minecraft", true),
        CategoryDef(BUILD, "Build", "Compilez et construisez votre projet", true),
        CategoryDef(TESTING, "Testing", "Vérifiez la qualité de votre code", true),
        CategoryDef(DATAGEN, "Datagen", "Générez automatiquement vos ressources", true),
        CategoryDef(OTHER, "Autres tâches", "Toutes les autres tâches Gradle", true),
    )

    val BUILTIN_IDS: Set<String> = BUILTIN.map { it.id }.toSet()

    /**
     * Tâches de construction mises en avant. Les étapes intermédiaires (`classes`, `compileJava`,
     * `processResources`, `buildNeeded`…) restent dans « Autres tâches » pour garder la carte lisible.
     */
    private val BUILD_NAMES = setOf(
        "build", "assemble", "clean", "jar", "remapjar", "remapsourcesjar", "shadowjar", "reobfjar",
        "sourcesjar", "javadocjar",
    )

    /** Ordre d'affichage conseillé (les autres tâches suivent par ordre alphabétique). */
    private val PREFERRED_ORDER = listOf(
        // Minecraft
        "runclient", "runserver", "runclient2", "rungametest", "rungametestserver", "runclientgametest",
        // Build
        "build", "assemble", "clean", "jar", "remapjar", "shadowjar", "reobfjar", "sourcesjar", "remapsourcesjar",
        // Tests
        "test", "check",
        // Datagen
        "rundatagen", "rundata", "runclientdata", "runserverdata",
    )

    private val FRENCH_DESCRIPTIONS = mapOf(
        "runclient" to "Lancer le jeu",
        "runclient2" to "Deuxième client",
        "runserver" to "Lancer le serveur",
        "rungametest" to "Tests en jeu",
        "rungametestserver" to "Serveur de tests en jeu",
        "runclientgametest" to "Tests en jeu côté client",
        "rundatagen" to "Génération des ressources",
        "rundata" to "Génération des ressources",
        "runclientdata" to "Génération des ressources client",
        "runserverdata" to "Génération des ressources serveur",
        "build" to "Construire le projet",
        "assemble" to "Assembler",
        "clean" to "Nettoyer",
        "jar" to "Créer le jar",
        "remapjar" to "Jar remappé pour la distribution",
        "remapsourcesjar" to "Jar des sources remappé",
        "shadowjar" to "Jar avec dépendances intégrées",
        "reobfjar" to "Jar réobfusqué",
        "sourcesjar" to "Jar des sources",
        "javadocjar" to "Jar de la Javadoc",
        "classes" to "Compiler les classes",
        "compilejava" to "Compiler le code Java",
        "compilekotlin" to "Compiler le code Kotlin",
        "processresources" to "Copier les ressources",
        "test" to "Tests unitaires",
        "check" to "Vérifications",
        "gensources" to "Décompiler les sources Minecraft",
        "genintellijruns" to "Générer les configurations IntelliJ",
        "geneclipseruns" to "Générer les configurations Eclipse",
        "publish" to "Publier les artefacts",
        "publishtomavenlocal" to "Publier dans le dépôt Maven local",
        "dependencies" to "Afficher les dépendances",
        "tasks" to "Lister les tâches",
        "help" to "Aide Gradle",
        "javadoc" to "Générer la Javadoc",
    )

    fun simpleName(gradleTaskName: String): String = gradleTaskName.substringAfterLast(':')

    fun classify(name: String, group: String?, isTest: Boolean): String {
        val n = simpleName(name).lowercase()
        val g = group?.lowercase().orEmpty()
        if (n.startsWith("run") && (n.contains("datagen") || n.startsWith("rundata") || n.endsWith("data"))) return DATAGEN
        if (n.contains("datagen")) return DATAGEN
        if (n.startsWith("run") && (n.contains("client") || n.contains("server") || n.contains("gametest") || n.contains("game"))) {
            return MINECRAFT
        }
        // Tâches « run » regroupées par les plugins Minecraft (groupes `fabric`, `forgegradle runs`, `neogradle runs`…).
        if (n.startsWith("run") && n != "run" && (g.contains("runs") || g == "fabric" || g.contains("forge") || g.contains("minecraft"))) {
            return MINECRAFT
        }
        if (isTest || n == "test" || n == "check" || g == "verification") return TESTING
        if (n in BUILD_NAMES || (g == "build" && n.endsWith("jar"))) return BUILD
        return OTHER
    }

    fun sortIndex(name: String): Int {
        val i = PREFERRED_ORDER.indexOf(simpleName(name).lowercase())
        return if (i >= 0) i else Int.MAX_VALUE
    }

    val taskComparator: Comparator<DashboardTask> =
        compareBy<DashboardTask> { sortIndex(it.name) }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }

    fun frenchDescription(name: String): String? = FRENCH_DESCRIPTIONS[simpleName(name).lowercase()]

    /** Description affichée : française si connue, sinon celle déclarée dans Gradle. */
    fun displayDescription(task: DashboardTask): String =
        frenchDescription(task.name) ?: task.description?.takeIf { it.isNotBlank() } ?: (task.group?.let { "Groupe $it" } ?: "Tâche Gradle")

    /**
     * Variante exécutée par défaut. Pour les lancements Minecraft (un client, un serveur…), on évite les
     * tâches « héritées » du projet racine, qui lanceraient la tâche dans tous les sous-projets à la fois.
     */
    fun preferredVariant(task: DashboardTask, category: String): TaskVariant {
        val variants = task.variants
        require(variants.isNotEmpty()) { "Tâche sans variante : ${task.name}" }
        val own = variants.filter { !it.isInherited }
        val launch = category == MINECRAFT || category == DATAGEN
        if (launch) {
            val candidates = own.ifEmpty { variants }
            val n = task.name.lowercase()
            val hint = listOf("client", "server", "common").firstOrNull { n.contains(it) }
            return candidates.firstOrNull { it.isRoot }
                ?: hint?.let { h -> candidates.firstOrNull { it.moduleLabel.lowercase().contains(h) } }
                ?: candidates.minBy { it.moduleLabel }
        }
        own.firstOrNull { it.isRoot }?.let { return it }
        if (own.size == 1) return own.single()
        variants.firstOrNull { it.isRoot }?.let { return it }
        return own.ifEmpty { variants }.minBy { it.moduleLabel }
    }
}
