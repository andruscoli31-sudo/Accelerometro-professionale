# Sistema di acquisizione e feedback sonoro del passo

Applicazione Android per acquisire dati da accelerometri (telefono nella fase di prototipo, sensore sul tallone nella fase 3), registrarli in modo anonimo e, nelle fasi successive, analizzare il passo e restituire feedback sonoro.

**Non è un dispositivo medico** e non va usato su pazienti prima della valutazione normativa (fase 6).

## Struttura

- `docs/` : specifica di progetto (fase 0) e roadmap delle fasi.
- `sensing/` : codice Python di sviluppo: modello del campione, sorgenti dati, monitor di salute, scrittura sessioni. È il riferimento per la logica che poi verrà portata in Kotlin.
- `tests/` : test che verificano i criteri di accettazione della specifica.
- `android/` : applicazione Kotlin.
  - `sensing-core/`: logica pura con i test (campione, `SensorSource`, scrittura, monitor di salute, analisi del cammino in `analysis/`, preset in `preset/`, motore sonoro in `audio/`, fasi del passo e calibrazione in `movimento/`, regolarità passo-passo).
  - `ui/`: schermate Jetpack Compose a tre livelli (Semplice, Standard, Esperto), con le immagini di verifica in `src/test/snapshots/`.
  - `app/`: activity, collegamento con sensori, audio e file; `PhoneSource`; schermata Analisi completa.
- `analisi/` : `config.json`, unica configurazione dei parametri dell'analisi (letta da Kotlin e JavaScript), `regolarita.json` (regolarità passo-passo) e `parita.sh` per la prova di parità.
- `design/layout.html` : documento delle schermate e del flusso dell'interfaccia (si apre nel browser).
- `DECISIONI.md` : scelte di progetto su suono, preset, interfaccia, calibrazione e sessioni, con i punti da confermare.
- `docs/web/` : `analisi.html`, versione web dell'analisi per prove rapide (si apre nel browser, nessun dato inviato in rete).

## Principi

1. Nessuna app di terze parti per l'acquisizione: i dati vengono raccolti dal codice di questo progetto.
2. Il codice paziente anonimo (es. `PT_001`) è l'unico identificativo presente nell'app e nei file.
3. Ogni fase si chiude solo quando la verifica indicata nella roadmap passa.

## Test (Python)

```
python3 -m unittest discover -s tests -v
```

I test di replay usano la registrazione di riferimento `2026-12-04_16-06-59.zip`, indicata con la variabile d'ambiente `ZIP_CAMMINATA`. Senza la variabile vengono saltati.

## App Android

Requisiti: Android Studio (con il JDK 17 incluso), Android SDK Platform 35 e Build-Tools 35, un telefono con Android 8.0 o successivo.

- Apri la cartella `android/` in Android Studio ed esegui la configurazione `app` sul telefono.
- Test della logica (non serve il telefono), dalla cartella `android/`:

```
ZIP_CAMMINATA=/percorso/2026-12-04_16-06-59.zip ./gradlew :sensing-core:test :app:testDebugUnitTest
```

- Verifica visiva delle schermate (senza telefono): `./gradlew :ui:verifyPaparazziDebug` confronta le schermate con le immagini salvate; `./gradlew :ui:recordPaparazziDebug` le rigenera.
- I test del suono scrivono esempi ascoltabili in `android/sensing-core/build/audio-demo/` (file WAV).

## Analisi del cammino

Specifica: `docs/analisi-specifica.md`. Lo stesso algoritmo è implementato in Kotlin (`android/sensing-core/.../analysis`) e in JavaScript (`docs/web/analisi-core.js`).

- **App**: scheda *Sessioni* → riascolto (grafico e suono sincronizzati, metriche, regolarità passo-passo); nel livello Esperto, *Analisi completa* apre la schermata *Analisi del cammino*. Sceglie una sessione registrata o apre un file CSV; mostra metriche e grafici; esporta il report in CSV, PDF o testo.
- **Web**: apri `docs/web/analisi.html` nel browser e carica `samples.csv`, lo zip esportato dall'app o un CSV web (`t_ms, ax, ay, az, [agx, agy, agz]`).
- **Prova di parità** Kotlin / JavaScript (richiede JDK e Node.js):

```
ZIP_CAMMINATA=/percorso/2026-12-04_16-06-59.zip analisi/parita.sh
```

Senza `ZIP_CAMMINATA` la parità viene verificata solo sui segnali sintetici. Con `PT_FILE=/percorso/samples.csv` i test Kotlin analizzano anche quel file e stampano il report. I file reali non vanno mai aggiunti al repository.
