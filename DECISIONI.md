# Decisioni di progetto: suono, preset, interfaccia a tre livelli

Questo file raccoglie le scelte fatte nel lavoro su suono, preset, interfaccia, calibrazione, regolarità e sessioni (dicembre 2026). Per ogni scelta indica che cosa è stato deciso, perché, e che cosa resta da confermare. Le voci con **⚠ Da confermare** aspettano una decisione di Andrea.

## 0. Punti da confermare

1. **«Afasie» letto come «dissonanze»** (sezione 7). Nella richiesta, in «regolare = consonanza, irregolare = afasie», ho interpretato *afasie* come *dissonanze*. ⚠ Da confermare.
2. **Il codice dell'APK del 5 dicembre non è nel repository** (sezione 1). L'interfaccia è stata ricostruita da zero sopra `sensing-core`. ⚠ Da confermare che vada bene, oppure caricare i sorgenti di quell'APK.
3. **Parametri provvisori** per il riconoscimento delle fasi dal vivo (sezione 6) e per la regolarità (sezione 7). Vanno tarati con camminate filmate.
4. **Verifica con un fisioterapista vero** (sezione 3). La lettura del layout «da fisioterapista non programmatore» l'ho fatta io: serve una persona reale.
5. **Giroscopio** non ancora registrato (sezione 10). Mancanza rispetto alla regola 4 di `CLAUDE.md`, che esisteva già prima di questo lavoro.
6. **Branch e pull request** (sezione 12): il lavoro è sul branch `ccr-ea67ba2f-dz4tgc` e non su `feature/<issue>-…`, perché l'ambiente di sviluppo impone quel nome.
7. **Modifiche in `docs/web/`** senza una issue dedicata (sezione 7.4): sono state fatte per tenere allineati Kotlin e JavaScript, come chiesto nella richiesta.

## 1. Punto di partenza: l'APK e il repository

- L'APK `app-debug` del 5 dicembre contiene schermate (Home, Movimento, Profili, Registrazione, Sensori, Suoni, Analisi), un motore audio e un registro pazienti che **non sono nel repository GitHub**. Il repository contiene `sensing-core` (campione, `SensorSource`, scrittura, salute del flusso, analisi del cammino) e un'app minima.
- Ho decompilato l'APK solo come **riferimento** (per capire che cosa faceva). Non ho copiato codice decompilato.
- **Decisione:** nuova interfaccia e nuovo motore costruiti sopra `sensing-core`, che è la parte verificata dai test e allineata alla specifica. Dal vecchio APK riprendo le idee utili: codici PT_xxx, calibrazione «fermo», blocchi audio da 5 ms, posizioni del sensore.
- Il vecchio AudioTrack con un seno puro e mappatura diretta accelerazione→Hz è sostituito interamente (sezione 5).

## 2. Architettura

Tre moduli Gradle:

| Modulo | Contenuto | Perché |
|---|---|---|
| `:sensing-core` | Logica pura JVM: preset e loro JSON, motore sonoro (`audio/`), modello di movimento e calibrazione (`movimento/`), regolarità (`analysis/Regolarita.kt`), analisi della specifica (invariata) | Si prova con test veloci senza telefono; nessuna dipendenza Android |
| `:ui` | Schermate Jetpack Compose. Ricevono uno `StatoApp` e chiamano `Azioni`: nessun sensore e nessun audio | Le schermate si fotografano con stati di esempio (Paparazzi) senza emulatore |
| `:app` | `MainActivity`, `AppViewModel`, `MotoreAudio` (AudioTrack), `Archivio` (file), `PhoneSource` | Solo il collegamento con Android |

- **Regola 2 (HAL)**: `AppViewModel` usa solo `SensorSource` e `Sources`; le classi dei sensori restano in `source/`.
- **Regola 7 (scrittura asincrona)**: il thread dei sensori fa solo questo: monitor, modello di movimento, coda audio, coda di scrittura (`AsyncSampleWriter`). Nessun `flush()` per singolo campione.
- **Regola 5**: periodo esplicito di 10.000 µs, come prima (`PhoneSource`, invariato).
- **Regola 6**: il monitor di salute alimenta l'indicatore di qualità dal vivo (frequenza sotto 95 Hz, buchi oltre 20 ms).
- **Regola 8**: nessun dato anagrafico. I pazienti sono solo codici `PT_` più tre cifre, verificati in `SessionWriter`. Il manifest non ha il permesso INTERNET.
- **Multisensore**: il preset contiene una lista di `SlotSensore` (posizione e lato) e il modello di movimento è un'interfaccia (`ModelloMovimento`). Oggi esiste solo `TrackerTallone`. Polso, braccio, ombelico, caviglia e tronco compaiono nell'elenco come «in arrivo» e non sono selezionabili. Per aggiungere una posizione servono un nuovo `ModelloMovimento` e una sorgente con più `sensor_id`. Il formato dei file non cambia.

