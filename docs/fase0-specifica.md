# Fase 0 - Specifica

Data: 4 dicembre 2026. Stato: approvata dall'utente.

## Decisioni

| Tema | Decisione |
|---|---|
| Piattaforma | Android nativo in Kotlin; C++/Oboe per l'audio dalla fase 5 |
| Riferimento accelerazione zero | `TYPE_LINEAR_ACCELERATION`; salvati anche `TYPE_ACCELEROMETER` e giroscopio |
| Frequenza | Periodo esplicito 10.000 µs |
| Scenari v1 | Camminata (primario), movimenti del tronco (controllo). Corsa rinviata |
| Sensore definitivo | Sul tallone, con giroscopio, 100–200+ Hz |
| Acquisizione | Interna all'app. Nessuna app di terze parti |
| Anonimizzazione | Codice paziente anonimo (es. PT_001) |

## Modello del campione

`t_ns` (Long), `sensor_id`, `ax`, `ay`, `az`, `gx`, `gy`, `gz` (nullable nella v1).

## Parametri di soglia (provvisori)

- Piano rigido, fermo: τ = 1,2 × P99 = 0,041 m/s².
- Nel calzino, in piedi fermo: τ = 1,2 × P99 = 0,135 m/s². Valore scelto provvisoriamente: 0,14 m/s².
- W_min: 80–100 ms, da tarare sulle camminate con video di riferimento.

## Criteri di accettazione (fase 1)

- Frequenza dal vivo di almeno 95 Hz per 10 minuti.
- Nessun buco sopra 20 ms nel flusso dal vivo.
- Replay dei dati registrati identico byte per byte.
- Codice paziente anonimo, nessun dato anagrafico nei file.
