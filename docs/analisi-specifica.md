# Analisi del cammino sui dati registrati - Specifica

Data: 4 dicembre 2026. Stato: approvata da Andrea (passo 1); aggiornata durante il passo 2 con le modifiche elencate nella sezione 11.

Questa specifica descrive un unico algoritmo, implementato due volte con gli stessi risultati:

- **Kotlin** (`sensing-core/analysis`, libreria pura senza dipendenze Android), usata dall'app Android: versione completa.
- **JavaScript** (`docs/web/analisi.html`), porting fedele della libreria Kotlin: versione depotenziata per prove rapide nel browser.

"Depotenziata" vuol dire meno grafici, meno formati di esportazione e dati di ingresso a circa 60 Hz. **Non** vuol dire un algoritmo diverso: a parità di file in ingresso le due versioni devono dare gli stessi numeri (sezione 9).

> **Nota sulla numerazione delle fasi.** Nel `docs/roadmap.md` attuale la fase 3 è "Sensore sul tallone" e l'analisi cinematica è la fase 4. Questo lavoro è un'analisi preliminare sui dati del telefono, che anticipa parte della fase 4. Il nome del branch (`feature/fase3-analisi`) segue la richiesta di Andrea; la roadmap non viene modificata senza una decisione esplicita.

---

## 1. Dati in ingresso

### 1.1 App Android (`samples.csv` della sessione)

Formato già fissato in fase 0/1 (`sensing/writer.py`, colonne `COLONNE`):

| Colonna | Tipo | Unità | Note |
|---|---|---|---|
| `t_ns` | intero a 64 bit | ns, orologio monotono | non è l'ora del giorno |
| `sensor_id` | stringa | - | identifica il sensore della riga |
| `ax`, `ay`, `az` | reale | m/s² | assi del dispositivo |
| `gx`, `gy`, `gz` | reale o vuoto | rad/s | vuoti se il sensore non ha giroscopio |

Il file contiene righe di più sensori intercalate (regola 4 di `CLAUDE.md`: si salvano linear acceleration, accelerometro e giroscopio). L'analisi usa:

- le righe con `sensor_id = linear_acc` (`TYPE_LINEAR_ACCELERATION`): segnale principale, **senza gravità**;
- le righe con `sensor_id = acc` (`TYPE_ACCELEROMETER`), se presenti: solo per il grafico "con gravità" e per la stima della direzione verticale (sezione 4.0).

> **Da confermare**: i valori di `sensor_id` (`linear_acc`, `acc`, `gyro`) non sono ancora fissati perché la parte Android della fase 1 non esiste. Nella configurazione sono parametri (`ingresso.sensor_id_lineare`, `ingresso.sensor_id_gravita`).

Il file `meta.json` accanto fornisce il codice paziente anonimo, che viene riportato nel report. Nessun altro dato anagrafico.

### 1.2 Pagina web (CSV registrato nel browser)

| Colonna | Tipo | Unità | Fonte (`DeviceMotionEvent`) |
|---|---|---|---|
| `t_ms` | reale | ms | `event.timeStamp` (monotono, origine arbitraria) |
| `ax`, `ay`, `az` | reale | m/s² | `event.acceleration` (senza gravità) |
| `gx`, `gy`, `gz` | reale o vuoto | **rad/s** dopo conversione | `rotationRate.beta`, `.gamma`, `.alpha` |
| `ax_g`, `ay_g`, `az_g` | reale o vuoto, *facoltative* | m/s² | `event.accelerationIncludingGravity` |

