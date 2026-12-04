package it.accelerometro

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Esportazione: comprime la cartella della sessione e la offre al menu di condivisione
 * di Android. Nessun invio automatico in rete: decide l'utente dove mandarla.
 */
object SessionExporter {
    /** Crea lo zip nella cache dell'app. Da chiamare fuori dal thread della UI. */
    fun creaZip(context: Context, cartellaSessione: File): File {
        val dir = File(context.cacheDir, "export").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val zip = File(dir, "${cartellaSessione.name}.zip")
        ZipOutputStream(zip.outputStream().buffered()).use { out ->
            cartellaSessione.listFiles()?.sortedBy { it.name }?.filter { it.isFile }?.forEach { f ->
                out.putNextEntry(ZipEntry("${cartellaSessione.name}/${f.name}"))
                f.inputStream().use { it.copyTo(out) }
                out.closeEntry()
            }
        }
        return zip
    }

    fun intentCondivisione(context: Context, zip: File, titolo: String): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", zip)
        val invio = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(invio, titolo)
    }
}
