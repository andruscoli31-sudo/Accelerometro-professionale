package it.accelerometro.sensing.analysis

import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipFile
import kotlin.math.abs

/**
 * 1. Scrive gli ingressi e i risultati Kotlin in build/parita/, per il confronto con JavaScript
 *    (analisi/parita.sh esegue node docs/web/test/parita.mjs).
 * 2. Analizza i file reali solo se ZIP_CAMMINATA o PT_FILE è impostata (nessun dato nel repository).
 */
class ParitaETestRealiTest {
    private val dir = File("build/parita")

    @Test
    fun scriviCasiPerLaParita() {
        val input = File(dir, "input").apply { mkdirs() }
        val kotlin = File(dir, "kotlin").apply { mkdirs() }
        // Toglie i casi sintetici di esecuzioni precedenti che non esistono più.
        val casi = Sintetici.casi()
        for (f in input.listFiles().orEmpty().toList() + kotlin.listFiles().orEmpty().toList()) {
            val nome = f.nameWithoutExtension
            if (nome != "riferimento" && nome !in casi) f.delete()
        }
        for ((nome, o) in casi) {
            val testo = Sintetici.csv(o)
            File(input, "$nome.csv").writeText(testo)
            val r = AnalisiCammino().analizza(Registrazione.leggiCsv(testo))
            File(kotlin, "$nome.json").writeText(r.toJson())
        }
        scriviCasiRegolarita(casi.keys)
    }

    /**
     * Regolarità passo-passo: per ogni caso sintetico i tempi dei picchi del metodo A, più
     * sequenze di tempi costruite a mano per i casi limite (intervalli fuori intervallo, troppo pochi).
     */
    private fun scriviCasiRegolarita(casiAnalisi: Set<String>) {
        val out = File(dir, "regolarita").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val tempi = LinkedHashMap<String, DoubleArray>()
        for (nome in casiAnalisi) {
            val testo = File(dir, "input/$nome.csv").readText()
            tempi["picchi_$nome"] = AnalisiCammino().analizza(Registrazione.leggiCsv(testo)).picchi.tempi
        }
        tempi["limite_vuoto"] = DoubleArray(0)
        tempi["limite_un_intervallo"] = doubleArrayOf(1.0, 2.1)
        tempi["limite_con_pause"] = doubleArrayOf(0.5, 1.6, 2.7, 6.0, 7.1, 8.25, 8.4, 9.5, 10.62)
        for ((nome, t) in tempi) {
            val r = Regolarita.calcola(t)
            File(out, "$nome.json").writeText(it.accelerometro.sensing.Json.scrivi(linkedMapOf("tempi" to t.toList(), "risultato" to r.toMap())))
        }
    }

    /** Converte lo zip Sensor Logger di riferimento (solo test) nel formato dell'app. */
    private fun daSensorLogger(percorso: String): String {
        ZipFile(percorso).use { z ->
            fun leggi(nome: String, id: String): List<Pair<Long, String>> {
                val e = z.getEntry(nome) ?: return emptyList()
                val righe = z.getInputStream(e).bufferedReader().readLines()
                val h = righe[0].split(",")
                val it = h.indexOf("time"); val ix = h.indexOf("x"); val iy = h.indexOf("y"); val iz = h.indexOf("z")
                return righe.drop(1).filter { r -> r.isNotBlank() }.map { r ->
                    val c = r.split(",")
                    c[it].toLong() to "${c[it]},$id,${c[ix]},${c[iy]},${c[iz]},,,"
                }
            }
            val tutte = leggi("Accelerometer.csv", "linear_acc") + leggi("TotalAcceleration.csv", "acc")
            return "t_ns,sensor_id,ax,ay,az,gx,gy,gz\r\n" + tutte.sortedBy { it.first }.joinToString("") { it.second + "\r\n" }
        }
    }

    private fun stampa(nome: String, r: RisultatoAnalisi) {
        println("== $nome")
        println(Report.testo(r))
    }

    @Test
    fun registrazioneDiRiferimento() {
        val p = System.getenv("ZIP_CAMMINATA") ?: ""
        assumeTrue("file di test non disponibile: imposta ZIP_CAMMINATA", p.isNotEmpty() && File(p).isFile)
        val testo = daSensorLogger(p)
        File(dir, "input").mkdirs()
        File(dir, "input/riferimento.csv").writeText(testo)
        val r = AnalisiCammino().analizza(Registrazione.leggiCsv(testo))
        File(dir, "kotlin").mkdirs()
        File(dir, "kotlin/riferimento.json").writeText(r.toJson())
        stampa("riferimento", r)
        val a = r.metriche["cadenza_picchi"] as Double?
        val b = r.metriche["cadenza_zero"] as Double?
        println("cadenza picchi $a, zero $b")
        assertTrue("nessuna finestra di cammino accettata", (r.qualita["finestre_accettate"] as Int) > 0)
        assertTrue("criterio 9.3: differenza di cadenza tra i metodi ≤ 5 passi/min (picchi $a, zero $b)",
            a != null && b != null && abs(a - b) <= 5.0)
    }

    @Test
    fun filePaziente() {
        val p = System.getenv("PT_FILE") ?: ""
        assumeTrue("file non indicato: imposta PT_FILE", p.isNotEmpty() && File(p).isFile)
        val r = AnalisiCammino().analizza(Registrazione.leggiCsv(File(p).readText()))
        stampa(File(p).name, r)
    }
}
