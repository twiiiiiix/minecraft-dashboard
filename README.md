# Minecraft Dashboard — plugin IntelliJ IDEA

> A card-based dashboard for Gradle tasks in IntelliJ IDEA, made for Minecraft mod development
> (Fabric Loom, ForgeGradle, NeoGradle) and working with any Gradle project. MIT licensed.

Une fenêtre **Minecraft Dashboard** qui présente les tâches Gradle du projet sous forme de cartes
repliables, à la place de l'arbre du panneau Gradle natif :

- **Cartes principales** au style détaillé : Minecraft Development (`runClient`, `runServer`, tests en jeu…),
  Build (groupe Gradle `build`), Testing (groupe `verification`), Datagen.
- **Tout le reste suit la configuration Gradle, rien n'est masqué** : une section par groupe Gradle
  (groupes des plugins Minecraft comme `loom` ou `fabric`, groupes de ton projet, puis `publishing`,
  `documentation`, `build setup`, `ide`, `help`), en cartes compactes d'une ligne. Les tâches sans groupe
  vont dans « Autres tâches » (repliée par défaut). Chaque section a sa couleur discrète, dans le thème actif.
- **Épingler** : l'étoile d'une carte (au survol) la fait remonter dans la section « Épinglées », tout en haut.
- **Chaque tâche** : icône, description, module ciblé, bouton *Exécuter* / *Arrêter*, bouton
  *Déboguer*, indicateur en direct (en cours avec chronomètre, réussi, échec), accès aux logs, relance.
- **Badge** « Projet synchronisé » / « Synchronisation… » / « Échec » (cliquer relance la synchronisation).
- **Notifications** natives : « runClient terminé avec succès · Voir les logs → · Relancer ».

![Le tableau de bord dans la sandbox](docs/sandbox.jpg)

## Fonctionnement

