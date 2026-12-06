package com.nexo.kotoba

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

object CrashReporter {
    private const val FILE_NAME = "last_crash.txt"

    @Volatile
    private var installed = false

    fun install(ctx: Context) {
        if (installed) return
        installed = true
        val appCtx = ctx.applicationContext
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val sw = StringWriter()
                PrintWriter(sw).use { pw ->
                    pw.println("Thread: ${thread.name}")
                    throwable.printStackTrace(pw)
                }
                File(appCtx.filesDir, FILE_NAME).writeText(sw.toString())
            } catch (_: Exception) {
            }
            prev?.uncaughtException(thread, throwable)
        }
    }

    fun consumeLastCrash(ctx: Context): String? {
        val f = File(ctx.applicationContext.filesDir, FILE_NAME)
        if (!f.exists()) return null
        return try {
            val txt = f.readText().trim()
            f.delete()
            txt.ifEmpty { null }
        } catch (_: Exception) {
            null
        }
    }
}
