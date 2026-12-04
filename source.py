"""Interfaccia astratta SensorSource e sorgente di replay da CSV."""
import csv
import os
import tempfile
import zipfile
from abc import ABC, abstractmethod
from typing import Callable, Iterator, Optional

from .sample import Sample


class SensorSource(ABC):
    @abstractmethod
    def start(self, on_sample: Callable[[Sample], None]) -> None: ...

    @abstractmethod
    def stop(self) -> None: ...


def _apri_csv(percorso: str) -> str:
    """Restituisce il CSV di accelerazione lineare; se riceve uno zip, lo estrae in una cartella nuova."""
    if os.path.isfile(percorso) and zipfile.is_zipfile(percorso):
        tmp = tempfile.mkdtemp(prefix="replay_")
        with zipfile.ZipFile(percorso) as z:
            z.extractall(tmp)
        percorso = tmp
    if os.path.isdir(percorso):
        percorso = os.path.join(percorso, "Accelerometer.csv")
    return percorso


class ReplaySource(SensorSource):
    """Riproduce un CSV registrato (formato Sensor Logger), rispettando i delta temporali.

    speed=0 significa nessuna attesa: utile nei test deterministici.
    """

    def __init__(self, percorso: str, sensor_id: str = "1", speed: float = 0.0):
        self.percorso = _apri_csv(percorso)
        self.sensor_id = sensor_id
        self.speed = speed
        self._attivo = False

    def _leggi(self) -> Iterator[Sample]:
        with open(self.percorso, newline="", encoding="utf-8") as f:
            for r in csv.DictReader(f):
                # Sensor Logger scrive z, y, x nell'ordine: qui li rimettiamo in x, y, z
                yield Sample(
                    t_ns=int(r["time"]),
                    sensor_id=self.sensor_id,
                    ax=float(r["x"]),
                    ay=float(r["y"]),
                    az=float(r["z"]),
                )

    def start(self, on_sample: Callable[[Sample], None]) -> None:
        self._attivo = True
        prev = None
        for s in self._leggi():
            if not self._attivo:
                break
            if self.speed > 0 and prev is not None:
                import time
                time.sleep((s.t_ns - prev) / 1e9 / self.speed)
            prev = s.t_ns
            on_sample(s)

    def stop(self) -> None:
        self._attivo = False