| Besoin | Mise en œuvre |
| --- | --- |
| Détection des projets et tâches | `ProjectDataManager` + `ExternalSystemApiUtil` sur le modèle Gradle importé par IntelliJ. Multi-modules, builds composites et tâches personnalisées inclus ; les tâches de même nom sont fusionnées (une carte, un choix de module). |
| Actualisation | Après chaque Gradle Sync (`ProjectDataImportListener`, notifications External System) et à l'ouverture du projet. |
| Exécution | `ExternalSystemUtil.runTask(TaskExecutionSpec)` avec `GradleConstants.SYSTEM_ID` : même chemin que le panneau Gradle natif (configuration d'exécution, console Run / Debug). **Aucune commande shell.** |
| Suivi d'état | `ExecutionManager.EXECUTION_TOPIC` : suit aussi les tâches lancées depuis le panneau Gradle natif. Double lancement bloqué (la console existante est affichée à la place). |
| Compatibilité | Aucune tâche Minecraft n'est supposée : motifs Fabric Loom (`runClient`, `runDatagen`, `remapJar`…), ForgeGradle (`runData`, `reobfJar`…), NeoGradle / ModDevGradle (`runClientData`, groupes `… runs`) et projets Java classiques. Les autres tâches suivent leur groupe Gradle. |
| Préférences | `PersistentStateComponent` (fichier d'espace de travail `.idea/workspace.xml`, propre à chaque projet). |

### Personnalisation (sauvegardée entre les redémarrages)

- Cliquer sur l'en-tête d'une catégorie : la replier ou la déplier.
- Étoile sur une tâche (visible au survol) : **épingler** / désépingler.
- Clic droit sur une tâche : exécuter, déboguer, arrêter, relancer, voir les logs, **épingler**,
  **déplacer vers** une autre catégorie, **choisir le module** (ex. `:client` ou `:server`).
- Clic droit sur une catégorie : nouvelle catégorie, renommer / supprimer (catégories personnalisées).
- Roue dentée de la fenêtre : **mode compact**, **masquer les catégories vides**, notifications,
  nouvelle catégorie, réinitialiser la disposition.
- Double-clic sur une tâche : l'exécuter. Champ de recherche : filtrer les tâches.

## Compiler

Prérequis : un JDK 21 pour lancer Gradle (le wrapper télécharge Gradle 9.7.0).

Par défaut, le plugin est compilé contre l'installation locale d'IntelliJ IDEA indiquée par
`platformLocalPath` dans `gradle.properties`, ce qui évite de télécharger le SDK IntelliJ (environ 1 Go).
Si ce dossier n'existe pas, Gradle télécharge la plateforme `platformVersion` à la place.

```powershell
./gradlew buildPlugin
```

Le ZIP installable est produit dans `build/distributions/minecraft-dashboard-1.0.0.zip`.

```powershell
./gradlew test
```

## Installer

*Settings › Plugins › ⚙ › Install Plugin from Disk…*, choisir le ZIP, puis redémarrer l'IDE.
La fenêtre **Minecraft Dashboard** apparaît dans la barre latérale droite.

## Essayer dans la sandbox

```powershell
./gradlew runIde -PsandboxProject=samples/demo-mod
```

La configuration d'exécution **Run IDE with Plugin** (dossier `.run/`) fait la même chose depuis IntelliJ.
`samples/demo-mod` est un petit projet multi-modules qui imite un mod (tâches `runClient`, `runServer`,
`runDatagen`, `runGameTest` qui échoue volontairement, tâche personnalisée `deployLocal` du groupe `deploy`) sans rien
télécharger de Minecraft. On peut passer n'importe quel autre projet Gradle à `-PsandboxProject`.

## Publier sur le JetBrains Marketplace

1. **Avant la première publication**, vérifier dans `src/main/resources/META-INF/plugin.xml` :
   - `<id>` (`dev.mcdashboard`) : il devient **définitif** une fois publié ;
   - `<vendor>` : ton nom de vendeur Marketplace ;
   - `<name>` : le Marketplace refuse les noms qui enfreignent une marque de tiers ; « Minecraft » est une
     marque de Mojang / Microsoft, un nom neutre (ex. « Mod Dashboard for Gradle ») est plus sûr.
2. Créer un compte sur [plugins.jetbrains.com](https://plugins.jetbrains.com) et **téléverser la première
   version à la main** (*Upload plugin*) avec le ZIP de `build/distributions/`. Choisir une licence.
3. Pour les versions suivantes, publier depuis Gradle (augmenter `version` dans `build.gradle.kts` et les
   `changeNotes`) :

   ```powershell
   $env:PUBLISH_TOKEN = "<jeton créé sur plugins.jetbrains.com › Profile › Tokens>"
   ./gradlew publishPlugin
   ```

   Signature (recommandée) : définir aussi `CERTIFICATE_CHAIN`, `PRIVATE_KEY` et `PRIVATE_KEY_PASSWORD`
   (voir *Plugin Signing* dans la documentation JetBrains). Les secrets restent dans les variables
   d'environnement, jamais dans le dépôt.
4. `./gradlew verifyPlugin` vérifie la compatibilité avec les IDE recommandés (télécharge plusieurs IDE).

## Licence

[MIT](LICENSE) — utilisation, modification et redistribution libres, en conservant la mention de copyright.

## Versions

| Composant | Version |
| --- | --- |
| IntelliJ Platform Gradle Plugin | 2.20.1 |
| Kotlin | 2.4.20 |
| Gradle (wrapper) | 9.7.0 |
| Plateforme de compilation et de test | IntelliJ IDEA 2026.3 (build 263) |

## Architecture

```
dev.mcdashboard
├── DashboardToolWindowFactory   fenêtre et actions de barre de titre
├── gradle
│   ├── GradleTaskProvider       détection des tâches, fusion des doublons, actualisation après sync
│   ├── GradleTaskRunner         exécution / débogage / arrêt / relance / logs via l'API External System
│   └── TaskClassifier           classement en catégories, ordre, descriptions (logique pure)
├── state
│   ├── DashboardSettings        préférences persistantes (PersistentStateComponent)
│   └── DashboardStateService    état d'exécution en direct (en cours, succès, échec)
├── model                        DashboardTask, TaskVariant, CategoryDef
└── ui
    ├── DashboardPanel           en-tête, badge de synchronisation, recherche, cartes
    ├── CategoryCard / TaskCard  cartes dessinées à la main, couleurs dérivées du thème actif
    └── DashboardNotifier        notifications de fin de tâche
```

Aucune opération bloquante sur l'EDT : la lecture du modèle Gradle se fait sur un thread d'arrière-plan,
l'exécution des tâches est asynchrone, et l'interface est mise à jour sur l'EDT.
