package fr.uc.mcdashboard.model

/**
 * Une façon concrète d'exécuter une tâche : dans quel projet / module Gradle, et sous quel nom.
 * Une même tâche (ex. `build`) existe souvent dans plusieurs modules : chaque module donne une variante.
 */
data class TaskVariant(
    /** Dossier du projet ou du module Gradle (chemin passé à l'exécution). */
    val externalProjectPath: String,
    /** Libellé lisible : `:client`, `:server`… ou le nom du projet racine. */
    val moduleLabel: String,
    /** Nom de la tâche tel que fourni par le modèle IntelliJ (`runClient` ou `:client:runClient`). */
    val gradleTaskName: String,
    /** La variante appartient au projet racine d'un build Gradle. */
    val isRoot: Boolean,
    /** Tâche « héritée » : déclarée par les sous-projets et visible depuis le projet racine. */
    val isInherited: Boolean,
)

/** Une tâche du tableau de bord : un nom unique, sans doublon, avec toutes ses variantes de module. */
data class DashboardTask(
    val name: String,
    val description: String?,
    val group: String?,
    val isTest: Boolean,
    val variants: List<TaskVariant>,
) {
    val key: String get() = name
}

/** Définition d'une catégorie affichée comme carte. */
data class CategoryDef(
    val id: String,
    val title: String,
    val subtitle: String,
    val builtin: Boolean,
)
