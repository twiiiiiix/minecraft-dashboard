tasks.register("runServer") {
    group = "fabric"
    description = "Starts a simulated Minecraft server"
    doLast {
        println("[Server] Done (0.42s)! For help, type \"help\"")
        repeat(120) { Thread.sleep(1000) }
    }
}
