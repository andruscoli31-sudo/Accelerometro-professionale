package it.accelerometro

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import it.accelerometro.analisi.AnalisiActivity
import it.accelerometro.app.AppViewModel
import it.accelerometro.ui.AppRoot
import it.accelerometro.ui.TemaApp

/**
 * Activity unica: mostra [AppRoot] (modulo :ui) con lo stato del [AppViewModel].
 * Qui restano solo i collegamenti con il sistema: condivisione, schermo acceso, audio in primo piano.
 */
class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        vm.onCondividi = { zip ->
            startActivity(SessionExporter.intentCondivisione(this, zip, getString(R.string.titolo_condivisione)))
        }
        vm.onSchermoAcceso = { on ->
            if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        vm.onAnalisiCompleta = { id -> startActivity(Intent(this, AnalisiActivity::class.java).putExtra("sessione", id)) }
        setContent { TemaApp { AppRoot(vm.stato, vm) } }
    }

    override fun onStart() { super.onStart(); vm.inPrimoPiano(true) }
    override fun onStop() { vm.inPrimoPiano(false); super.onStop() }

    override fun onDestroy() {
        vm.onCondividi = null; vm.onSchermoAcceso = null; vm.onAnalisiCompleta = null
        super.onDestroy()
    }
}
