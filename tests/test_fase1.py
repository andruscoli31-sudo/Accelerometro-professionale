"""Criteri di verifica della fase 1 sui nostri file reali (zip Sensor Logger).

Esegui dalla radice del progetto:  python3 -m unittest discover -s tests -v

Registrazione di riferimento ufficiale per la fase 1: 2026-12-04_16-06-59.zip
(Sensor Logger, camminata; 3012 campioni, ~98,5 Hz, 2 buchi sopra 20 ms).
Il percorso dello zip si imposta con la variabile d'ambiente ZIP_CAMMINATA, ad esempio:
    ZIP_CAMMINATA=/percorso/2026-12-04_16-06-59.zip python3 -m unittest discover -s tests -v
Se la variabile non è impostata o il file non esiste, i test vengono saltati.
"""
import csv
import os
import sys
import tempfile
import unittest
import zipfile

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))

from sensing.health import StreamHealthMonitor
from sensing.source import ReplaySource
from sensing.writer import SessionWriter

ZIP_CAMMINATA = os.environ.get("ZIP_CAMMINATA", "")


class ReplayTest(unittest.TestCase):
    def test_replay_e_salute(self):
        if not os.path.exists(ZIP_CAMMINATA):
            self.skipTest("file di test non disponibile: imposta ZIP_CAMMINATA")
        cartella = tempfile.mkdtemp(prefix="sessione_")
        writer = SessionWriter(cartella, "PT_001", {"sorgente": "replay", "fonte": "2026-12-04_16-06-59"})
        monitor = StreamHealthMonitor()

        def on_sample(s):
            monitor.aggiorna(s.t_ns)
            writer.scrivi(s)

        ReplaySource(ZIP_CAMMINATA).start(on_sample)
        writer.chiudi()
        rep = monitor.rapporto()
        print("\n", rep)

        # Criterio: frequenza >= 95 Hz. Il replay di un file reale deve riportare
        # esattamente i buchi presenti nella registrazione di riferimento 16-06-59 (2 sopra 20 ms): il monitor non li nasconde.
        self.assertGreaterEqual(rep.frequenza_hz, 95.0)
        self.assertEqual(rep.buchi_20ms, 2, "buchi attesi nel file: 2; trovati: " + str(rep.alert))

    def test_replay_identico_al_sorgente(self):
        """Il CSV in uscita contiene gli stessi istanti e gli stessi valori del file di partenza."""
        if not os.path.exists(ZIP_CAMMINATA):
            self.skipTest("file di test non disponibile: imposta ZIP_CAMMINATA")
        cartella = tempfile.mkdtemp(prefix="sessione_")
        writer = SessionWriter(cartella, "PT_002", {"sorgente": "replay"})
        ReplaySource(ZIP_CAMMINATA).start(writer.scrivi)
        writer.chiudi()

        with zipfile.ZipFile(ZIP_CAMMINATA) as z:
            with z.open("Accelerometer.csv") as f:
                orig = list(csv.DictReader(f.read().decode("utf-8").splitlines()))
        with open(os.path.join(cartella, "samples.csv"), encoding="utf-8") as f:
            out = list(csv.DictReader(f))

        self.assertEqual(len(orig), len(out))
        for a, b in zip(orig, out):
            self.assertEqual(int(a["time"]), int(b["t_ns"]))
            self.assertAlmostEqual(float(a["x"]), float(b["ax"]), places=9)
            self.assertAlmostEqual(float(a["y"]), float(b["ay"]), places=9)
            self.assertAlmostEqual(float(a["z"]), float(b["az"]), places=9)

    def test_codice_paziente_anonimo(self):
        with self.assertRaises(ValueError):
            SessionWriter(tempfile.mkdtemp(), "Mario Rossi", {})


if __name__ == "__main__":
    unittest.main()
