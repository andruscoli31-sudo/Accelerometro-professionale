# Analisi del cammino - Specifica

Data: 4 dicembre 2026. Stato: **approvata dall'utente** (assi stimati, DFT alle armoniche, colonne `agx`, `agy`, `agz` nel formato web).

Questo documento fissa l'algoritmo di analisi del cammino sui dati registrati. Lo stesso algoritmo viene implementato due volte:

- **libreria Kotlin** `sensing-core/analysis` (usata dall'app Android, versione completa);
- **porting JavaScript** in `docs/web/analisi.html` (versione depotenziata per prove rapide).

Le due implementazioni devono dare gli stessi risultati sugli stessi file (sezione 9). Tutti i numeri di questo documento sono **parametri di configurazione**, non costanti nel codice. Ogni risultato riporta la configurazione con cui è stato calcolato.

---

## 1. Dati in ingresso

### 1.1 File dell'app Android (`samples.csv` + `meta.json`)

| Colonna | Tipo | Unità | Note |
|---|---|---|---|
| `t_ns` | intero 64 bit | ns | monotono (`SensorEvent.timestamp`) |
| `sensor_id` | testo | — | `linear_acc` (senza gravità, riferimento) o `acc` (con gravità) |
| `ax`, `ay`, `az` | decimale | m/s² | assi del telefono |
| `gx`, `gy`, `gz` | decimale o vuoto | rad/s | vuoti nella versione attuale (giroscopio escluso) |

- Frequenza nominale: 100 Hz (periodo impostato 10.000 µs), dichiarata in `meta.json`.
- I due stream (`linear_acc` e `acc`) hanno istanti diversi: vengono separati e ricampionati sulla stessa griglia.
- Il tempo viene convertito in secondi **dopo** aver sottratto il primo istante in intero (`(t_ns - t0_ns) / 1e9`), per non perdere precisione.

### 1.2 File della pagina web

| Colonna | Tipo | Unità | Note |
|---|---|---|---|
| `t_ms` | decimale | ms | tempo monotono del browser |
| `ax`, `ay`, `az` | decimale | m/s² | accelerazione **senza** gravità (`DeviceMotionEvent.acceleration`) |
| `gx`, `gy`, `gz` | decimale o vuoto | **deg/s** nel browser | convertiti in rad/s alla lettura (× π/180) |

- Frequenza tipica: circa 60 Hz, variabile secondo browser e telefono. **La frequenza misurata va sempre dichiarata nel risultato.**
- Colonne opzionali `agx`, `agy`, `agz` (m/s²): accelerazione **con** gravità (`accelerationIncludingGravity`). Servono per il selettore "con gravità" e per stimare l'asse verticale (sezione 3).

### 1.3 Controlli in ingresso

- Istanti non crescenti: il campione viene scartato e contato in `campioni_scartati`.
- Buchi: ogni intervallo tra due campioni originali maggiore di `buco_max_s` viene registrato. Il valore è 0,020 s per l'app (come il monitor di salute) e 0,050 s per il web. Le finestre che contengono un buco sono escluse dalle metriche (sezione 6).
- File con meno di `durata_min_s` = 10 s di dati validi: analisi rifiutata con un messaggio esplicito.

---

## 2. Ricampionamento a griglia uniforme

- Frequenza della griglia: `fs` = 100 Hz (Δt = 0,01 s) per entrambe le sorgenti.
- Inizio della griglia: il primo istante in cui **tutti** gli stream usati hanno dati, `t_inizio = max(primo istante di ogni stream)`. Fine: `t_fine = min(ultimo istante di ogni stream)`.
- Punti della griglia: `t_k = t_inizio + k·Δt`, per `k = 0 … floor((t_fine − t_inizio)/Δt)`.
- Valore: interpolazione lineare tra i due campioni originali che racchiudono `t_k`, cioè `x(t_k) = x_i + (x_{i+1} − x_i)·(t_k − t_i)/(t_{i+1} − t_i)`.
- Per la pagina web a ~60 Hz la griglia a 100 Hz **non aggiunge informazione**: il contenuto utile resta sotto ~30 Hz, la metà della frequenza originale. Il risultato riporta `frequenza_originale_hz` misurata.

---

## 3. Assi: verticale, antero-posteriore, medio-laterale

Il telefono in tasca non ha un orientamento noto, quindi `az` del telefono **non è** l'asse verticale. Decisione approvata:

1. **Gravità**: si applica un filtro passa-basso a 0,3 Hz (stesso tipo della sezione 4) all'accelerazione **con** gravità (`acc`). Il risultato, normalizzato a lunghezza 1, è la direzione verticale `v̂(t)`.
2. **Verticale**: `a_V = a_lin · v̂`, il prodotto scalare tra l'accelerazione lineare e la verticale.
3. **Piano orizzontale**: in ogni blocco di 10 s (l'ultimo può essere più corto) si prende la verticale media del blocco `v̄` e una base ortonormale del piano orizzontale `(e1, e2)`: `e1` è l'asse del telefono meno allineato con `v̄`, privato della componente lungo `v̄` e normalizzato; `e2 = v̄ × e1`. Le componenti `h1 = a_lin·e1`, `h2 = a_lin·e2` danno la matrice di covarianza 2×2; la direzione principale ha angolo `θ = ½·atan2(2·c12, c11 − c22)`. **AP** = `cos θ·h1 + sin θ·h2`, **ML** = `−sin θ·h1 + cos θ·h2`. Il verso di AP e ML (avanti/indietro, destra/sinistra) non è determinabile e non influisce sulle metriche (si usano valori assoluti, RMS e ampiezze armoniche).
4. Se il file non contiene l'accelerazione con gravità, si usano gli assi del telefono (`az` come verticale) e il risultato dichiara `assi = "telefono"` al posto di `assi = "stimati"`.

Il parametro `assi` (`stimati` | `telefono`) è nella configurazione. Le metriche "per asse" (sezioni 6.4–6.6) sono riportate sia per gli assi del telefono (`ax`, `ay`, `az`) sia per V/AP/ML quando disponibili.

---

## 4. Filtro passa-basso

**Scelta: Butterworth del 2° ordine, frequenza di taglio 15 Hz, applicato in avanti e indietro (fase zero).**

Motivazione:

- **Fase zero**: con il filtro applicato in avanti e indietro, picchi e passaggi per lo zero non vengono spostati nel tempo. Questo conta per tempi di passo e cadenza. Una media mobile causale li sposterebbe di mezza finestra.
- **Risposta in frequenza**: la media mobile ha lobi secondari: frequenze alte tornano a passare in parte. Il Butterworth attenua in modo regolare.
- **Semplicità**: è una sola sezione del 2° ordine con 5 coefficienti fissi, facile da portare identica in Kotlin e JavaScript.

Coefficienti (trasformazione bilineare con pre-distorsione, `K = tan(π·fc/fs)`):

```
b0 = K² / (1 + √2·K + K²),   b1 = 2·b0,   b2 = b0
a1 = 2·(K² − 1) / (1 + √2·K + K²)
a2 = (1 − √2·K + K²) / (1 + √2·K + K²)
```

Con fs = 100 Hz e fc = 15 Hz: `b = [0,1311064, 0,2622129, 0,1311064]`, `a = [1, −0,7477892, 0,2722149]`. Il codice li calcola dalla formula, non li copia.

Applicazione in avanti e indietro, definita in modo esatto per la parità tra Kotlin e JavaScript:

1. Il segnale viene esteso di `n_pad = 9` campioni per lato, con riflessione dispari: `2·x_0 − x_{i}` all'inizio e `2·x_{N−1} − x_{N−1−i}` alla fine.
2. Lo stato iniziale del filtro è quello di regime per un ingresso costante uguale al primo campione esteso.
3. Si filtra in avanti, si inverte il segnale, si filtra di nuovo con lo stesso stato iniziale e si inverte di nuovo. Infine si tolgono i campioni di estensione.

Questa è la stessa definizione di `scipy.signal.filtfilt` con le impostazioni predefinite, quindi i risultati sono confrontabili con scipy.

Guadagno complessivo, dopo il passaggio in avanti e indietro, a fs = 100 Hz:

| f (Hz) | 1 | 3 | 5 | 10 | 15 | 20 | 30 |
|---|---|---|---|---|---|---|---|
| guadagno | 1,000 | 0,999 | 0,991 | 0,858 | 0,500 | 0,195 | 0,018 |

Il segnale del passo sta quasi tutto sotto 10 Hz. La **harmonic ratio** usa il segnale ricampionato **non filtrato** (sezione 6.7), perché le armoniche alte superano i 15 Hz.

---

## 5. Rilevamento dei passi

Tutti i rilevamenti lavorano sul segnale ricampionato e filtrato.

### 5.1 Metodo A: picchi della magnitudine (metodo principale)

- Segnale: magnitudine dell'accelerazione lineare `m = √(ax² + ay² + az²)` (m/s²).
- Soglia di altezza adattiva: `soglia = max( media(m) + k_soglia · dev.std(m), soglia_min_picco )` (deviazione standard di popolazione), calcolata sull'intera sessione, con `k_soglia = 0,5` e `soglia_min_picco = 1,0 m/s²` (provvisori). Il minimo assoluto evita che, con la persona ferma, la soglia scenda al livello del rumore e i picchi del rumore vengano contati come passi.
- Candidato: indice `i` con `m[i] > m[i−1]`, `m[i] ≥ m[i+1]` e `m[i] ≥ soglia`.
- Distanza minima: `distanza_min_s = 0,35 s`, cioè 35 campioni a 100 Hz. Si ordinano i candidati per altezza decrescente; a parità di altezza vince l'indice più basso. Si tiene un candidato e si scartano quelli più vicini di `distanza_min_s`, come in `scipy.signal.find_peaks(distance=…)`.
- Ogni picco tenuto è un **passo**. Il suo istante è raffinato con interpolazione parabolica sui tre campioni attorno al picco: `t = t_i + Δt · ½(m[i−1] − m[i+1]) / (m[i−1] − 2m[i] + m[i+1])`, per non limitare i tempi di passo alla griglia di 10 ms.
- La distanza minima limita la cadenza massima rilevabile a 60/0,35 ≈ 171 passi/min.

### 5.2 Metodo B: passaggi per lo zero dell'asse verticale con isteresi

- Segnale: `a_V` (sezione 3), oppure `az` lineare se `assi = "telefono"`.
- Isteresi `isteresi = 0,2 m/s²` (provvisoria). Macchina a due stati:
  - stato iniziale "indefinito", che diventa "sotto" la prima volta che `a_V < −0,2`;
  - da "sotto": quando `a_V > +0,2` si conta **un passo** e lo stato diventa "sopra";
  - da "sopra": quando `a_V < −0,2` lo stato torna "sotto", senza contare nulla.
- Istante del passo: il passaggio per lo zero, interpolato linearmente, **più vicino prima** dell'istante in cui il segnale supera +0,2.
- Il rumore di ampiezza inferiore a ±0,2 m/s² non produce passi.

### 5.3 Uso dei due metodi

Il metodo A è il riferimento per le metriche temporali (6.3). Il metodo B è calcolato e riportato per confronto: cadenza e numero di passi. La differenza tra i due metodi è essa stessa un indicatore di qualità.

---

## 6. Metriche

### 6.1 Finestre di cammino (2 s)

- Il segnale viene diviso in finestre consecutive, non sovrapposte, di `finestra_cammino_s = 2 s`.
- Cadenza di finestra: `60 / mediana(intervalli tra passi consecutivi del metodo A)`, considerando gli intervalli che **finiscono** nella finestra. Servono almeno 2 intervalli, altrimenti la finestra non è accettata.
- La finestra è **accettata** se:
  - la cadenza è tra `cadenza_min = 60` e `cadenza_max = 140` passi/min (provvisori);
  - la finestra non contiene buchi (1.3).
- **Tutte le metriche di sessione si calcolano solo sulle finestre accettate.** Il risultato riporta:
  - `finestre_totali`;
  - `finestre_accettate`;
  - `durata_cammino_s` = finestre accettate × 2 s.

### 6.2 Cadenza

| Metrica | Formula | Unità |
|---|---|---|
| `cadenza_picchi` | `60 / media(tempo di passo)`, metodo A, intervalli nelle finestre accettate | passi/min |
| `cadenza_zero` | stessa formula con gli eventi del metodo B | passi/min |
| `passi_picchi`, `passi_zero` | numero di eventi nelle finestre accettate | passi |

Cadenza nel tempo, per il grafico: blocchi consecutivi di 10 s. Per ogni blocco vale `60 / media(intervalli che finiscono nel blocco)`, ma solo se almeno metà del blocco è in finestre accettate. Altrimenti il blocco resta vuoto.

### 6.3 Tempo di passo e di ciclo

- **Tempo di passo**: `T_passo,i = t_{i+1} − t_i`, tra passi consecutivi del metodo A. Si tiene solo se entrambi i passi sono in finestre accettate e se `0,4286 s ≤ T ≤ 1,0 s`, cioè il corrispettivo di 140 e 60 passi/min.
- **Tempo di ciclo** (stride): `T_ciclo,i = t_{i+2} − t_i`, con lo stesso vincolo (`0,857 s ≤ T ≤ 2,0 s`).
- Per ciascuno si calcolano:
  - media;
  - deviazione standard **campionaria** (divisore n − 1);
  - coefficiente di variazione `CV = dev.std / media × 100` (%).

### 6.4 Ampiezza di picco

Il calcolo vale per ogni asse (`ax`, `ay`, `az` lineari e V/AP/ML quando disponibili) e per la magnitudine `m`:

- `ampiezza_picco` = media, sulle finestre accettate, del massimo di `|x|` nella finestra (m/s²);
- `ampiezza_max` = massimo di `|x|` su tutte le finestre accettate (m/s²).

### 6.5 RMS

- Per ogni asse: `RMS = √( media( (x − media_finestra(x))² ) )`, con la media sottratta finestra per finestra. Così un errore di zero del sensore non viene contato come movimento. Il valore è la media quadratica sulle finestre accettate (m/s²).
- Magnitudine: `RMS_m = √( RMS_x² + RMS_y² + RMS_z² )` (m/s²).

### 6.6 Jerk RMS

- Derivata per differenze centrali sul segnale filtrato: `j[i] = (x[i+1] − x[i−1]) / (2·Δt)` (m/s³). Al primo e all'ultimo campione si usa la differenza in avanti o all'indietro.
- `jerk_RMS` per asse: `√( media(j²) )` sulle finestre accettate. Per il vettore: `√( jx² + jy² + jz² )` in media quadratica (m/s³).

### 6.7 Harmonic ratio (HR)

- Finestre di `finestra_hr_s = 10 s`, consecutive. Una finestra si usa solo se tutte e 5 le sue finestre di cammino da 2 s sono accettate.
- Segnale: il ricampionato **non filtrato**, sugli assi AP, ML e V. Senza assi stimati si usano gli assi del telefono e lo si dichiara.
- Frequenza del ciclo nella finestra: `f_c = cadenza_finestra / 120` Hz, perché un ciclo è fatto di due passi.
- Ampiezze armoniche:
  - si toglie la media e si applica la finestra di Hann;
  - per `k = 1 … n_armoniche` (`n_armoniche = 20`) si calcola `A_k = |Σ x[n]·w[n]·e^{−j2π·k·f_c·n·Δt}|`;
  - **decisione approvata**: questa è una DFT valutata esattamente alle frequenze armoniche, non sui bin di una FFT. La FFT di 10 s ha bin di 0,1 Hz, che in generale non coincidono con `k·f_c`; la DFT diretta evita l'errore di posizionamento ed è identica in Kotlin e JavaScript;
  - si usano solo le armoniche con `k·f_c < 0,5 · frequenza_originale`, cioè sotto la frequenza di Nyquist del file originale, e il risultato riporta quante sono state usate.
- Formule (Menz et al., 2003):
  - AP e V: `HR = Σ A_k (k pari) / Σ A_k (k dispari)`;
  - ML: `HR = Σ A_k (k dispari) / Σ A_k (k pari)`.
- Valore di sessione: la media delle HR delle finestre da 10 s valide, con il loro numero.

### 6.8 Indice di simmetria

- Previsto per **due sensori**, uno per piede (fase 3 del roadmap): `SI = 2·(X_dx − X_sx) / (X_dx + X_sx) × 100` (%), dove X è il tempo di passo medio (Robinson et al., 1987).
- Nella versione a un sensore il campo `indice_simmetria` è **presente e vuoto** (`null`), con nota `"richiede due sensori"`.

### 6.9 Contenuto obbligatorio del risultato

Ogni analisi produce, oltre alle metriche:

```
configurazione: fs_griglia_hz, frequenza_originale_hz, sorgente (app|web), assi (stimati|telefono),
                filtro {tipo, ordine, fc_hz, fase_zero}, filtro_gravita_hz, k_soglia, soglia_min_picco, distanza_min_s,
                isteresi, finestra_cammino_s, cadenza_min, cadenza_max, finestra_hr_s, n_armoniche,
                buco_max_s, versione_algoritmo
qualità:        campioni, campioni_scartati, buchi, finestre_totali, finestre_accettate,
                durata_cammino_s, armoniche_usate
```

La configurazione si trova in **un solo file**, `analisi/config.json`, letto sia da Kotlin sia da JavaScript. Kotlin ha anche un oggetto con gli stessi valori predefiniti, verificato da un test contro il file.

---

## 7. Valori di riferimento

I valori sotto si riferiscono ad adulti sani, a velocità spontanea, con sensori nelle posizioni degli studi citati. **Non sono confrontabili direttamente con il telefono in tasca** (sezione 8). Servono da ordine di grandezza finché non avremo dati nostri.

| Metrica | Riferimento | Fonte | Stato |
|---|---|---|---|
| Cadenza | circa 100–120 passi/min; 100 passi/min ≈ intensità moderata | Tudor-Locke et al., *Int J Behav Nutr Phys Act* 2019 (CADENCE-Adults) | da confermare |
| Tempo di passo | circa 0,50–0,60 s (inverso della cadenza) | derivato dalla cadenza | da confermare |
| CV del tempo di ciclo | circa 1–3% negli adulti sani; valori più alti negli anziani a rischio di caduta e nelle patologie neurologiche | Hausdorff, *J NeuroEng Rehabil* 2005 | da confermare |
| Harmonic ratio (tronco, zona lombare) | AP e V circa 2–3,5; ML circa 1,5–2,5 | Menz et al., *Gait & Posture* 2003; Bellanca et al., *Gait & Posture* 2013 | da confermare; dipende molto dalla posizione del sensore |
| Indice di simmetria | vicino a 0% nei soggetti sani; soglia clinica comune ±10% | Robinson et al., *J Manipulative Physiol Ther* 1987 | da confermare |
| Ampiezza di picco, RMS, jerk RMS | nessun riferimento valido per il telefono in tasca | — | da stabilire sui nostri dati (fase 0b) |

Le fonti vanno verificate sul testo originale prima di usare i valori in qualunque documento clinico.

---

## 8. Rischi noti

1. **Il telefono in tasca non è un sensore di tallone.** Ampiezze, RMS e jerk misurano il movimento della coscia e del bacino, non del piede. Non sono confrontabili con i valori sul piede né con la soglia τ del calzino (0,14 m/s²).
2. **Picchi della magnitudine in tasca**: la gamba dalla parte del telefono e quella opposta producono picchi diversi. Il metodo A può perdere i passi della gamba opposta e contare la metà dei passi, con cadenza dimezzata. Il confronto con il metodo B e il filtro di cadenza 60–140 aiutano, ma non sostituiscono una verifica su video (fase 0b).
3. **Assi stimati**: la stima di verticale e AP/ML (sezione 3) presume che il telefono non ruoti molto dentro la tasca durante la finestra. Se ruota, HR e metriche per asse peggiorano.
4. **Pagina web a ~60 Hz**: frequenza più bassa e irregolare, e tempi del browser meno precisi. La frequenza misurata è dichiarata nel risultato. I risultati web non vanno mescolati con quelli dell'app senza indicarlo.
5. **Unità del giroscopio nel browser** in deg/s e non rad/s: va convertito alla lettura (oggi il giroscopio non è usato).
6. **Parametri provvisori** (`k_soglia`, `soglia_min_picco`, `isteresi`, `distanza_min_s`, limiti di cadenza): vanno tarati sulle camminate con video di riferimento, come W_min nella fase 0b.
7. **Differenze numeriche tra Kotlin e JavaScript**: entrambi usano numeri decimali a doppia precisione, ma `sin`, `cos` ed `exp` possono differire nell'ultima cifra. Per questo c'è la tolleranza della sezione 9.

---

## 9. Criteri di accettazione

### 9.1 Segnali sintetici (Kotlin e JavaScript)

| # | Prova | Criterio |
|---|---|---|
| S1 | Ricampionamento di una rampa lineare da 60 Hz irregolare a 100 Hz | errore massimo < 1e-12 |
| S2 | Filtro: sinusoidi a 1, 10, 15 e 30 Hz | guadagno entro ±0,005 dalla tabella della sezione 4 |
| S3 | 60 s di passi sintetici a 100 passi/min (impulsi regolari più rumore < 0,1 m/s²) | sull'intero segnale: passi metodo A = 100 **esatti**; passi metodo B = 100 **esatti**; cadenza entro ±0,5 passi/min |
| S4 | Come S3 a 62, 120 e 138 passi/min (vicino ai limiti: esattamente 60 e 140 sono instabili per arrotondamento numerico) | conteggio esatto; finestre accettate tutte tranne al massimo le 2 ai bordi del file |
| S5 | Rumore puro di ampiezza 0,15 m/s² sull'asse verticale (sotto l'isteresi) | metodo A: 0 passi; metodo B: 0 passi; nessuna finestra accettata |
| S6 | Passi a 50 e a 150 passi/min | finestre **non** accettate (fuori 60–140) |
| S7 | Tempi di passo alternati 0,5 / 0,6 s | statistiche su valori noti uguali al calcolo a mano entro 1e-9; analisi completa: media 0,55 s entro 0,1 ms, tempo di ciclo 1,1 s entro 0,1 ms |
| S8 | Segnale con sole armoniche pari, oppure pari e dispari della stessa ampiezza | HR AP > 10; HR = 1,00 ± 0,01 |
| S9 | File con un buco di 50 ms | finestra con il buco esclusa e riportata in `qualità` |
| S10 | Risultato | contiene la configurazione completa della sezione 6.9 |

### 9.2 Parità Kotlin / JavaScript

- Stessi file in ingresso: tutti i sintetici, più la registrazione di riferimento quando `ZIP_CAMMINATA` o `PT_FILE` è impostata.
- I **conteggi** devono essere **identici**: passi, finestre, indici dei picchi e dei passaggi per lo zero.
- Le **metriche decimali** devono avere differenza relativa ≤ 1e-9, o assoluta ≤ 1e-12 per i valori vicini a zero.
- La prova di parità si esegue con un comando unico che stampa la tabella delle differenze.

### 9.3 Dati reali

- Registrazione di riferimento `2026-12-04_16-06-59` (via `ZIP_CAMMINATA`):
  - l'analisi termina senza errori e riporta la configurazione;
  - la differenza di cadenza tra il metodo A e il metodo B è ≤ 5 passi/min.
- **Da verificare con un video di riferimento** (fase 0b): numero di passi contati entro ±2% del conteggio sul video. Senza video questo criterio resta **non verificato**.
- Prestazioni: l'analisi di 10 minuti di registrazione dura ≤ 2 s sul telefono e ≤ 5 s nella pagina web.

### 9.4 Regole

- Nessun dato di paziente nel repository: i test usano segnali sintetici generati dal codice o file indicati da variabili d'ambiente.
- La pagina web non fa richieste di rete; si verifica che non contenga `fetch`, `XMLHttpRequest`, `WebSocket` né risorse esterne.
- Nessun permesso `INTERNET` nell'app. Grafici solo con Canvas nativo, senza librerie di terze parti.

---

## 10. Riferimenti

- Hausdorff J.M. (2005). Gait variability: methods, modeling and meaning. *Journal of NeuroEngineering and Rehabilitation*, 2:19.
- Menz H.B., Lord S.R., Fitzpatrick R.C. (2003). Acceleration patterns of the head and pelvis when walking on level and irregular surfaces. *Gait & Posture*, 18(1).
- Bellanca J.L., Lowry K.A., VanSwearingen J.M., Brach J.S., Redfern M.S. (2013). Harmonic ratios: a quantification of step to step symmetry. *Gait & Posture*, 38(1).
- Tudor-Locke C. et al. (2019). Walking cadence (steps/min) and intensity in 21–40 year olds: CADENCE-adults. *International Journal of Behavioral Nutrition and Physical Activity*, 16:8.
- Robinson R.O., Herzog W., Nigg B.M. (1987). Use of force platform variables to quantify the effects of chiropractic manipulation on gait symmetry. *Journal of Manipulative and Physiological Therapeutics*, 10(4).

---

## 11. Decisioni prese

1. **Assi**: stimati dalla gravità (verticale) e dalla direzione principale nel piano orizzontale (AP, ML), con ripiego sugli assi del telefono dichiarato nel risultato.
2. **Harmonic ratio**: DFT valutata alle frequenze armoniche esatte.
3. **Formato web**: colonne opzionali `agx`, `agy`, `agz` con l'accelerazione con gravità.
4. **Numerazione**: il branch resta `feature/fase3-analisi` come richiesto; nel roadmap questo lavoro corrisponde alla fase 4 (analisi cinematica). Il roadmap non è stato modificato.
