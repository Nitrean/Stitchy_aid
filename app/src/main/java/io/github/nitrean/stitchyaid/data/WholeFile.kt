package io.github.nitrean.stitchyaid.data

import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Writes [bytes] to a temporary file first and then puts it in the place of [target], so a crash, a flat
 * battery or a full device never leaves half a file, and never costs the one that was there.
 */
internal fun writeWhole(target: File, bytes: ByteArray) {
    target.parentFile?.mkdirs()
    val tmp = File(target.path + ".tmp")
    try {
        FileOutputStream(tmp).use { it.write(bytes); it.fd.sync() }
        if (!tmp.renameTo(target)) throw IOException("Couldn't replace ${target.name}")
    } catch (e: IOException) {
        tmp.delete()
        throw e
    }
}
