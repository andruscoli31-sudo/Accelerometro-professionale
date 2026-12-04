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
        val dir = cartellaExport(context)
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

    /** Cartella della cache condivisibile tramite FileProvider (vedi res/xml/file_paths.xml). */
    fun cartellaExport(context: Context): File = File(context.cacheDir, "export").apply { mkdirs() }

    fun intentCondivisione(context: Context, file: File, titolo: String, mime: String = "application/zip"): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val invio = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(invio, titolo)
    }
}
