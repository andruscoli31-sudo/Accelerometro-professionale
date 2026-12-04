# App Android

Contiene per ora solo la **schermata Analisi** (fase di analisi del cammino, vedi `docs/analisi-specifica.md`).
L'acquisizione dai sensori (fase 1, parte Android) non è ancora implementata.

- Libreria di analisi: `../sensing-core/analysis` (Kotlin puro), inclusa come build composita.
- Parametri: `../analisi/config.json`, copiato negli asset dell'app.
- Nessun permesso nel manifest (nessun accesso a Internet). I file si aprono e si salvano
  con il selettore di sistema.
- Grafici disegnati con `Canvas` nativo, nessuna libreria di terze parti.
- Storico: cartelle `sessioni/<nome>/samples.csv` (+ `meta.json`) nella memoria dell'app,
  stesso formato scritto da `sensing/writer.py`.

Compilazione (richiede Android SDK, ad esempio da Android Studio):

```
cd android
./gradlew assembleDebug
```
