"""Modello del campione unificato (fase 1, sezione 3 della specifica)."""
from dataclasses import dataclass
from typing import Optional


@dataclass(frozen=True)
class Sample:
    t_ns: int                 # nanosecondi monotoni
    sensor_id: str
    ax: float
    ay: float
    az: float
    gx: Optional[float] = None  # opzionali nella v1
    gy: Optional[float] = None
    gz: Optional[float] = None
