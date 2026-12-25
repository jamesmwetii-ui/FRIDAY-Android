package com.jaym.friday.core

object PhraseEngine {
    private val lastPicked = mutableMapOf<String, String>()

    val wakeReplies = listOf(
        "At your service, sir.",
        "Right here, boss.",
        "Online and listening.",
        "Go ahead, sir."
    )

    val taskAcks = listOf(
        "On it, sir.",
        "Working on it.",
        "Right away.",
        "Checking that now."
    )

    val longTaskNotices = listOf(
        "It might take a few seconds or minutes to finish, sir.",
        "Still crunching that one—give me a moment.",
        "Taking a little longer than usual, sir."
    )

    fun pick(slot: String, pool: List<String>): String {
        if (pool.isEmpty()) return ""
        if (pool.size == 1) return pool.first()
        val prev = lastPicked[slot]
        val candidates = pool.filter { it != prev }
        val chosen = candidates.random()
        lastPicked[slot] = chosen
        return chosen
    }
}
