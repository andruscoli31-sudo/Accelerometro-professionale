# Istruzioni per Claude Code

Leggi questo file all'inizio di ogni sessione. Le decisioni di progetto sono in `docs/` e non vanno cambiate senza approvazione.

## Ruoli

- L'utente (Andrea) decide, approva le pull request e fornisce i dati reali.
- Claude Code scrive il codice per una issue alla volta, su un branch dedicato.
- Non fare merge su `main`. Apri una pull request e attendi l'approvazione.

## Regole non negoziabili

1. **Nessuna app di terze parti per l'acquisizione.** Non usare Sensor Logger o simili nel codice di produzione. I file Sensor Logger in `tests/` sono solo dati di riferimento.
2. **Hardware Abstraction Layer**: la logica applicativa dipende solo dall'interfaccia `SensorSource` (start, stop, flusso di `Sample`). Non importare mai classi specifiche di un sensore fuori da `sensing/source`.
3. **Modello del campione fisso**: `t_ns` (Long, nanosecondi monotoni), `sensor_id`, `ax`, `ay`, `az`, e `gx`, `gy`, `gz` nullable. Non cambiarlo senza aggiornare la specifica.
4. **Accelerazione zero**: il riferimento è `TYPE_LINEAR_ACCELERATION`. Salvare sempre anche `TYPE_ACCELEROMETER` e il giroscopio, se presente.
5. **Frequenza**: campionamento con periodo esplicito di 10.000 µs. Non usare `SENSOR_DELAY_FASTEST`.
6. **Monitor di salute obbligatorio**: segnala frequenza sotto 95 Hz e buchi sopra 20 ms.
7. **Scrittura asincrona**: mai scrivere su disco dal thread dei sensori, mai `flush()` per singolo campione.
8. **Privacy**: nessun dato anagrafico nell'app o nei file. Solo codici anonimi.
9. **Parametri di soglia configurabili**: `tau` e `W_min` sono parametri, non costanti nel codice. Valori attuali: τ = 0,14 m/s² per il sensore nel calzino (provvisorio), W_min = 80–100 ms (provvisorio).

## Come lavorare su una issue

1. Leggi la issue e i criteri di verifica.
2. Crea il branch `feature/<numero-issue>-<breve-descrizione>`.
3. Scrivi il codice e i test. Esegui `python3 -m unittest discover -s tests -v` (Python) e i test Android quando presenti.
4. Apri una pull request con: cosa è stato fatto, quali criteri della fase sono verificati, cosa resta aperto.
5. Non chiudere la issue: la chiude l'utente dopo la revisione.

## Cosa non fare

- Non modificare i file in `docs/` senza una issue esplicita.
- Non aggiungere dipendenze senza indicarlo nella pull request.
- Non inventare dati di prova: usa solo i file registrati indicati nel progetto.
- Non dichiarare un criterio soddisfatto se il test non è stato eseguito.
