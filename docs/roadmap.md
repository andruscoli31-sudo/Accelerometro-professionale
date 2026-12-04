# Roadmap

| Fase | Obiettivo | Verifica di chiusura | Stato |
|---|---|---|---|
| 0 - Specifica | Decisioni fissate | Documento approvato | Completata |
| 0b - Calibrazione | τ e W_min da dati reali | τ da 30 s fermo; W_min da camminate contate sul video | τ provvisorio fatto; W_min da fare |
| 1 - Impalcatura hardware | SensorSource, ReplaySource, PhoneSource, monitor, CSV e meta.json | 10 minuti a 95 Hz o più senza buchi oltre 20 ms; replay identico | Python avviata; Android da fare |
| 2 - Pipeline live e interfaccia | Buffer, grafico, avvio/stop/salvataggio | 10 minuti di grafico fluido, nessun campione perso | Da fare |
| 3 - Sensore sul tallone | IMU con giroscopio, BleImuSource | Frequenza verificata, buchi sotto soglia, confronto con video | Da fare |
| 4 - Analisi cinematica | Eventi del passo, segmentazione, fasi a zero | Errore sugli eventi contro video etichettato | Da fare |
| 5 - Feedback sonoro | Mappatura suono, motore audio | Latenza end-to-end misurata; mappatura documentata | Da fare |
| 6 - Validazione e prodotto | Studio pilota, revisione normativa | Protocollo approvato; valutazione come dispositivo medico | Da fare |
