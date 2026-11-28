// Projet de démonstration pour le plugin Minecraft Dashboard : il imite la structure d'un mod
// multi-modules (tâches runClient / runServer / runDatagen…) sans rien télécharger de Minecraft.
plugins { base }

subprojects {
    apply(plugin = "java")
}

tasks.register("deployLocal") {
    group = "deploy"
    description = "Tâche personnalisée : copie les jars vers un serveur local"
    doLast { println("Déploiement simulé terminé") }
}
