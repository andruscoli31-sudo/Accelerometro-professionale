"""Scrittura CSV e meta.json. Il codice paziente e l'unico identificativo (sezione 3)."""
import csv
import json
import os
from typing import Dict

from .sample import Sample

COLONNE = ["t_ns", "sensor_id", "ax", "ay", "az", "gx", "gy", "gz"]


class SessionWriter:
    def __init__(self, cartella: str, codice_paziente: str, metadati: Dict):
        if not codice_paziente.replace("_", "").isalnum():
            raise ValueError("codice paziente non valido: usa solo lettere, cifre e underscore")
        os.makedirs(cartella, exist_ok=True)
        self.cartella = cartella
        self._f = open(os.path.join(cartella, "samples.csv"), "w", newline="", encoding="utf-8")
        self._w = csv.writer(self._f)
        self._w.writerow(COLONNE)
        self._meta = {"codice_paziente": codice_paziente, **metadati}
        self._n = 0

    def scrivi(self, s: Sample) -> None:
        self._w.writerow([s.t_ns, s.sensor_id, repr(s.ax), repr(s.ay), repr(s.az),
                          "" if s.gx is None else repr(s.gx),
                          "" if s.gy is None else repr(s.gy),
                          "" if s.gz is None else repr(s.gz)])
        self._n += 1

    def chiudi(self) -> None:
        self._f.close()
        self._meta["campioni"] = self._n
        with open(os.path.join(self.cartella, "meta.json"), "w", encoding="utf-8") as f:
            json.dump(self._meta, f, indent=2, ensure_ascii=False)
