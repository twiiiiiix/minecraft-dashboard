tasks.register("runClient") {
    group = "fabric"
    description = "Starts a simulated Minecraft client"
    doLast {
        repeat(20) { println("[Client] tick ${it + 1}"); Thread.sleep(1000) }
        println("[Client] fermeture du jeu")
    }
}
tasks.register("runGameTest") {
    group = "fabric"
    description = "Runs game tests (fails on purpose)"
    doLast {
        println("[GameTest] 3 tests lancés")
        throw GradleException("2 tests en jeu ont échoué")
    }
}
