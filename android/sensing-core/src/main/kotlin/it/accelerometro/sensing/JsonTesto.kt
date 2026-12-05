package it.accelerometro.sensing

/** Scrittura JSON pubblica per l'app (impostazioni, metadati), con lo stesso formato dei file di sessione. */
object JsonTesto {
    fun scrivi(v: Any?): String = Json.scrivi(v)
}
