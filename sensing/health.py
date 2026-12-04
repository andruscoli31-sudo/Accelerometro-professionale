"""Monitor di salute del flusso: frequenza, jitter, buchi (sezione 3 della specifica)."""
import math
from dataclasses import dataclass, field
from typing import List


@dataclass
class HealthReport:
    campioni: int = 0
    frequenza_hz: float = 0.0
    jitter_ms: float = 0.0
    buchi_20ms: int = 0
    max_buco_ms: float = 0.0
    alert: List[str] = field(default_factory=list)


class StreamHealthMonitor:
    """Soglie della specifica: frequenza minima 95 Hz, buchi massimi 20 ms."""

    FREQ_MIN_HZ = 95.0
    BUCO_MAX_MS = 20.0

    def __init__(self):
        self._ultimo = None
        self._deltas_ms = []
        self._primo = None

    def aggiorna(self, t_ns: int) -> None:
        if self._primo is None:
            self._primo = t_ns
        if self._ultimo is not None:
            self._deltas_ms.append((t_ns - self._ultimo) / 1e6)
        self._ultimo = t_ns

    def rapporto(self) -> HealthReport:
        n = len(self._deltas_ms) + (1 if self._primo is not None else 0)
        r = HealthReport(campioni=n)
        if not self._deltas_ms:
            return r
        durata_s = (self._ultimo - self._primo) / 1e9
        r.frequenza_hz = len(self._deltas_ms) / durata_s if durata_s > 0 else 0.0
        media = sum(self._deltas_ms) / len(self._deltas_ms)
        var = sum((d - media) ** 2 for d in self._deltas_ms) / len(self._deltas_ms)
        r.jitter_ms = math.sqrt(var)
        r.buchi_20ms = sum(1 for d in self._deltas_ms if d > self.BUCO_MAX_MS)
        r.max_buco_ms = max(self._deltas_ms)
        if r.frequenza_hz < self.FREQ_MIN_HZ:
            r.alert.append(f"frequenza {r.frequenza_hz:.1f} Hz sotto {self.FREQ_MIN_HZ} Hz")
        if r.buchi_20ms > 0:
            r.alert.append(f"{r.buchi_20ms} buchi sopra {self.BUCO_MAX_MS} ms (max {r.max_buco_ms:.1f} ms)")
        return r
