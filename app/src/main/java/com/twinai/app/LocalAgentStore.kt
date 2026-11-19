package com.twinai.app

import android.content.Context
import java.io.File

/** Stage 1 local folders. Stage 2 will add encrypted memory and indexing. */
class LocalAgentStore(context: Context) {
    private val root = File(context.filesDir, "twinai").apply { mkdirs() }
    val memory = File(root, "memory").apply { mkdirs() }
    val knowledge = File(root, "knowledge").apply { mkdirs() }
    val projects = File(root, "projects").apply { mkdirs() }
    val logs = File(root, "logs").apply { mkdirs() }

    fun appendNote(note: String) {
        File(memory, "notes.txt").appendText("\n[${System.currentTimeMillis()}] $note")
    }
}
