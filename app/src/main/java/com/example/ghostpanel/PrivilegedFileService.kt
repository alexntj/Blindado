package com.example.ghostpanel

import androidx.annotation.Keep
import java.io.File

/** Shizuku starts this service under its delegated shell identity. */
@Keep
class PrivilegedFileService @Keep constructor() : IPrivilegedFileService.Stub() {
    override fun copyFile(sourcePath: String, destinationPath: String): String {
        val source = File(sourcePath)
        val destination = File(destinationPath)
        val parent = destination.parentFile ?: return "ERRO: destino sem pasta pai"
        val command = "mkdir -p ${quote(parent.absolutePath)} && cp -f ${quote(source.absolutePath)} ${quote(destination.absolutePath)}"
        return runShell(command)
    }

    override fun deleteFile(path: String): String = runShell("rm -f ${quote(path)}")

    override fun destroy() {
        // Shizuku reserves this transaction for orderly UserService shutdown.
        System.exit(0)
    }

    private fun runShell(command: String): String {
        return try {
            val process = ProcessBuilder("sh", "-c", command)
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().use { it.readText() }.trim()
            val exitCode = process.waitFor()
            if (exitCode == 0) "OK" else "ERRO (código $exitCode)${if (output.isNotEmpty()) ": $output" else ""}"
        } catch (error: Throwable) {
            "ERRO (${error.javaClass.simpleName}): ${error.message ?: "falha ao executar shell"}"
        }
    }

    private fun quote(value: String): String = "'${value.replace("'", "'\\''")}'"
}