Punti fissati dalla specifica W3C ([Device Orientation and Motion, 2025](https://www.w3.org/TR/2025/CRD-orientation-event-20250212/)):

- gli assi del dispositivo sono gli stessi di Android (x a destra dello schermo, y verso l'alto dello schermo, z uscente dallo schermo), quindi le colonne `ax..az` sono confrontabili tra app e web senza rotazioni;
- `rotationRate` è in **gradi/s**: va convertito in rad/s (× π/180) per allinearlo all'app; `alpha` è la rotazione attorno a z, `beta` attorno a x, `gamma` attorno a y;
- la precisione dell'accelerazione può essere **limitata a 0,1 m/s²** dal browser (sezione 8, rischi).

La frequenza tipica è circa 60 Hz e varia col browser. La frequenza misurata va sempre dichiarata nel risultato.

### 1.3 Registrazione Sensor Logger (solo test)

Per i test con file reale si legge anche lo zip di Sensor Logger già usato in fase 1 (`ZIP_CAMMINATA`): `Accelerometer.csv`, colonne `time` (ns), `z`, `y`, `x`, rimappate in `ax, ay, az` come in `sensing/source.py`. Non è un formato di produzione (regola 1 di `CLAUDE.md`).

> **Da verificare sul file**: che `Accelerometer.csv` di Sensor Logger sia senza gravità (in Sensor Logger la gravità dovrebbe essere in file separati). Se include la gravità, i test lo segnalano dal valore medio della magnitudine (≈ 9,8 m/s² invece di ≈ 0).

### 1.4 Lettura dei tempi senza perdita di precisione

Un `t_ns` può superare 2^53 (≈ 9·10^15 ns): succede con i tempi "epoca" di Sensor Logger (≈ 1,7·10^18). In JavaScript un `Number` perde le cifre finali. Regola per entrambe le implementazioni:

1. leggere `t_ns` come intero esatto (`Long` in Kotlin, `BigInt` in JavaScript);
2. sottrarre il primo tempo del file, ottenendo `t_rel_ns`;
3. solo dopo convertire in secondi a doppia precisione: `t = t_rel_ns / 1e9`.

Per la pagina web `t = (t_ms - t_ms[0]) / 1000`.

Campioni con tempo non crescente (uguale o minore del precedente) vengono scartati e contati nel risultato (`campioni_scartati`).

---

## 2. Ricampionamento a 100 Hz

Scopo: portare app (~100 Hz, con jitter) e web (~60 Hz) sulla stessa griglia, così che tutto il resto dell'algoritmo sia identico.

- Griglia: `t_k = k · Δ`, con `Δ = 1 / fs_analisi`, `fs_analisi = 100 Hz`, per `k = 0, 1, …, floor(t_ultimo / Δ)`.
- Valore in `t_k`: interpolazione lineare tra i due campioni originali `(t_i, x_i)` e `(t_{i+1}, x_{i+1})` con `t_i ≤ t_k ≤ t_{i+1}`:

  `x(t_k) = x_i + (x_{i+1} − x_i) · (t_k − t_i) / (t_{i+1} − t_i)`

- Ogni asse (`ax`, `ay`, `az`, e se presenti quelli con gravità) è ricampionato separatamente; la magnitudine si calcola **dopo** il ricampionamento.
- I punti della griglia che coincidono esattamente con un campione prendono il suo valore, anche al bordo di un buco.
- **Buchi**: se `t_{i+1} − t_i > buco_max_ms` (provvisorio: 50 ms, cioè 3 periodi a 60 Hz), i punti della griglia in quell'intervallo vengono marcati **non validi** e non sono interpolati. Le finestre che contengono punti non validi sono escluse (sezione 5.8). Il numero e la durata dei buchi vanno nel risultato.

Il risultato dichiara sempre:

- `fs_ingresso_misurata_hz` = (N − 1) / (t_ultimo − t_primo), come nel monitor di salute della fase 1;
- `fs_analisi_hz` = 100;
- `ingresso_ricampionato_da_bassa_frequenza` = vero se `fs_ingresso_misurata_hz < 95`.

Nota: ricampionare a 100 Hz un segnale a 60 Hz **non aggiunge informazione**. Il contenuto sopra 30 Hz (Nyquist a 60 Hz) resta assente.

---

## 3. Filtro passa-basso

### 3.1 Scelta: Butterworth del 2° ordine, 15 Hz, a fase zero

**Scelto il Butterworth**, non la media mobile, per questi motivi:

1. **Risposta in frequenza**. Una media mobile a 100 Hz con taglio intorno a 15 Hz è lunga circa 3 campioni: lascia passare lobi laterali alti (circa −13 dB) e non attenua bene sopra il taglio. Il Butterworth è piatto in banda passante e scende in modo monotono.
2. **Semplicità comparabile**. Un biquad sono 5 coefficienti e un ciclo di 3 righe; i coefficienti si calcolano con una formula chiusa, uguale in Kotlin e JavaScript (nessuna libreria).
3. **Coerenza con la letteratura**: gli studi sull'accelerometria del tronco usano Butterworth a doppio passaggio (ad es. Doi et al. 2013, 20 Hz).

### 3.2 Coefficienti (trasformazione bilineare con pre-distorsione)

Con `fc = 15 Hz`, `fs = 100 Hz`:

```
K    = tan(π · fc / fs)
norm = 1 / (1 + √2·K + K²)
b0 = K² · norm      b1 = 2·b0      b2 = b0
a1 = 2·(K² − 1) · norm
a2 = (1 − √2·K + K²) · norm

y[n] = b0·x[n] + b1·x[n−1] + b2·x[n−2] − a1·y[n−1] − a2·y[n−2]
```

### 3.3 Fase zero (avanti e indietro)

L'analisi è a posteriori, quindi il filtro si applica due volte (avanti, poi indietro sul risultato invertito). Così i picchi non vengono spostati nel tempo. Effetto: l'ordine diventa 4 e il guadagno a 15 Hz è −6 dB (0,5) invece di −3 dB. Va scritto nel risultato (`filtro.fase_zero = true`).

Bordi, regola esatta per avere parità Kotlin/JS:

- estensione dispari di `pad = 30` campioni a ciascun estremo: `x[−j] = 2·x[0] − x[j]`, `x[N−1+j] = 2·x[N−1] − x[N−1−j]`, per `j = 1..30`;
- stato iniziale "a regime" sul primo valore del segnale esteso: `x[−1] = x[−2] = y[−1] = y[−2] = x_esteso[0]` (il guadagno in continua è 1);
- stessa regola per il passaggio all'indietro; alla fine si tolgono i 30 campioni di ogni lato.

Il filtro si applica a ciascun **tratto valido** (senza buchi) separatamente, mai attraverso un buco.

### 3.4 Quali segnali sono filtrati

| Uso | Segnale |
|---|---|
| Picchi, passaggi per zero, ampiezze, RMS, jerk | filtrato 15 Hz |
| Harmonic ratio | ricampionato **non** filtrato, senza media (le armoniche considerate restano sotto 15 Hz, sezione 5.7) |
| Grafici | a scelta: grezzo ricampionato o filtrato |

---

## 4. Segnali derivati

### 4.0 Assi verticale, antero-posteriore (AP) e medio-laterale (ML)

Le metriche 2 e 7 richiedono un asse "verticale", uno AP e uno ML. Il telefono misura nei **suoi** assi, che coincidono con quelli anatomici solo se il telefono è sempre messo nello stesso modo.

- Default: `verticale = "gravita"`: se è disponibile l'accelerometro con gravità, la verticale è la direzione media della gravità nel segmento valido (media di `ax_g, ay_g, az_g`, normalizzata, versore `u`), e il segnale verticale è `a_v = a · u`. È più robusto rispetto alla posizione del telefono. Non risolve AP e ML.
- Se la gravità non è disponibile (es. file Sensor Logger con il solo `Accelerometer.csv`, o pagina web senza colonne `*_g`) si usa `verticale_ripiego` (default `az`). Il risultato riporta, per ogni segmento, l'asse effettivamente usato e il versore `u`.
- `asse_ap = ay`, `asse_ml = ax` (configurabili).

> **Decisione aperta (D1)**: in che posizione e orientamento sta il telefono durante le registrazioni? Con il telefono verticale in tasca anteriore dei pantaloni, la verticale è circa `ay`, non `az`. Finché non è deciso, si usa la proiezione sulla gravità (ripiego `az`) e il risultato riporta l'asse usato.

### 4.1 Magnitudine

`|a|[n] = √(ax[n]² + ay[n]² + az[n]²)` (m/s²), sull'accelerazione lineare filtrata. Non contiene la gravità, quindi è ≥ 0 e vicina a 0 da fermo.

---

## 5. Metriche

Convenzioni: `N` numero di campioni validi nel cammino, `Δ = 0,01 s`. Deviazione standard **campionaria** (divisore `n − 1`). Tutti i parametri sono provvisori e configurabili (sezione 7).

### 5.1 Cadenza dai picchi della magnitudine

**Rilevamento picchi** (regola deterministica, uguale in Kotlin e JS):

1. massimi locali del segnale `|a|` filtrato: `s[n] > s[n−1]` e `s[n] ≥ s[n+1]`;
2. altezza minima: `s[n] ≥ soglia_picco`, con `soglia_picco = max(media(|a|) + k_picco · ds(|a|), altezza_min)` sul segmento valido, `k_picco = 0,5` e `altezza_min = 0,5 m/s²` (provvisori);
3. distanza minima `d_min = 0,35 s` (35 campioni): si ordinano i candidati per altezza decrescente (a parità, indice minore prima); si tiene un picco se nessun picco già tenuto dista meno di `d_min`.

Ogni picco tenuto è un evento "passo" con tempo `t_p`.

**Cadenza**: `cadenza = 60 / mediana(Δt_p)` in passi/min, dove `Δt_p` sono gli intervalli tra picchi consecutivi nelle finestre di cammino accettate (5.8). Si riporta anche `cadenza_conteggio = 60 · N_picchi / T_cammino`.

Limite: con `d_min = 0,35 s` la cadenza massima rilevabile è circa 171 passi/min.

### 5.2 Cadenza dai passaggi per lo zero dell'asse verticale

Segnale: asse verticale filtrato (4.0). Isteresi `h = 0,2 m/s²`. Macchina a stati:

- stato iniziale "indefinito"; diventa "basso" al primo `x < −h`, "alto" al primo `x > +h`;
- da "basso", quando `x > +h`: **un passo**; stato "alto";
- da "alto", quando `x < −h`: stato "basso" (nessun passo).

Tempo dell'evento: l'ultimo passaggio per lo zero in salita prima di superare `+h`, interpolato linearmente tra i due campioni `x[n−1] ≤ 0 < x[n]`: `t_z = t[n−1] + Δ · (−x[n−1]) / (x[n] − x[n−1])`.

**Cadenza**: come in 5.1, `60 / mediana(Δt_z)`.

Le due cadenze (5.1 e 5.2) sono riportate entrambe; la loro differenza è un controllo di coerenza.

### 5.3 Tempo di passo e di ciclo

Sorgente degli eventi: `eventi = "picchi"` (default) oppure `"zero"`.

- tempo di passo: `T_passo,i = t_{i+1} − t_i` (s)
- tempo di ciclo (stride): `T_ciclo,i = t_{i+2} − t_i` (s)

Si usano solo intervalli con entrambi gli estremi nella stessa sequenza di finestre accettate consecutive. Per ciascuno: media, deviazione standard e coefficiente di variazione `CV = 100 · ds / media` (%), con il numero di intervalli `n`.

### 5.4 Ampiezza di picco per asse e della magnitudine

- Per asse (`ax`, `ay`, `az`, filtrati): per ogni passo (intervallo tra due eventi consecutivi) si prende `max |x|`; si riporta la **mediana** sui passi e il 90° percentile. Unità m/s².
- Magnitudine: mediana delle altezze dei picchi tenuti in 5.1. Unità m/s².

### 5.5 RMS per asse e della magnitudine

Sui campioni filtrati delle finestre accettate:

- per asse: `RMS_x = √( (1/N) Σ (x[n] − x̄)² )`, con `x̄` media sul tratto (m/s²);
- magnitudine: `RMS_|a| = √( (1/N) Σ |a|[n]² )` (m/s², senza sottrarre la media).

### 5.6 Jerk RMS

Derivata a differenze centrali sul segnale filtrato:

`j[n] = (x[n+1] − x[n−1]) / (2Δ)` (m/s³), per ogni asse e per il vettore.

- `RMS_jerk,x = √( (1/N) Σ j_x[n]² )`
- `RMS_jerk = √( RMS_jerk,ax² + RMS_jerk,ay² + RMS_jerk,az² )`

Il filtraggio prima della derivata è indispensabile: la derivata amplifica il rumore. Con dati web quantizzati a 0,1 m/s² il jerk è il valore più sensibile (sezione 8).

### 5.7 Harmonic ratio (AP e ML, e verticale)

Definizione (Smidt 1971, Menz 2003; riassunta in Mazzà et al. 2008):

- AP e verticale: `HR = Σ ampiezze armoniche pari / Σ ampiezze armoniche dispari`
- ML: `HR = Σ dispari / Σ pari`

dove l'armonica fondamentale è la **frequenza del ciclo** (stride), `f_ciclo = cadenza / 120` Hz.

Procedura:

1. finestre di 10 s (1000 campioni) interamente dentro il cammino accettato, consecutive senza sovrapposizione;
2. segnale ricampionato non filtrato, senza media nella finestra;
3. `f_ciclo` dalla cadenza della finestra (eventi della sorgente scelta in 5.3);
4. ampiezza dell'armonica `k`: trasformata di Fourier discreta valutata **esattamente** a `f_k = k · f_ciclo`, `k = 1..K`:
   `A_k = (2/N) · | Σ_n x[n] · e^(−i 2π f_k n Δ) |`
5. `K = 10` armoniche (provvisorio), ridotto se `K · f_ciclo` supera `fc` del filtro o metà della frequenza di ingresso misurata;
6. HR della sessione: mediana degli HR delle finestre, con il numero di finestre.

**Motivazione della DFT alle frequenze esatte invece della FFT a bin**: su 10 s la FFT ha bin di 0,1 Hz, mentre `f_ciclo` (circa 0,8–1,0 Hz) e le sue armoniche cadono quasi sempre tra due bin. Valutare la DFT alle frequenze esatte è la stessa trasformata, senza errore di quantizzazione, ed è più semplice da rendere identica tra Kotlin e JS (nessuna libreria FFT). Il costo, 10 armoniche × 1000 campioni per finestra, è trascurabile.

Se non ci sono finestre di 10 s valide: `HR = null`, con motivo.

**Deviazione dalla letteratura**: Menz usa 20 armoniche, Mazzà 4. Qui 10, perché con dati web a 60 Hz e filtro a 15 Hz le armoniche più alte non sono affidabili.

### 5.8 Finestre di cammino

- Finestre di 2 s (200 campioni), consecutive senza sovrapposizione, allineate all'inizio della griglia.
- Cadenza della finestra: `60 / mediana(intervalli tra eventi con almeno un estremo nella finestra)`.
- **Accettata** se: nessun punto non valido (buco), almeno 2 eventi, e `60 ≤ cadenza ≤ 140` passi/min.
- Finestre accettate consecutive formano un **tratto di cammino**. Le metriche 5.1–5.7 si calcolano solo sui tratti.
- Riportati: numero di finestre, finestre accettate, tempo totale di cammino (s), elenco dei tratti (inizio, fine).

Per il grafico "cadenza nel tempo": barre su finestre di 10 s, cadenza = `60 / mediana(intervalli)` nella finestra, vuota se la finestra non contiene almeno 3 eventi accettati.

### 5.9 Indice di simmetria

`SI = 100 · |X_sx − X_dx| / (0,5 · (X_sx + X_dx))` (%) (Robinson et al. 1987), con `X` una metrica per lato (es. tempo di passo, ampiezza di picco).

Nella versione a un sensore il campo esiste nel risultato ma vale `null` con motivo `"richiede due sensori"`. Non si tenta di dedurre destro e sinistro da passi alterni.

---

## 6. Valori di riferimento

Attenzione: quasi tutti i riferimenti pubblicati usano un sensore fissato **sul tronco** (L3–L5 o sterno), non un telefono in tasca. Servono come ordine di grandezza, non come soglie cliniche.

| Metrica | Riferimento | Fonte |
|---|---|---|
| Cadenza | ≥ 100 passi/min = intensità moderata negli adulti sani; camminata a passo svelto spontaneo 124 ± 8 passi/min | Tudor-Locke et al., *Br J Sports Med* 2018;52:776–788 ([PMC6029645](https://pmc.ncbi.nlm.nih.gov/articles/PMC6029645)) |
| Tempo di passo / ciclo | derivato dalla cadenza: a 100–120 passi/min, passo 0,50–0,60 s, ciclo 1,00–1,20 s | calcolo |
| CV tempo di ciclo | di solito sotto il 3% nei giovani adulti sani | Beauchet et al., *J Neuroeng Rehabil* 2009;6:32 ([PMC2731039](https://pmc.ncbi.nlm.nih.gov/articles/PMC2731039)) |
| CV tempo di passo | mediana 2,2–2,5% in sani, sensore a L3; affidabilità test-retest scarsa (ICC 0,43) | Fujiwara et al., *Sensors* 2020;20:577 ([PMC7036754](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC7036754/)) |
| Ampiezza di picco | **da confermare** con dati propri: nessun riferimento per telefono in tasca | - |
| RMS | **da confermare** con dati propri: dipende da velocità e posizione del sensore | - |
| Jerk RMS | **da confermare** con dati propri | - |
| Harmonic ratio | pelvi, donne giovani, velocità comoda: AP 8,9, ML 2,9, V 17,0 (4 armoniche); anziani non cadutori, tronco inferiore: AP 2,7, ML 1,9, V 2,7 | Mazzà et al., *J Neuroeng Rehabil* 2008;5:30 ([PMC2596778](https://pmc.ncbi.nlm.nih.gov/articles/PMC2596778)); Doi et al., *J Neuroeng Rehabil* 2013;10:7 ([PMC3562223](https://pmc.ncbi.nlm.nih.gov/articles/PMC3562223)) |
| Indice di simmetria | formula di Robinson et al. 1987; soglia di normalità **da confermare** | - |

La grande differenza tra i valori di HR di Mazzà e Doi (metodo, numero di armoniche, popolazione) mostra che l'HR non è confrontabile tra studi diversi. Per questo progetto i riferimenti utili saranno quelli misurati con lo stesso metodo e la stessa posizione del sensore.

---

## 7. Configurazione e risultato

### 7.1 Parametri (unico punto di verità)

Tutti i parametri sono in un solo file `analisi/config.json`, letto sia da Kotlin sia da JavaScript (la pagina web ne incorpora una copia generata dallo stesso file, con test che verifica che siano uguali). Nessun numero sparso nel codice.

```json
{
  "versione": "0.1-provvisoria",
  "ingresso": { "sensor_id_lineare": "linear_acc", "sensor_id_gravita": "acc", "buco_max_ms": 50 },
  "ricampionamento": { "fs_hz": 100, "metodo": "lineare" },
  "filtro": { "tipo": "butterworth", "ordine": 2, "fc_hz": 15, "fase_zero": true, "pad_campioni": 30 },
  "assi": { "verticale": "gravita", "verticale_ripiego": "az", "ap": "ay", "ml": "ax" },
  "picchi": { "k_soglia_ds": 0.5, "altezza_min_ms2": 0.5, "distanza_min_s": 0.35 },
  "zero": { "isteresi_ms2": 0.2 },
  "eventi": { "sorgente": "picchi" },
  "finestre": { "durata_s": 2, "cadenza_min": 60, "cadenza_max": 140 },
  "statistiche": { "cv_min_intervalli": 20 },
  "harmonic_ratio": { "finestra_s": 10, "armoniche": 10, "denominatore_min_relativo": 1e-9 },
  "grafico_cadenza": { "finestra_s": 10 }
}
```

I valori `tau` e `W_min` della fase 0 non sono usati da questa analisi (servono alla fase 4).

### 7.2 Risultato

Il risultato di un'analisi è un oggetto con, sempre:

- `configurazione`: copia completa dei parametri usati;
- `ingresso`: formato (`app`, `web`, `sensor_logger`), codice paziente, `fs_ingresso_misurata_hz`, `fs_analisi_hz`, campioni, campioni scartati, buchi;
- `metriche`: per ognuna `valore`, `unita`, `n` (passi, intervalli o finestre usati), e `motivo` se `null`;
- `implementazione`: `kotlin` o `javascript` e versione.

Il report CSV/testo riporta le stesse voci in forma leggibile, con la configurazione in testa.

---

## 8. Rischi noti

1. **Il telefono in tasca non è un sensore sul tallone.** Ampiezze, RMS e jerk misurati in tasca (coscia) non sono confrontabili con quelli misurati sul piede o sul tronco. Servono solo per confronti nello stesso soggetto e nella stessa posizione.
2. **Orientamento ignoto** (decisione D1): `az` è verticale solo se il telefono è disposto in un certo modo; AP e ML dipendono dalla posizione e la coscia ruota durante il passo. L'HR calcolato in tasca non è l'HR del tronco della letteratura.
3. **Un picco per passo o per ciclo?** Con il telefono su una sola gamba il passo dell'altra gamba può produrre picchi più deboli: rischio di contare un picco per ciclo, cioè **cadenza dimezzata** (circa 50–60 passi/min) e finestre rifiutate. Il confronto tra le due cadenze (5.1, 5.2) e un conteggio manuale lo rivelano.
4. **Pagina web a circa 60 Hz**: frequenza variabile per browser, più jitter, contenuto assente sopra 30 Hz. La frequenza misurata va dichiarata nel risultato e nei grafici.
5. **Quantizzazione web a 0,1 m/s²** (specifica W3C): l'isteresi di 0,2 m/s² vale solo 2 passi di quantizzazione; il jerk dei dati web risulta più rumoroso. Da verificare su un file reale.
6. **Precisione dei tempi in JavaScript** sopra 2^53: risolta con la regola della sezione 1.4.
7. **CV poco affidabile** anche nei sani (Fujiwara 2020): interpretare con cautela, e solo con un numero sufficiente di passi (da fissare, provvisorio n ≥ 20 intervalli).
8. **Parametri non tarati**: `k_soglia_ds`, isteresi, limiti di cadenza e numero di armoniche sono provvisori fino al confronto con camminate contate sul video (come per `W_min` in fase 0b).
9. **Formato di `sensor_id` non ancora fissato** (parte Android della fase 1 da fare).
10. **Non è un dispositivo medico** (`README.md`): i valori non vanno usati per decisioni cliniche.

---

## 9. Criteri di accettazione

### 9.1 Segnali sintetici (test unitari, Kotlin e JS)

Segnali generati nel test, non dati inventati spacciati per registrazioni.

| # | Test | Criterio |
|---|---|---|
| S1 | Ricampionamento di una retta `x = 3t + 1` campionata con jitter ±2 ms a 60 Hz | errore ≤ 1·10⁻¹² in ogni punto della griglia |
| S2 | Buco di 80 ms nell'ingresso | punti della griglia nel buco marcati non validi; finestra che lo contiene esclusa |
| S3 | Filtro: sinusoidi a 1, 15 e 40 Hz, 10 s | guadagno a fase zero: 1 Hz in [0,999; 1,001]; 15 Hz in [0,49; 0,51]; 40 Hz ≤ 0,002 |
| S4 | Treno di 100 impulsi gaussiani (larghezza 50 ms) a 100 passi/min più rumore ±0,1 m/s², a 100 Hz e a 60 Hz | **esattamente 100 picchi**; cadenza 100 ± 0,5 passi/min |
| S5 | Segnale verticale `x = −cos(2π·1,5·t)`, ampiezza 1 m/s², 60 s, più rumore ±0,15 m/s² | **esattamente 90** salite attraverso lo zero; cadenza 90 ± 0,5 passi/min |
| S6 | Solo rumore ±0,15 m/s² per 30 s | 0 passi dai passaggi per zero; 0 finestre accettate |
| S7 | Cammino sintetico 30 s a 100 passi/min seguito da 10 s fermo | tempo di cammino accettato 30 ± 2 s |
| S8 | Intervalli di passo noti con ds nota | media, ds e CV uguali ai valori attesi entro 1·10⁻⁹ |
| S9 | HR: segnale con armoniche pari di ampiezza totale 2 e dispari di ampiezza totale 1, `f_ciclo` nota | HR_AP = 2,00 ± 1%; HR_ML = 0,50 ± 1% |
| S10 | Jerk di `x = sin(2π·2t)` | RMS jerk = 2π·2/√2 ± 1% |
| S11 | Un sensore | campo simmetria presente, `null`, motivo indicato |
| S12 | Ogni risultato | contiene la configurazione completa e `fs_ingresso_misurata_hz` |

### 9.2 Parità Kotlin / JavaScript

- Stessi file di ingresso (sintetici salvati come CSV durante il test e, se disponibile, il file reale).
- **Conteggi e indici di eventi: identici.**
- Valori reali: `|K − J| ≤ 1·10⁻⁹ · max(1, |K|)`. Entrambi usano doppia precisione IEEE 754 e lo stesso ordine delle operazioni; la tolleranza copre le piccole differenze di `sin`, `cos`, `tan` tra le due piattaforme.
- Se un evento cade esattamente su una soglia e cambia tra le due versioni, il test fallisce e il caso va documentato, non nascosto.

### 9.3 File reale (solo se `ZIP_CAMMINATA` o `PT_FILE` è impostata)

- L'analisi termina senza errori e dichiara la frequenza di ingresso.
- Le due cadenze (5.1, 5.2) differiscono meno del 10%; altrimenti il test **segnala** (non fallisce) e lo riporta: serve la decisione D1.
- Confronto con un conteggio dei passi fatto a mano sul video: errore ≤ 2 passi o ≤ 5%. **Non verificabile finché il conteggio manuale non esiste** (come W_min in fase 0b).

### 9.4 Regole di progetto

- Nessun file CSV o zip nel repository (`.gitignore` già li esclude).
- Nessun permesso `INTERNET` nel manifest dell'app.
- Grafici dell'app solo con `Canvas` nativo, nessuna libreria di terze parti.
- La pagina web non fa richieste di rete: nessuna chiamata `fetch`/`XMLHttpRequest`/`WebSocket` nel file, e intestazione `Content-Security-Policy` con `connect-src 'none'`. Verificabile con una ricerca nel file e con gli strumenti di rete del browser.

---

## 10. Decisioni aperte

| # | Domanda | Default provvisorio |
|---|---|---|
| D1 | Posizione e orientamento del telefono durante la camminata | verticale = proiezione sulla gravità (ripiego `az`), AP = `ay`, ML = `ax` |
| D2 | Valori definitivi di `sensor_id` nell'app | `linear_acc`, `acc`, `gyro` |
| D3 | Sorgente principale degli eventi per tempi di passo e HR | picchi della magnitudine |
| D4 | Numero di armoniche per l'HR | 10 |
| D5 | Numero di fase nella roadmap (3 o 4) | lasciata invariata |

---

## 11. Modifiche durante il passo 2

| Modifica | Motivo |
|---|---|
| Nuovo parametro `picchi.altezza_min_ms2 = 0,5` | Senza una soglia assoluta il criterio S6 (solo rumore, nessuna finestra accettata) non può essere soddisfatto: la soglia relativa da sola trova picchi anche nel rumore |
| Asse verticale predefinito: proiezione sulla gravità, ripiego `az` | Decisione D1 ancora aperta: la gravità è indipendente dall'orientamento del telefono; il ripiego mantiene la richiesta originale (`az`) quando la gravità manca |
| Nuovo parametro `statistiche.cv_min_intervalli = 20` | Rischio 7: il CV con pochi intervalli viene riportato con un avviso |
| Campioni esattamente sulla griglia validi anche al bordo di un buco | Prima un buco invalidava anche il suo estremo, che è un campione reale |
| HR di una finestra scartato se il denominatore è ≤ 1e-9 · (pari + dispari) (`harmonic_ratio.denominatore_min_relativo`) | Con un segnale perfettamente simmetrico il denominatore è solo rumore numerico (≈10⁻¹⁶) e il rapporto (≈10¹⁵) non ha senso né è riproducibile tra Kotlin e JS |
| Nuova metrica `hr_armoniche_usate` | Dichiara quante armoniche sono state effettivamente usate (sezione 5.7, punto 5) |
