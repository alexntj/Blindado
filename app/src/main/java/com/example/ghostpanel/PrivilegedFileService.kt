package com.example.ghostpanel

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Shizuku launches this binder service with its delegated shell identity.
 * It intentionally exposes only the two file operations needed by the panel.
 */
class PrivilegedFileService : IPrivilegedFileService.Stub() {
    override fun copyFile(sourcePath: String, destinationPath: String): Boolean {
        return try {
            val source = File(sourcePath)
            val destination = File(destinationPath)
            if (!source.isFile) return false
            destination.parentFile?.let { parent ->
                if (!parent.exists() && !parent.mkdirs() && !parent.exists()) return false
            }
            FileInputStream(source).use { input ->
                FileOutputStream(destination, false).use { output ->
                    input.copyTo(output)
                    output.fd.sync()
                }
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    override fun deleteFile(path: String): Boolean {
        return try {
            val file = File(path)
            !file.exists() || file.delete()
        } catch (_: Throwable) {
            false
        }
    }

    override fun destroy() {
        // Shizuku invokes this reserved AIDL transaction when unbinding the service.
    }
}