### Dipendenze aggiunte (tutte AndroidX/Google, licenza Apache 2.0)

- Jetpack Compose (BOM 2024.12.01: ui, foundation, material3), `activity-compose` 1.9.3, `lifecycle-viewmodel-compose` 2.8.7. **Perché:** un'interfaccia a tre livelli con molti stati si scrive e si mantiene molto meglio in Compose che con XML. È lo strumento standard di Android.
- Plugin Kotlin Compose 2.0.21 e Android Library 8.7.3 (stesse versioni del progetto).
- Paparazzi 1.3.5 (Cash App, Apache 2.0), **solo per i test**: produce le immagini delle schermate senza emulatore. Non entra nell'APK.
- Carattere **Atkinson Hyperlegible** (Braille Institute, SIL Open Font License 1.1), incluso con la licenza in `ui/src/main/assets/`.
- **Nessuna libreria di acquisizione** di terze parti e nessuna libreria audio: la sintesi è scritta nel progetto.

## 3. Interfaccia a tre livelli

Documento di progetto: `design/layout.html` (schermate, flusso, colori, glossario). È stato scritto **prima** dell'implementazione e usato per controllarla.

- **Selettore del livello sempre visibile** in alto: Semplice, Standard, Esperto. Basta un tocco, si torna indietro con un tocco, e nessuna regolazione viene persa cambiando livello.
- **Semplice:** quattro schede di preset, un grande pulsante Avvia/Ferma, la qualità del segnale, «Calibra il sensore». Il volume è nella barra audio.
- **Standard:** grafico dal vivo con le bande colorate delle fasi, chip degli assi e delle fasi (tocco = suona/muto, tocco lungo = solo), cicli al minuto, tempo, contatti, regolarità.
- **Esperto:** tutti i parametri del suono e del riconoscimento delle fasi, più frequenza, buchi e differenza tra passi.
- **Niente di nascosto in silenzio:** se il preset ha regolazioni attive che il livello corrente non mostra (per esempio una fase in solo), compare la riga «N regolazioni esperte attive · Mostra».
- **Barra audio sempre visibile** sopra le schede: interruttore, nome del preset attivo (tocco = cambia preset), volume, «Prova».
- **Verifica di comprensibilità:** in `design/layout.html` c'è una tabella con il percorso di una fisioterapista che non programma (avviare, cambiare suono, escludere una fase, riascoltare). La verifica l'ho fatta io sulle schermate. ⚠ Da ripetere con una persona reale.

## 4. Preset

- Un preset contiene: posizione del sensore, asse principale, stato di ogni asse e di ogni fase (muto/solo), timbro, registro e livello di ogni fase, **tutti** i parametri del suono, il grafico e le soglie di movimento.
- Operazioni: nuovo, modifica, duplica («(copia)»), rinomina, elimina, imposta come predefinito (★), ripristina i valori originali (solo per i preset forniti).
- **Avvio con un tocco:** all'apertura il preset attivo è quello usato l'ultima volta, oppure il predefinito; «Avvia» parte subito con quello.
- L'ultimo preset non si può eliminare. Se si elimina il predefinito, il primo della lista diventa predefinito.
- Quattro preset forniti: *Passo morbido* (predefinito), *Spinta chiara*, *Ritmo regolare* (bordone e armonia), *Solo appoggio* (oscillazione muta).
- **Formato:** `preset.json` (versione del formato, preset predefinito, lista). Le chiavi mancanti prendono i valori predefiniti e i valori fuori intervallo vengono riportati nei limiti (`valida()`). Un file danneggiato viene messo da parte (`preset.danneggiato.json`) e non fa crashare l'app.
- **Editor:** ogni modifica si sente subito. **Ogni cursore suona un'anteprima quando lo si lascia**, con il valore appena impostato: un ciclo di passo simulato, non sovrapposto se una camminata è in corso.

## 5. Motore sonoro

Tutto in `sensing-core/.../audio`, provato dai test senza telefono. L'app si limita a mandare i blocchi da 5 ms (float, 48 kHz) a un AudioTrack.

### Timbri: sintesi, nessun campione

