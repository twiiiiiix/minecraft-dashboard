package dev.mcdashboard.gradle

import dev.mcdashboard.model.CategoryDef
import dev.mcdashboard.model.DashboardTask
import dev.mcdashboard.model.TaskVariant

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

    /** Préfixe des sections tirées d'un groupe Gradle (ex. `group:loom`, `group:publishing`). */
    const val GROUP_PREFIX = "group:"

    /** Cartes principales, au style détaillé, toujours en tête. */
    val PRIMARY: List<CategoryDef> = listOf(
        CategoryDef(MINECRAFT, "Minecraft Development", "Lancez et testez votre mod Minecraft", true),
        CategoryDef(BUILD, "Build", "Compilez et construisez votre projet", true),
        CategoryDef(TESTING, "Testing", "Vérifiez la qualité de votre code", true),
        CategoryDef(DATAGEN, "Datagen", "Générez automatiquement vos ressources", true),
    )

    /** Tâches sans groupe Gradle (ce que le panneau Gradle natif appelle « other »). */
    val UNGROUPED = CategoryDef(OTHER, "Autres tâches", "Tâches sans groupe Gradle", true)

    val BUILTIN: List<CategoryDef> = PRIMARY + UNGROUPED

    val BUILTIN_IDS: Set<String> = BUILTIN.map { it.id }.toSet()

    private val PRIMARY_IDS = PRIMARY.map { it.id }.toSet() + FAVORITES

    /** Les cartes principales gardent le style détaillé ; les sections de groupes sont compactes. */
    fun isPrimary(categoryId: String): Boolean = categoryId in PRIMARY_IDS

    /** Groupes des plugins Minecraft (Loom, ForgeGradle, NeoGradle, ModDevGradle, Architectury…). */
    private val MINECRAFT_GROUPS = setOf("loom", "fabric", "minecraft", "forge", "forgegradle", "neoforge", "neogradle", "moddevgradle", "architectury", "quilt")

    fun isMinecraftGroup(group: String): Boolean {
        val g = group.lowercase()
        return g in MINECRAFT_GROUPS || g.contains("forgegradle") || g.contains("neogradle") || g.contains("neoforge") || g.endsWith(" runs")
    }

    /** Groupes standard de Gradle, placés après les groupes des plugins et du projet. */
    private val STANDARD_GROUPS = listOf("application", "distribution", "publishing", "documentation", "build setup", "ide", "help")

    private val GROUP_TITLES = mapOf(
        "publishing" to "Publication",
        "documentation" to "Documentation",
        "build setup" to "Configuration du build",
        "ide" to "IDE",
        "help" to "Aide Gradle",
        "application" to "Application",
        "distribution" to "Distribution",
    )

    /** Tâches de construction connues, rangées dans Build même si leur plugin les place ailleurs (ex. `remapJar`). */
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
        "gensourceswithvineflower" to "Décompiler avec Vineflower",
        "gensourceswithcfr" to "Décompiler avec CFR",
        "gensourceswithfernflower" to "Décompiler avec Fernflower",
        "downloadassets" to "Télécharger les ressources du jeu",
        "migratemappings" to "Migrer vers d'autres mappings",
        "validateaccesswidener" to "Valider l'access widener",
        "configurelaunch" to "Préparer le lancement",
        "configureclientlaunch" to "Préparer le lancement du client",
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
        if (n in BUILD_NAMES || g == "build") return BUILD
        return groupCategory(group)
    }

    /**
     * Section d'une tâche d'après le groupe que Gradle lui a donné : rien n'est masqué ni inventé,
     * les tâches sans groupe vont dans « Autres tâches ».
     */
    fun groupCategory(group: String?): String {
        val g = group?.trim()?.lowercase().orEmpty()
        return if (g.isEmpty() || g == "other") OTHER else GROUP_PREFIX + g
    }

    /** Définition d'une section à partir de son identifiant (intégrée ou groupe Gradle). */
    fun definitionFor(id: String): CategoryDef? {
        BUILTIN.firstOrNull { it.id == id }?.let { return it }
        if (!id.startsWith(GROUP_PREFIX)) return null
        val group = id.removePrefix(GROUP_PREFIX)
        val title = GROUP_TITLES[group] ?: group.split(' ', '-', '_').filter { it.isNotEmpty() }
            .joinToString(" ") { part -> part.replaceFirstChar { it.uppercase() } }
        return CategoryDef(id, title.ifEmpty { group }, "Groupe Gradle « $group »", true)
    }

    /** Ordre des sections de groupes : plugins Minecraft, groupes du projet (alphabétique), groupes standard. */
    fun groupOrder(id: String): Pair<Int, String> {
        val group = id.removePrefix(GROUP_PREFIX)
        val standard = STANDARD_GROUPS.indexOf(group)
        return when {
            isMinecraftGroup(group) -> 0 to group
            standard >= 0 -> 2 to "%02d".format(standard)
            else -> 1 to group
        }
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
