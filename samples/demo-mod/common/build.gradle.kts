tasks.register("runDatagen") {
    group = "fabric"
    description = "Generates data (simulated)"
    doLast {
        repeat(3) { println("[Datagen] génération ${it + 1}/3"); Thread.sleep(700) }
    }
}