- **Decisione:** timbri sintetizzati, non campioni registrati. **Perché:** nessun problema di licenza, APK leggero, e ogni parametro (brillantezza, grana, inviluppo) agisce direttamente sul suono.
- Sei timbri: **Legno** (risonatori modali), **Campana morbida** (FM con decadimento lento), **Corda pizzicata** (Karplus-Strong con eccitazione filtrata), **Pad caldo**, **Flauto soffiato** (onda con rumore d'aria), **Seno morbido**.
- **Inviluppi** di attacco e rilascio su ogni nota (i tempi sono «a −60 dB»). Ogni guadagno passa da un livellatore (`Liscio`), quindi i cambi di preset, mute/solo e parametri **non fanno clic**: lo verificano i test (salto massimo tra campioni confrontato con il segnale di riferimento).

### Strati del suono

1. **Voce continua** per ogni asse udibile: segue l'accelerazione. Altezza, brillantezza e volume cambiano con essa.
2. **Nota di fase** all'inizio di ogni fase, con timbro e registro propri:
   - Contatto: legno grave;
   - Appoggio: pad grave;
   - Metà appoggio: campana media;
   - Spinta: corda acuta;
   - Oscillazione: flauto acuto.

   **Perché:** cinque timbri in cinque registri diversi si distinguono a orecchio. I test misurano il centroide spettrale: circa 470, 620, 1380, 2100 e 1760 Hz.
3. **Grana** dal jerk: brevi granuli di rumore filtrato, tanto più fitti quanto più brusco è il cambio di accelerazione.
4. **Bordone** facoltativo e **armonia dalla regolarità** (sezione 7).
5. **Riverbero** leggero (Freeverb semplificato) con dosaggio asciutto/riverberato e dimensione della stanza.
6. **Master:** volume × volume massimo × normalizzazione, poi un **limitatore** con 2 ms di anticipo e saturazione morbida (tetto −1 dBFS).

### Mappature

- **Accelerazione → altezza** su scala logaritmica delle frequenze tra «nota più bassa» e «nota più alta». **Quantizzazione** da 0 (continuo, scivola) a 1 (salta sulle note della scala). Scale disponibili: pentatonica, maggiore, dorica, lidia, su una tonica scelta.
- **Accelerazione → brillantezza** (filtro passa-basso tra «filtro chiuso» e «filtro aperto») e **→ volume** (dinamica), ciascuna con la sua **curva di risposta**:
  - lineare;
  - logaritmica: `ln(1+9u)/ln 10`;
  - esponenziale: `(e^{3u}−1)/(e³−1)`.
- X, Y e Z hanno segno (zero al centro dell'intervallo); |a| parte da zero.
- **Jerk → grana**, con un «jerk a fondo scala» regolabile.

### Sicurezza uditiva

- **Volume massimo** per preset (predefinito 80%).
- **Intervallo di frequenze consentito** (predefinito 80–2500 Hz). Ogni nota, anche delle anteprime, viene riportata dentro l'intervallo.
- **Limitatore** sempre attivo.
- **Normalizzazione tra preset**: il livello RMS di ciascun preset viene misurato su un cammino simulato e riportato a un valore comune, con guadagno tra 0,3 e 3. Nei test il rapporto tra il preset più forte e il più debole resta sotto 1,6.
- Se i dati dal vivo si interrompono per 0,4 s, tutte le note si chiudono: niente suoni appesi.

## 6. Riconoscimento delle fasi dal vivo (sensore sul tallone)

- **Perché uno strumento nuovo:** l'analisi della specifica (`docs/analisi-specifica.md`) lavora sul file intero, con filtri a fase zero, quindi non funziona in tempo reale. Per il suono serve un riconoscimento **causale**. La specifica **non è stata cambiata né duplicata**: il nuovo `TrackerTallone` serve solo al suono e al grafico dal vivo. Le metriche delle sessioni vengono sempre dalla specifica.
- Macchina a stati su |a| e jerk (accelerazione lineare):
  - **Contatto** se |a| ≥ soglia d'impatto (6 m/s²) **e** jerk ≥ soglia (250 m/s³), fuori da un periodo refrattario (60% del ciclo, minimo 0,35 s). Il contatto dura 50 ms.
  - **Appoggio**, finché |a| resta sotto τ per W_min: allora **Metà appoggio** (piede fermo).
  - **Spinta** quando |a| supera τ per 30 ms.
  - **Oscillazione** quando |a| supera 4 m/s² o è passato il 30% del ciclo.
  - Se un passaggio manca, intervengono soglie di tempo di riserva (30% e 40% del ciclo).
  - Senza contatti per 2,5 s (o 2,2 cicli) il passo è considerato fermo e il suono delle fasi tace.
- **Regola 9:** τ = 0,14 m/s² e W_min = 90 ms (nell'intervallo 80–100 ms) sono **parametri del preset** (editor Esperto, «Riconoscimento delle fasi»), non costanti. ⚠ Tutte le soglie sono provvisorie: vanno tarate con camminate filmate.
- **Cicli al minuto:** con un solo sensore sul tallone ogni contatto è un ciclo completo dello stesso piede. Per questo dal vivo l'app mostra «cicli/min» e non «passi/min». Nel riascolto le metriche della specifica sono riportate così come sono, con questa nota.

## 7. Regolarità passo-passo e armonia

### 7.1 Perché

Con un solo sensore non esistono un passo destro e uno sinistro, quindi non si può calcolare la simmetria. La richiesta propone di usare la **regolarità tra passi consecutivi**.

### 7.2 Definizione (`analysis/Regolarita.kt`, parametri in `analisi/regolarita.json`)

- Intervalli T tra eventi consecutivi; sono validi quelli tra 0,3 e 2,5 s.
- D = |T(i+1) − T(i)| per ogni coppia di intervalli consecutivi entrambi validi.
- Differenza relativa: `diff_rel_pct = 100 · media(D) / media(T)`.
- Indice: `1 − clamp((diff_rel_pct − 2) / (10 − 2), 0, 1)`. Quindi 1 = sotto il 2% (consonante) e 0 = oltre il 10% (dissonante).
- Serie mobile sugli ultimi 8 intervalli; CV calcolato con la deviazione standard campionaria.
- **Eventi usati:** nel riascolto, i tempi dei picchi del metodo A della specifica; dal vivo, i contatti del tallone.

### 7.3 Nomi

- Nell'interfaccia si chiama sempre **«Regolarità passo-passo»**, accompagnata dalla frase «Quanto si somigliano i cicli consecutivi dello stesso piede. Non è la simmetria sinistra/destra, che richiede due sensori».
- L'«indice di simmetria» della specifica resta «— (richiede due sensori)».

### 7.4 Addendum alla specifica (segnalato)

- La regolarità è un **addendum**, non una modifica: non cambia nessuna formula di `docs/analisi-specifica.md` e usa solo eventi che la specifica già calcola.
- I suoi parametri sono in un file separato (`analisi/regolarita.json`), così `config.json` resta identico e la sua lettura rigorosa non cambia.
- È implementata in modo identico in Kotlin e in JavaScript (`docs/web/analisi-core.js`, funzione `regolarita`). La **prova di parità** (`analisi/parita.sh`) ora confronta anche i 14 casi di regolarità e verifica che la configurazione JavaScript sia uguale a `regolarita.json`.
- La pagina `analisi.html` mostra la regolarità sotto le metriche.
- Questi file in `docs/web/` sono stati modificati senza una issue dedicata, per mantenere l'allineamento Kotlin/JS chiesto nella richiesta. ⚠ Da confermare.

### 7.5 Armonia

- Con un cammino regolare suona una **quinta giusta** (3/2) stabile sopra la tonica.
- Con un cammino irregolare l'intervallo scivola verso **6,4 semitoni**, cioè tra il tritono e la quinta, e una seconda voce stonata fino a 4 Hz produce **battimenti**.
- Con il bordone acceso l'armonia suona sopra il bordone; senza bordone, a ogni contatto suona un breve accordo pad.
- **Verifica nei test:** l'ampiezza dei battimenti misurata è 0,035 con il cammino regolare e 0,096 con quello irregolare simulato (soglia del test: almeno 1,8 volte).
- **«Afasie» → «dissonanze»:** ⚠ interpretazione da confermare.

## 8. Calibrazione del tallone

Due passi, ripetibili quando si vuole:

1. **Fermo in piedi (4 s):** la gravità media dall'accelerometro con gravità dà la **verticale**. Controlli:
   - rumore da fermo ≤ 0,3 m/s² (come nel vecchio APK);
   - gravità tra 8,8 e 10,8 m/s²;
   - frequenza ≥ 95 Hz.
2. **Cammino dritto (8 s):** controlli:
   - passi riconosciuti e piede fermo nella maggior parte degli appoggi;
   - direzione di marcia, dalla componente principale dell'accelerazione orizzontale (come la sezione 3 della specifica);
   - taratura delle soglie d'impatto a metà dei picchi di contatto.

- **Indicatore di qualità** (buona / discreta / scarsa), sempre con il motivo scritto: il colore non è mai l'unica informazione.
- **Effetto della calibrazione:** gli assi vengono ruotati in modo che **Z = verticale, Y = avanti, X = laterale**. Senza calibrazione gli assi sono quelli del sensore. Le soglie d'impatto tarate sostituiscono quelle del preset. Il file grezzo resta **non ruotato**: la calibrazione è salvata nei metadati e viene riapplicata nel riascolto.

## 9. Sessioni

- **Si registra solo con un paziente scelto** (PT_xxx). Senza paziente, la camminata si ascolta ma non si salva («Prova senza salvare»).
- Cartella `sessioni/PT_xxx_AAAAMMGG_hhmmss/`, con:
  - `samples.csv`: formato invariato, accelerazione lineare e con gravità;
  - `meta.json`, che contiene:
    - posizione e lato del sensore, lista dei sensori;
    - **preset completo usato** (con tutti i parametri del suono);
    - calibrazione;
    - configurazione della regolarità;
    - data di inizio e fine;
    - salute del flusso;
    - **cambi di preset durante la sessione**, con il tempo in secondi e il preset completo;
    - riepilogo dal vivo (contatti, regolarità).
- **Riascolto:**
  - il grafico e il suono derivano dagli stessi dati e dallo stesso modello di movimento del dal vivo, con il **preset salvato** con la sessione;
  - il cursore sul grafico segue il suono;
  - trascinare sul grafico seleziona un tratto (riproducibile in loop); toccare un pallino di contatto fa sentire un passo.
- **Confronto tra sessioni:** se le posizioni del sensore sono diverse compare un **avviso** e i valori vengono comunque mostrati affiancati.
- **Esportazione:** zip della cartella tramite il menu di condivisione di Android. Nessun invio automatico.
- Nel livello Esperto, dal riascolto si apre anche la vecchia schermata «Analisi del cammino» completa (tabelle, grafici, report).

## 10. Limiti noti e cose aperte

- **Giroscopio:** `PhoneSource` non lo registra. Il modello del campione (regola 3) non può contenere righe di solo giroscopio senza valori di accelerazione, quindi serve una decisione sul formato (per esempio `sensor_id = gyro` con ax/ay/az vuoti). Non l'ho cambiato perché la regola 3 vieta di modificare il modello senza aggiornare la specifica.
- **App in secondo piano:** senza un servizio in primo piano, Android può rallentare i sensori se lo schermo si spegne. Per ora lo schermo resta acceso durante la camminata. Un servizio in primo piano è il passo successivo.
- **Nessuna prova su telefono:** non avendo un emulatore (manca la virtualizzazione), l'app compilata **non è stata avviata**. La logica è provata dai test, le schermate dalle immagini Paparazzi, il percorso salva→rileggi→riascolta da un test JVM.
- **Dati reali:** il repository non contiene registrazioni dal tallone. I test del suono e del modello di movimento usano il **cammino simulato** di `CamminoSimulato`, solo per verificare proprietà del suono e del formato, mai metriche cliniche. Le soglie vanno tarate con registrazioni vere.

## 11. Design

- **Una sola palette:** l'interfaccia è inchiostro su bianco (bianco su grafite nel tema scuro). Il **colore è riservato ai dati**.
- **Assi:** X rosso `#E5484D`, Y verde `#30A46C`, Z blu `#3E63DD`, |a| inchiostro. Stesso colore nel grafico, nei chip e nell'editor.
- **Fasi:** Contatto arancio `#F76B15`, Appoggio ambra `#FFB224`, Metà appoggio marrone `#A18072`, Spinta magenta `#D6409F`, Oscillazione lavanda `#8E8CD8`. Le bande del grafico usano gli stessi colori al 18%.
- **Eccezione:** i colori semaforo della qualità (verde, ambra, rosso), sempre accompagnati da una parola.
- **Carattere** Atkinson Hyperlegible, progettato per la massima leggibilità. Quattro misure: 28 / 20 / 16 / 13 sp.
- Zone di tocco di almeno 44–48 dp, descrizioni per i lettori di schermo su chip, grafico e pulsanti.
- **Verifica visiva:** 13 immagini in `android/ui/src/test/snapshots/images/` (Semplice, Semplice in corso, Standard, Esperto, Esperto scuro, lista preset, editor Semplice ed Esperto, sessioni, riascolto con avviso di posizione, tre passi di calibrazione). Si rigenerano con `./gradlew :ui:recordPaparazziDebug`.

## 12. Modo di lavorare

- `CLAUDE.md` chiede un branch `feature/<numero-issue>-…` per issue. L'ambiente in cui lavoro impone il branch `ccr-ea67ba2f-dz4tgc`, quindi il lavoro è lì, in un'unica pull request verso `main`, da rivedere e approvare. Non c'è merge su `main`.
- Il documento `design/layout.html` non è stato pubblicato come pagina condivisa (la pubblicazione è stata bloccata). È nel repository: si apre nel browser.
