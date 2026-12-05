/*
 * Analisi del cammino - porting JavaScript della libreria Kotlin
 * android/sensing-core/src/main/kotlin/it/accelerometro/sensing/analysis/.
 *
 * Specifica: docs/analisi-specifica.md. Ogni funzione corrisponde a una funzione Kotlin con lo
 * stesso nome (tra parentesi): stesso ordine delle operazioni, per la prova di parità.
 * Nessuna richiesta di rete: tutto avviene nel browser (o in Node per i test).
 */
(function (radice) {
  "use strict";

  /** Uguale ad analisi/config.json (verificato dal test di parità). */
  var CONFIG_PREDEFINITA = {
    versione_algoritmo: "1.0.0",
    fs_griglia_hz: 100.0,
    buco_max_s_app: 0.020,
    buco_max_s_web: 0.050,
    durata_min_s: 10.0,
    filtro_tipo: "butterworth",
    filtro_ordine: 2,
    filtro_fc_hz: 15.0,
    filtro_fase_zero: true,
    filtro_n_pad: 9,
    filtro_gravita_hz: 0.3,
    assi: "stimati",
    finestra_assi_s: 10.0,
    asse_telefono_v: "z",
    asse_telefono_ap: "y",
    asse_telefono_ml: "x",
    k_soglia: 0.5,
    soglia_min_picco: 1.0,
    distanza_min_s: 0.35,
    isteresi: 0.2,
    finestra_cammino_s: 2.0,
    intervalli_min_finestra: 2,
    cadenza_min: 60.0,
    cadenza_max: 140.0,
    blocco_cadenza_s: 10.0,
    finestra_hr_s: 10.0,
    n_armoniche: 20
  };

  /** Tolleranza numerica per il conteggio dei punti della griglia (non è un parametro di analisi). */
  var EPS_GRIGLIA = 1e-9;

  function configura(personalizzata) {
    var c = {};
    var k;
    for (k in CONFIG_PREDEFINITA) c[k] = CONFIG_PREDEFINITA[k];
    if (personalizzata) {
      for (k in personalizzata) {
        if (!(k in CONFIG_PREDEFINITA)) throw new Error("config: chiave sconosciuta " + k);
        c[k] = personalizzata[k];
      }
    }
    if (c.filtro_tipo !== "butterworth" || c.filtro_ordine !== 2 || c.filtro_fase_zero !== true) {
      throw new Error("filtro supportato: butterworth del 2° ordine a fase zero");
    }
    if (c.assi !== "stimati" && c.assi !== "telefono") throw new Error("assi: 'stimati' o 'telefono'");
    return c;
  }

  /** (AnalysisConfig.campioni) */
  function campioni(cfg, secondi) {
    return Math.round(secondi * cfg.fs_griglia_hz);
  }

  // ---------------------------------------------------------------- Registrazione

  function righe(testo) {
    return testo.split("\n").map(function (r) { return r.replace(/\r+$/, ""); })
      .filter(function (r) { return r.trim().length > 0; })
      .map(function (r) { return r.split(",").map(function (c) { return c.trim(); }); });
  }

  function nuovoAccumulo() { return { t: [], x: [], y: [], z: [] }; }

  function stream(a) {
    return {
      t: Float64Array.from(a.t), x: Float64Array.from(a.x), y: Float64Array.from(a.y), z: Float64Array.from(a.z),
      size: a.t.length
    };
  }

  /** (Stream.frequenzaHz) */
  function frequenzaHz(s) {
    return (s.size < 2 || s.t[s.size - 1] <= s.t[0]) ? 0.0 : (s.size - 1) / (s.t[s.size - 1] - s.t[0]);
  }

  /** (Stream.buchi) */
  function buchi(s, bucoMaxS) {
    var n = 0;
    for (var i = 1; i < s.size; i++) if (s.t[i] - s.t[i - 1] > bucoMaxS) n++;
    return n;
  }

  /** (Registrazione.leggiApp) */
  function leggiApp(testo) {
    var r = righe(testo);
    var h = r[0];
    var ic = h.indexOf("t_ns"), iid = h.indexOf("sensor_id");
    var ix = h.indexOf("ax"), iy = h.indexOf("ay"), iz = h.indexOf("az");
    if (ic < 0 || iid < 0 || ix < 0 || iy < 0 || iz < 0) throw new Error("colonne mancanti nel file dell'app");
    var dati = r.slice(1);
    var t0 = null, i, c;
    for (i = 0; i < dati.length; i++) {
      c = dati[i];
      if (c[iid] !== "linear_acc" && c[iid] !== "acc") continue;
      var t = BigInt(c[ic]);
      if (t0 === null || t < t0) t0 = t;
    }
    if (t0 === null) throw new Error("nessun campione linear_acc o acc nel file");
    var lin = nuovoAccumulo(), grav = nuovoAccumulo();
    var ultimoLin = null, ultimoGrav = null, scartati = 0;
    for (i = 0; i < dati.length; i++) {
      c = dati[i];
      var id = c[iid];
      if (id !== "linear_acc" && id !== "acc") continue;
      var tns = BigInt(c[ic]);
      var a = id === "linear_acc" ? lin : grav;
      var ultimo = id === "linear_acc" ? ultimoLin : ultimoGrav;
      if (ultimo !== null && tns <= ultimo) { scartati++; continue; }
      if (id === "linear_acc") ultimoLin = tns; else ultimoGrav = tns;
      a.t.push(Number(tns - t0) / 1e9);
      a.x.push(parseFloat(c[ix])); a.y.push(parseFloat(c[iy])); a.z.push(parseFloat(c[iz]));
    }
    if (lin.t.length < 2) throw new Error("il file non contiene campioni linear_acc");
    return { sorgente: "app", lin: stream(lin), grav: grav.t.length >= 2 ? stream(grav) : null, campioniScartati: scartati };
  }

  /** (Registrazione.leggiWeb) - giroscopio, se presente, in deg/s: non usato dall'analisi. */
  function leggiWeb(testo) {
    var r = righe(testo);
    var h = r[0];
    var ic = h.indexOf("t_ms");
    var ix = h.indexOf("ax"), iy = h.indexOf("ay"), iz = h.indexOf("az");
    var igx = h.indexOf("agx"), igy = h.indexOf("agy"), igz = h.indexOf("agz");
    if (ic < 0 || ix < 0 || iy < 0 || iz < 0) throw new Error("colonne mancanti nel file web");
    var conGravita = igx >= 0 && igy >= 0 && igz >= 0;
    var dati = r.slice(1);
    if (dati.length === 0) throw new Error("il file web non contiene campioni");
    var t0 = parseFloat(dati[0][ic]);
    var lin = nuovoAccumulo(), grav = nuovoAccumulo();
    var ultimo = -Infinity, scartati = 0;
    for (var i = 0; i < dati.length; i++) {
      var c = dati[i];
      var tms = parseFloat(c[ic]);
      if (tms <= ultimo) { scartati++; continue; }
      ultimo = tms;
      var t = (tms - t0) / 1000.0;
      lin.t.push(t); lin.x.push(parseFloat(c[ix])); lin.y.push(parseFloat(c[iy])); lin.z.push(parseFloat(c[iz]));
      if (conGravita) {
        var gx = c[igx], gy = c[igy], gz = c[igz];
        if (gx && gy && gz) {
          grav.t.push(t); grav.x.push(parseFloat(gx)); grav.y.push(parseFloat(gy)); grav.z.push(parseFloat(gz));
        }
      }
    }
    if (lin.t.length < 2) throw new Error("il file web non contiene campioni");
    return { sorgente: "web", lin: stream(lin), grav: grav.t.length >= 2 ? stream(grav) : null, campioniScartati: scartati };
  }

  /** (Registrazione.leggiCsv) */
  function leggiCsv(testo) {
    var intestazione = testo.split("\n")[0].trim().split(",").map(function (c) { return c.trim(); });
    if (intestazione.indexOf("t_ns") >= 0) return leggiApp(testo);
    if (intestazione.indexOf("t_ms") >= 0) return leggiWeb(testo);
    throw new Error("formato non riconosciuto: serve la colonna t_ns (app) o t_ms (web)");
  }

  // ---------------------------------------------------------------- Dsp

  function puntiGriglia(inizio, fine, dt) {
    return fine < inizio ? 0 : Math.floor((fine - inizio) / dt + EPS_GRIGLIA) + 1;
  }

  /** (Dsp.ricampiona) */
  function ricampiona(t, canali, inizio, dt, n, bucoMaxS) {
    var out = canali.map(function () { return new Float64Array(n); });
    var buco = new Uint8Array(n);
    var m = t.length;
    var i = 0;
    for (var k = 0; k < n; k++) {
      var tk = inizio + k * dt;
      while (i < m - 2 && t[i + 1] < tk) i++;
      var t0 = t[i];
      var t1 = t[i + 1];
      var f = (tk - t0) / (t1 - t0);
      for (var c = 0; c < canali.length; c++) {
        var x = canali[c];
        out[c][k] = x[i] + (x[i + 1] - x[i]) * f;
      }
      buco[k] = ((t1 - t0) > bucoMaxS && tk > t0 && tk < t1) ? 1 : 0;
    }
    return { valori: out, inBuco: buco };
  }

  /** (Dsp.butterworth2) [b0, b1, b2, a1, a2] */
  function butterworth2(fcHz, fsHz) {
    var k = Math.tan(Math.PI * fcHz / fsHz);
    var r2 = Math.sqrt(2.0);
    var norm = 1.0 / (1.0 + r2 * k + k * k);
    var b0 = k * k * norm;
    var b1 = 2.0 * b0;
    var a1 = 2.0 * (k * k - 1.0) * norm;
    var a2 = (1.0 - r2 * k + k * k) * norm;
    return [b0, b1, b0, a1, a2];
  }

  function lfilter(c, x, z1Iniz, z2Iniz) {
    var b0 = c[0], b1 = c[1], b2 = c[2], a1 = c[3], a2 = c[4];
    var z1 = z1Iniz, z2 = z2Iniz;
    var y = new Float64Array(x.length);
    for (var i = 0; i < x.length; i++) {
      var xi = x[i];
      var yi = b0 * xi + z1;
      z1 = b1 * xi - a1 * yi + z2;
      z2 = b2 * xi - a2 * yi;
      y[i] = yi;
    }
    return y;
  }

  /** (Dsp.filtfilt) come scipy.signal.filtfilt predefinito. */
  function filtfilt(c, x, nPad) {
    var n = x.length;
    if (n <= nPad) throw new Error("segnale troppo corto per il filtro (" + n + " campioni)");
    var ext = new Float64Array(n + 2 * nPad);
    var j;
    for (j = 0; j < nPad; j++) ext[j] = 2.0 * x[0] - x[nPad - j];
    for (j = 0; j < n; j++) ext[nPad + j] = x[j];
    for (j = 0; j < nPad; j++) ext[nPad + n + j] = 2.0 * x[n - 1] - x[n - 2 - j];
    var g = (c[0] + c[1] + c[2]) / (1.0 + c[3] + c[4]);
    var zi1 = g - c[0];
    var zi2 = c[2] - c[4] * g;
    var avanti = lfilter(c, ext, zi1 * ext[0], zi2 * ext[0]);
    avanti.reverse();
    var indietro = lfilter(c, avanti, zi1 * avanti[0], zi2 * avanti[0]);
    indietro.reverse();
    return indietro.slice(nPad, nPad + n);
  }

  /** (Dsp.derivata) */
  function derivata(x, dt) {
    var n = x.length;
    var d = new Float64Array(n);
    if (n < 2) return d;
    d[0] = (x[1] - x[0]) / dt;
    for (var i = 1; i < n - 1; i++) d[i] = (x[i + 1] - x[i - 1]) / (2.0 * dt);
    d[n - 1] = (x[n - 1] - x[n - 2]) / dt;
    return d;
  }

  function media(x) {
    var s = 0.0;
    for (var i = 0; i < x.length; i++) s += x[i];
    return s / x.length;
  }

  function devStdPopolazione(x) {
    var m = media(x);
    var s = 0.0;
    for (var i = 0; i < x.length; i++) s += (x[i] - m) * (x[i] - m);
    return Math.sqrt(s / x.length);
  }

  function devStdCampionaria(x) {
    if (x.length < 2) return null;
    var m = media(x);
    var s = 0.0;
    for (var i = 0; i < x.length; i++) s += (x[i] - m) * (x[i] - m);
    return Math.sqrt(s / (x.length - 1));
  }

  function mediana(x) {
    var o = x.slice().sort(function (a, b) { return a - b; });
    var n = o.length;
    return n % 2 === 1 ? o[Math.floor(n / 2)] : (o[n / 2 - 1] + o[n / 2]) / 2.0;
  }

  function magnitudine(x, y, z) {
    var m = new Float64Array(x.length);
    for (var i = 0; i < x.length; i++) m[i] = Math.sqrt(x[i] * x[i] + y[i] * y[i] + z[i] * z[i]);
    return m;
  }

  // ---------------------------------------------------------------- Assi

  /** (Assi.baseBlocco) */
  function baseBlocco(vx, vy, vz, lx, ly, lz, inizio, fine) {
    var m = fine - inizio;
    var sx = 0.0, sy = 0.0, sz = 0.0, k, c;
    for (k = inizio; k < fine; k++) { sx += vx[k]; sy += vy[k]; sz += vz[k]; }
    var nv = Math.sqrt(sx * sx + sy * sy + sz * sz);
    var v = [sx / nv, sy / nv, sz / nv];
    var rif = 0;
    for (c = 1; c <= 2; c++) if (Math.abs(v[c]) < Math.abs(v[rif])) rif = c;
    var e1 = [0.0, 0.0, 0.0];
    e1[rif] = 1.0;
    var p = e1[0] * v[0] + e1[1] * v[1] + e1[2] * v[2];
    for (c = 0; c <= 2; c++) e1[c] = e1[c] - p * v[c];
    nv = Math.sqrt(e1[0] * e1[0] + e1[1] * e1[1] + e1[2] * e1[2]);
    for (c = 0; c <= 2; c++) e1[c] = e1[c] / nv;
    var e2 = [
      v[1] * e1[2] - v[2] * e1[1],
      v[2] * e1[0] - v[0] * e1[2],
      v[0] * e1[1] - v[1] * e1[0]
    ];
    var h1 = new Float64Array(m), h2 = new Float64Array(m), j;
    for (j = 0; j < m; j++) {
      k = inizio + j;
      h1[j] = lx[k] * e1[0] + ly[k] * e1[1] + lz[k] * e1[2];
      h2[j] = lx[k] * e2[0] + ly[k] * e2[1] + lz[k] * e2[2];
    }
    var m1 = media(h1), m2 = media(h2);
    var c11 = 0.0, c22 = 0.0, c12 = 0.0;
    for (j = 0; j < m; j++) {
      var d1 = h1[j] - m1, d2 = h2[j] - m2;
      c11 += d1 * d1; c22 += d2 * d2; c12 += d1 * d2;
    }
    c11 /= m; c22 /= m; c12 /= m;
    var theta = 0.5 * Math.atan2(2.0 * c12, c11 - c22);
    var ct = Math.cos(theta), st = Math.sin(theta);
    return [
      ct * e1[0] + st * e2[0], ct * e1[1] + st * e2[1], ct * e1[2] + st * e2[2],
      -st * e1[0] + ct * e2[0], -st * e1[1] + ct * e2[1], -st * e1[2] + ct * e2[2]
    ];
  }

  /** (Assi.stima) */
  function stimaAssi(gx, gy, gz, lx, ly, lz, cfg) {
    var c = butterworth2(cfg.filtro_gravita_hz, cfg.fs_griglia_hz);
    var fx = filtfilt(c, gx, cfg.filtro_n_pad);
    var fy = filtfilt(c, gy, cfg.filtro_n_pad);
    var fz = filtfilt(c, gz, cfg.filtro_n_pad);
    var n = lx.length;
    var vx = new Float64Array(n), vy = new Float64Array(n), vz = new Float64Array(n);
    for (var k = 0; k < n; k++) {
      var norma = Math.sqrt(fx[k] * fx[k] + fy[k] * fy[k] + fz[k] * fz[k]);
      vx[k] = fx[k] / norma; vy[k] = fy[k] / norma; vz[k] = fz[k] / norma;
    }
    var bloccoN = campioni(cfg, cfg.finestra_assi_s);
    var basi = [];
    var inizio = 0;
    while (inizio < n) {
      var fine = Math.min(inizio + bloccoN, n);
      basi.push(baseBlocco(vx, vy, vz, lx, ly, lz, inizio, fine));
      inizio = fine;
    }
    return { tipo: "stimati", vx: vx, vy: vy, vz: vz, basi: basi, bloccoN: bloccoN, cfg: cfg };
  }

  function assiTelefono(cfg) { return { tipo: "telefono", cfg: cfg }; }

  /** (Assi.proietta) -> [V, AP, ML] */
  function proietta(assi, x, y, z) {
    if (assi.tipo === "telefono") {
      var scegli = function (a) { return a === "x" ? x : (a === "y" ? y : z); };
      return [scegli(assi.cfg.asse_telefono_v).slice(), scegli(assi.cfg.asse_telefono_ap).slice(), scegli(assi.cfg.asse_telefono_ml).slice()];
    }
    var n = x.length;
    var v = new Float64Array(n), ap = new Float64Array(n), ml = new Float64Array(n);
    for (var k = 0; k < n; k++) {
      v[k] = x[k] * assi.vx[k] + y[k] * assi.vy[k] + z[k] * assi.vz[k];
      var b = assi.basi[Math.floor(k / assi.bloccoN)];
      ap[k] = x[k] * b[0] + y[k] * b[1] + z[k] * b[2];
      ml[k] = x[k] * b[3] + y[k] * b[4] + z[k] * b[5];
    }
    return [v, ap, ml];
  }

  // ---------------------------------------------------------------- Passi

  /** (Passi.picchi) */
  function picchi(m, tG, dt, kSoglia, sogliaMin, distanzaCampioni) {
    var n = m.length;
    var adattiva = media(m) + kSoglia * devStdPopolazione(m);
    var soglia = adattiva > sogliaMin ? adattiva : sogliaMin;
    var candidati = [], i, j, p;
    for (i = 1; i < n - 1; i++) {
      if (m[i] > m[i - 1] && m[i] >= m[i + 1] && m[i] >= soglia) candidati.push(i);
    }
    var tenuto = candidati.map(function () { return true; });
    var ordine = candidati.map(function (_, q) { return q; });
    ordine.sort(function (a, b) {
      var ha = m[candidati[a]], hb = m[candidati[b]];
      if (ha !== hb) return hb > ha ? 1 : -1;
      return candidati[a] - candidati[b];
    });
    for (var o = 0; o < ordine.length; o++) {
      p = ordine[o];
      if (!tenuto[p]) continue;
      i = candidati[p];
      j = p - 1;
      while (j >= 0 && i - candidati[j] < distanzaCampioni) { tenuto[j] = false; j--; }
      j = p + 1;
      while (j < candidati.length && candidati[j] - i < distanzaCampioni) { tenuto[j] = false; j++; }
    }
    var indici = candidati.filter(function (_, q) { return tenuto[q]; });
    var tempi = indici.map(function (ii) {
      var den = m[ii - 1] - 2.0 * m[ii] + m[ii + 1];
      var delta = den !== 0.0 ? 0.5 * (m[ii - 1] - m[ii + 1]) / den : 0.0;
      return tG(ii) + delta * dt;
    });
    return { indici: indici, tempi: tempi, size: indici.length };
  }

  /** (Passi.passaggiZero) */
  function passaggiZero(v, tG, dt, isteresi) {
    var indici = [], tempi = [];
    var stato = 0;
    var ultimoZeroIndice = -1, ultimoZeroTempo = 0.0;
    for (var i = 0; i < v.length; i++) {
      if (i > 0 && v[i - 1] < 0.0 && v[i] >= 0.0) {
        ultimoZeroIndice = i;
        ultimoZeroTempo = tG(i - 1) + dt * (-v[i - 1]) / (v[i] - v[i - 1]);
      }
      if (v[i] < -isteresi) {
        stato = -1;
      } else if (v[i] > isteresi && stato === -1) {
        stato = 1;
        indici.push(ultimoZeroIndice);
        tempi.push(ultimoZeroTempo);
      }
    }
    return { indici: indici, tempi: tempi, size: indici.length };
  }

  // ---------------------------------------------------------------- Harmonic ratio

  /** (AnalisiCammino.ampiezzeArmoniche) */
  function ampiezzeArmoniche(x, inizio, l, fc, dt, kMax) {
    var s = 0.0, j;
    for (j = 0; j < l; j++) s += x[inizio + j];
    var m = s / l;
    var xw = new Float64Array(l);
    for (j = 0; j < l; j++) xw[j] = (x[inizio + j] - m) * (0.5 - 0.5 * Math.cos(2.0 * Math.PI * j / (l - 1)));
    var a = new Float64Array(kMax);
    for (var k = 1; k <= kMax; k++) {
      var w0 = 2.0 * Math.PI * k * fc * dt;
      var re = 0.0, im = 0.0;
      for (j = 0; j < l; j++) {
        var f = w0 * j;
        re += xw[j] * Math.cos(f);
        im -= xw[j] * Math.sin(f);
      }
      a[k - 1] = Math.sqrt(re * re + im * im);
    }
    return a;
  }

  /** (AnalisiCammino.rapporto) */
  function rapporto(a, pariSuDispari) {
    var pari = 0.0, dispari = 0.0;
    for (var i = 0; i < a.length; i++) { if ((i + 1) % 2 === 0) pari += a[i]; else dispari += a[i]; }
    var num = pariSuDispari ? pari : dispari;
    var den = pariSuDispari ? dispari : pari;
    return den > 0.0 ? num / den : null;
  }

  // ---------------------------------------------------------------- Pipeline

  /** (AnalisiCammino.analizza) */
  function analizza(r, cfgPersonalizzata) {
    var cfg = configura(cfgPersonalizzata);
    var dt = 1.0 / cfg.fs_griglia_hz;
    var bucoMax = r.sorgente === "app" ? cfg.buco_max_s_app : cfg.buco_max_s_web;
    var lin = r.lin, grav = r.grav, k, w;

    var inizio = lin.t[0];
    var fine = lin.t[lin.size - 1];
    if (grav !== null) {
      if (grav.t[0] > inizio) inizio = grav.t[0];
      if (grav.t[grav.size - 1] < fine) fine = grav.t[grav.size - 1];
    }
    var n = puntiGriglia(inizio, fine, dt);
    if (!(n >= 2 && (n - 1) * dt >= cfg.durata_min_s)) {
      throw new Error("durata insufficiente: servono almeno " + cfg.durata_min_s + " s di dati validi");
    }
    var rl = ricampiona(lin.t, [lin.x, lin.y, lin.z], inizio, dt, n, bucoMax);
    var inBuco = rl.inBuco.slice();
    var rg = null;
    if (grav !== null) {
      rg = ricampiona(grav.t, [grav.x, grav.y, grav.z], inizio, dt, n, bucoMax);
      for (k = 0; k < n; k++) if (rg.inBuco[k]) inBuco[k] = 1;
    }

    var c = butterworth2(cfg.filtro_fc_hz, cfg.fs_griglia_hz);
    var lx = filtfilt(c, rl.valori[0], cfg.filtro_n_pad);
    var ly = filtfilt(c, rl.valori[1], cfg.filtro_n_pad);
    var lz = filtfilt(c, rl.valori[2], cfg.filtro_n_pad);
    var lm = magnitudine(lx, ly, lz);
    var gx = null, gy = null, gz = null, gm = null;
    if (rg !== null) {
      gx = filtfilt(c, rg.valori[0], cfg.filtro_n_pad);
      gy = filtfilt(c, rg.valori[1], cfg.filtro_n_pad);
      gz = filtfilt(c, rg.valori[2], cfg.filtro_n_pad);
      gm = magnitudine(gx, gy, gz);
    }

    var assi = (cfg.assi === "stimati" && rg !== null)
      ? stimaAssi(rg.valori[0], rg.valori[1], rg.valori[2], lx, ly, lz, cfg)
      : assiTelefono(cfg);
    var vapml = proietta(assi, lx, ly, lz);
    var grezzi = proietta(assi, rl.valori[0], rl.valori[1], rl.valori[2]);

    var tG = function (kk) { return inizio + kk * dt; };
    var serie = {
      inizio: inizio, dt: dt, n: n,
      linX: lx, linY: ly, linZ: lz, linM: lm,
      gravX: gx, gravY: gy, gravZ: gz, gravM: gm,
      v: vapml[0], ap: vapml[1], ml: vapml[2], inBuco: inBuco
    };

    var pic = picchi(lm, tG, dt, cfg.k_soglia, cfg.soglia_min_picco, campioni(cfg, cfg.distanza_min_s));
    var zeri = passaggiZero(vapml[0], tG, dt, cfg.isteresi);

    // 6.1 Finestre di cammino.
    var winN = campioni(cfg, cfg.finestra_cammino_s);
    var nFin = Math.floor(n / winN);
    var intervalliFin = [];
    for (w = 0; w < nFin; w++) intervalliFin.push([]);
    for (var q = 1; q < pic.size; q++) {
      w = Math.floor(pic.indici[q] / winN);
      if (w < nFin) intervalliFin[w].push(pic.tempi[q] - pic.tempi[q - 1]);
    }
    var cadFin = [];
    var accettata = [];
    for (w = 0; w < nFin; w++) {
      var cad = intervalliFin[w].length >= cfg.intervalli_min_finestra ? 60.0 / mediana(intervalliFin[w]) : null;
      cadFin.push(cad);
      var buco = false;
      for (k = w * winN; k < (w + 1) * winN; k++) if (inBuco[k]) { buco = true; break; }
      accettata.push(cad !== null && cad >= cfg.cadenza_min && cad <= cfg.cadenza_max && !buco);
    }
    function finOk(indice) { var ww = Math.floor(indice / winN); return ww < nFin && accettata[ww]; }

    var passoMin = 60.0 / cfg.cadenza_max, passoMax = 60.0 / cfg.cadenza_min;
    var cicloMin = 120.0 / cfg.cadenza_max, cicloMax = 120.0 / cfg.cadenza_min;
    function intervalli(e, salto, min, max) {
      var out = [];
      for (var qq = salto; qq < e.size; qq++) {
        if (!finOk(e.indici[qq - salto]) || !finOk(e.indici[qq])) continue;
        var d = e.tempi[qq] - e.tempi[qq - salto];
        if (d >= min && d <= max) out.push([e.indici[qq], d]);
      }
      return out;
    }
    var passiA = intervalli(pic, 1, passoMin, passoMax);
    var cicliA = intervalli(pic, 2, cicloMin, cicloMax);
    var passiB = intervalli(zeri, 1, passoMin, passoMax);
    var cicliB = intervalli(zeri, 2, cicloMin, cicloMax);
    function contaEventi(e) { var s = 0; for (var ii = 0; ii < e.size; ii++) if (finOk(e.indici[ii])) s++; return s; }
    function secondi(l) { return l.map(function (x) { return x[1]; }); }
    function cadenza(l) { return l.length === 0 ? null : 60.0 / media(secondi(l)); }
    function statistiche(l) {
      var d = secondi(l);
      var m = d.length === 0 ? null : media(d);
      var s = devStdCampionaria(d);
      return { n: d.length, media_s: m, dev_std_s: s, cv_percento: (m !== null && s !== null) ? s / m * 100.0 : null };
    }

    // Cadenza per blocchi.
    var wpb = Math.floor(campioni(cfg, cfg.blocco_cadenza_s) / winN);
    var blocchi = [];
    var b = 0;
    while (b * wpb < nFin) {
      var w0 = b * wpb, w1 = Math.min(w0 + wpb, nFin);
      var acc = 0;
      for (w = w0; w < w1; w++) if (accettata[w]) acc++;
      var valido = acc * 2 >= (w1 - w0);
      var cadBlocco = function (l) {
        var d = l.filter(function (x) { var ww = Math.floor(x[0] / winN); return ww >= w0 && ww < w1; }).map(function (x) { return x[1]; });
        return (!valido || d.length === 0) ? null : 60.0 / media(d);
      };
      blocchi.push({ tInizio: tG(w0 * winN), tFine: tG(w1 * winN), valido: valido, cadenzaPicchi: cadBlocco(passiA), cadenzaZero: cadBlocco(passiB) });
      b++;
    }

    // Ampiezza, RMS, jerk.
    var finestre = [];
    for (w = 0; w < nFin; w++) if (accettata[w]) finestre.push(w);
    function ampiezza(x) {
      if (finestre.length === 0) return { picco: null, max: null };
      var somma = 0.0, massimo = 0.0;
      for (var f = 0; f < finestre.length; f++) {
        var ww = finestre[f], mw = 0.0;
        for (var kk = ww * winN; kk < (ww + 1) * winN; kk++) { var a = Math.abs(x[kk]); if (a > mw) mw = a; }
        somma += mw;
        if (mw > massimo) massimo = mw;
      }
      return { picco: somma / finestre.length, max: massimo };
    }
    function rms(x) {
      if (finestre.length === 0) return null;
      var somma = 0.0;
      for (var f = 0; f < finestre.length; f++) {
        var ww = finestre[f], s = 0.0, kk;
        for (kk = ww * winN; kk < (ww + 1) * winN; kk++) s += x[kk];
        var mw = s / winN;
        var qq = 0.0;
        for (kk = ww * winN; kk < (ww + 1) * winN; kk++) qq += (x[kk] - mw) * (x[kk] - mw);
        somma += qq / winN;
      }
      return Math.sqrt(somma / finestre.length);
    }
    function rmsDiretto(x) {
      if (finestre.length === 0) return null;
      var somma = 0.0;
      for (var f = 0; f < finestre.length; f++) {
        var ww = finestre[f], qq = 0.0;
        for (var kk = ww * winN; kk < (ww + 1) * winN; kk++) qq += x[kk] * x[kk];
        somma += qq / winN;
      }
      return Math.sqrt(somma / finestre.length);
    }
    function norma3(a, bb, cc) { return (a === null || bb === null || cc === null) ? null : Math.sqrt(a * a + bb * bb + cc * cc); }

    var assiNomi = ["ax", "ay", "az", "v", "ap", "ml"];
    var assiSerie = [lx, ly, lz, vapml[0], vapml[1], vapml[2]];
    var ampiezze = {}, rmsMap = {}, jerkMap = {};
    for (var ai = 0; ai < assiNomi.length; ai++) {
      ampiezze[assiNomi[ai]] = ampiezza(assiSerie[ai]);
      rmsMap[assiNomi[ai]] = rms(assiSerie[ai]);
      jerkMap[assiNomi[ai]] = rmsDiretto(derivata(assiSerie[ai], dt));
    }
    ampiezze.magnitudine = ampiezza(lm);
    rmsMap.magnitudine = norma3(rmsMap.ax, rmsMap.ay, rmsMap.az);
    jerkMap.vettore = norma3(jerkMap.ax, jerkMap.ay, jerkMap.az);

    // Harmonic ratio.
    var hrN = campioni(cfg, cfg.finestra_hr_s);
    var wph = Math.floor(hrN / winN);
    var freqOrig = frequenzaHz(lin);
    var hrV = [], hrAp = [], hrMl = [];
    var armonicheMin = null, blocchiHr = 0;
    var h = 0;
    while ((h + 1) * wph <= nFin) {
      var tutte = true;
      for (w = h * wph; w < (h + 1) * wph; w++) if (!accettata[w]) { tutte = false; break; }
      var k0 = h * hrN, k1 = k0 + hrN;
      var d = passiA.filter(function (x) { return x[0] >= k0 && x[0] < k1; }).map(function (x) { return x[1]; });
      if (tutte && d.length > 0) {
        var fc = 60.0 / media(d) / 120.0;
        var kMax = 0;
        for (var kk = 1; kk <= cfg.n_armoniche; kk++) if (kk * fc < 0.5 * freqOrig) kMax = kk;
        if (kMax >= 2) {
          blocchiHr++;
          armonicheMin = armonicheMin === null ? kMax : Math.min(armonicheMin, kMax);
          var aV = ampiezzeArmoniche(grezzi[0], k0, hrN, fc, dt, kMax);
          var aAp = ampiezzeArmoniche(grezzi[1], k0, hrN, fc, dt, kMax);
          var aMl = ampiezzeArmoniche(grezzi[2], k0, hrN, fc, dt, kMax);
          var x1 = rapporto(aV, true); if (x1 !== null) hrV.push(x1);
          var x2 = rapporto(aAp, true); if (x2 !== null) hrAp.push(x2);
          var x3 = rapporto(aMl, false); if (x3 !== null) hrMl.push(x3);
        }
      }
      h++;
    }

    var metriche = {
      passi_picchi: contaEventi(pic),
      passi_zero: contaEventi(zeri),
      cadenza_picchi: cadenza(passiA),
      cadenza_zero: cadenza(passiB),
      tempo_passo: statistiche(passiA),
      tempo_ciclo: statistiche(cicliA),
      tempo_passo_zero: statistiche(passiB),
      tempo_ciclo_zero: statistiche(cicliB),
      ampiezza: ampiezze,
      rms: rmsMap,
      jerk_rms: jerkMap,
      harmonic_ratio: {
        v: hrV.length === 0 ? null : media(hrV),
        ap: hrAp.length === 0 ? null : media(hrAp),
        ml: hrMl.length === 0 ? null : media(hrMl),
        blocchi: blocchiHr
      },
      indice_simmetria: null,
      indice_simmetria_nota: "richiede due sensori"
    };

    var configurazione = {};
    for (var ck in cfg) configurazione[ck] = cfg[ck];
    configurazione.assi_richiesti = cfg.assi;
    configurazione.assi = assi.tipo;
    configurazione.sorgente = r.sorgente;
    configurazione.frequenza_originale_hz = freqOrig;
    configurazione.buco_max_s = bucoMax;

    var puntiBuco = 0;
    for (k = 0; k < n; k++) if (inBuco[k]) puntiBuco++;
    var qualita = {
      campioni: n,
      campioni_originali: lin.size,
      campioni_originali_gravita: grav !== null ? grav.size : 0,
      campioni_scartati: r.campioniScartati,
      buchi: buchi(lin, bucoMax) + (grav !== null ? buchi(grav, bucoMax) : 0),
      punti_in_buco: puntiBuco,
      durata_s: (n - 1) * dt,
      finestre_totali: nFin,
      finestre_accettate: finestre.length,
      durata_cammino_s: finestre.length * cfg.finestra_cammino_s,
      armoniche_usate: armonicheMin
    };

    return {
      configurazione: configurazione,
      qualita: qualita,
      metriche: metriche,
      serie: serie,
      picchi: pic,
      zeri: zeri,
      finestreAccettate: accettata,
      cadenzaFinestre: cadFin,
      blocchi: blocchi
    };
  }

  /** (RisultatoAnalisi.toMap) - configurazione, qualità, metriche, eventi; senza le serie. */
  function perJson(r) {
    return {
      configurazione: r.configurazione,
      qualita: r.qualita,
      metriche: r.metriche,
      eventi: {
        indici_picchi: r.picchi.indici,
        tempi_picchi_s: r.picchi.tempi,
        indici_zero: r.zeri.indici,
        tempi_zero_s: r.zeri.tempi,
        finestre_accettate: r.finestreAccettate.map(function (a) { return a ? 1 : 0; }),
        cadenza_blocchi_picchi: r.blocchi.map(function (b) { return b.cadenzaPicchi; }),
        cadenza_blocchi_zero: r.blocchi.map(function (b) { return b.cadenzaZero; })
      }
    };
  }

  // ---------------------------------------------------------------- Report (Report.kt)

  function unita(percorso) {
    if (percorso.indexOf("metriche.cadenza") === 0) return "passi/min";
    if (percorso.indexOf("metriche.passi") === 0) return "passi";
    if (/cv_percento$/.test(percorso)) return "%";
    if (/_s$/.test(percorso)) return "s";
    if (percorso.indexOf("metriche.ampiezza") === 0 || percorso.indexOf("metriche.rms") === 0) return "m/s²";
    if (percorso.indexOf("metriche.jerk_rms") === 0) return "m/s³";
    if (/_hz$/.test(percorso)) return "Hz";
    if (percorso === "configurazione.isteresi") return "m/s²";
    if (percorso.indexOf("configurazione.cadenza") === 0) return "passi/min";
    return "";
  }

  function righeReport(r, intestazione) {
    var out = [];
    var k;
    intestazione = intestazione || {};
    for (k in intestazione) out.push({ sezione: "sessione", nome: k, valore: intestazione[k], unita: "" });
    function visita(sezione, prefisso, m) {
      for (var kk in m) {
        var nome = prefisso === "" ? kk : prefisso + "." + kk;
        var v = m[kk];
        if (v !== null && typeof v === "object" && !Array.isArray(v)) visita(sezione, nome, v);
        else out.push({ sezione: sezione, nome: nome, valore: v, unita: unita(sezione + "." + nome) });
      }
    }
    visita("metriche", "", r.metriche);
    visita("qualita", "", r.qualita);
    visita("configurazione", "", r.configurazione);
    return out;
  }

  function testoCsv(v) {
    var s = v === null || v === undefined ? "" : String(v);
    return /[",\n]/.test(s) ? "\"" + s.replace(/"/g, "\"\"") + "\"" : s;
  }

  function reportCsv(r, intestazione) {
    var s = "sezione,nome,valore,unita\r\n";
    righeReport(r, intestazione).forEach(function (x) {
      s += x.sezione + "," + testoCsv(x.nome) + "," + testoCsv(x.valore) + "," + testoCsv(x.unita) + "\r\n";
    });
    return s;
  }

  function formatta(v) {
    if (v === null || v === undefined) return "—";
    if (typeof v === "boolean") return v ? "sì" : "no";
    if (typeof v === "number" && !Number.isInteger(v)) return v.toFixed(3).replace(".", ",");
    return String(v);
  }

  var ETICHETTE = [
    ["passi_picchi", "Passi (picchi della magnitudine)"],
    ["passi_zero", "Passi (passaggi per lo zero)"],
    ["cadenza_picchi", "Cadenza (picchi)"],
    ["cadenza_zero", "Cadenza (passaggi per lo zero)"],
    ["tempo_passo.media_s", "Tempo di passo, media"],
    ["tempo_passo.dev_std_s", "Tempo di passo, dev. std"],
    ["tempo_passo.cv_percento", "Tempo di passo, CV"],
    ["tempo_ciclo.media_s", "Tempo di ciclo, media"],
    ["tempo_ciclo.dev_std_s", "Tempo di ciclo, dev. std"],
    ["tempo_ciclo.cv_percento", "Tempo di ciclo, CV"],
    ["harmonic_ratio.v", "Harmonic ratio V"],
    ["harmonic_ratio.ap", "Harmonic ratio AP"],
    ["harmonic_ratio.ml", "Harmonic ratio ML"],
    ["harmonic_ratio.blocchi", "Blocchi da 10 s per HR"],
    ["rms.magnitudine", "RMS magnitudine"],
    ["jerk_rms.vettore", "Jerk RMS (vettore)"],
    ["ampiezza.magnitudine.picco", "Ampiezza di picco magnitudine"],
    ["indice_simmetria", "Indice di simmetria"]
  ];

  function principali(r) {
    var tutte = {};
    righeReport(r).forEach(function (x) { if (x.sezione === "metriche") tutte[x.nome] = x; });
    var out = [];
    ETICHETTE.forEach(function (e) {
      var x = tutte[e[0]];
      if (x) out.push([e[1], e[0] === "indice_simmetria" ? "— (richiede due sensori)" : formatta(x.valore), x.unita]);
    });
    return out;
  }

  function pad(s, n, destra) {
    s = String(s);
    while (s.length < n) s = destra ? " " + s : s + " ";
    return s;
  }

  function reportTesto(r, intestazione) {
    var s = "REPORT ANALISI DEL CAMMINO\nStrumento di ricerca, non dispositivo medico.\n\n";
    intestazione = intestazione || {};
    for (var k in intestazione) s += k + ": " + formatta(intestazione[k]) + "\n";
    s += "\nMETRICHE PRINCIPALI\n";
    principali(r).forEach(function (p) { s += "  " + pad(p[0], 34) + " " + pad(p[1], 14, true) + " " + p[2] + "\n"; });
    var sezione = "";
    righeReport(r).forEach(function (x) {
      if (x.sezione !== sezione) { sezione = x.sezione; s += "\n" + sezione.toUpperCase() + " (dettaglio)\n"; }
      s += "  " + pad(x.nome, 40) + " " + pad(formatta(x.valore), 14, true) + " " + x.unita + "\n";
    });
    s += "\nNota: il telefono in tasca non è un sensore di tallone; ampiezze, RMS e jerk non sono " +
      "confrontabili con valori misurati sul piede. Parametri provvisori: vedi docs/analisi-specifica.md.\n";
    return s;
  }

  // ---- Regolarità passo-passo (Regolarita.kt) ---------------------------------------------
  // Non fa parte della specifica di analisi: usa i tempi dei picchi del metodo A già calcolati.
  // Parametri uguali ad analisi/regolarita.json (verificato dal test di parità).
  var CONFIG_REGOLARITA = {
    versione: "1.0.0",
    intervallo_min_s: 0.3,
    intervallo_max_s: 2.5,
    finestra_intervalli: 8,
    soglia_consonanza_pct: 2.0,
    soglia_dissonanza_pct: 10.0
  };

  /** Indice 0..1 da una differenza relativa in % (Regolarita.indice). */
  function indiceRegolarita(diffRelPct, cfg) {
    var x = (diffRelPct - cfg.soglia_consonanza_pct) / (cfg.soglia_dissonanza_pct - cfg.soglia_consonanza_pct);
    return 1.0 - Math.min(Math.max(x, 0.0), 1.0);
  }

  /** (Regolarita.calcola) */
  function regolarita(tempi, cfg) {
    cfg = cfg || CONFIG_REGOLARITA;
    var nT = Math.max(tempi.length - 1, 0);
    var t = [], valido = [], i;
    for (i = 0; i < nT; i++) { t.push(tempi[i + 1] - tempi[i]); valido.push(t[i] >= cfg.intervallo_min_s && t[i] <= cfg.intervallo_max_s); }
    var somma = 0.0, nv = 0;
    for (i = 0; i < nT; i++) if (valido[i]) { somma += t[i]; nv++; }
    var media = nv > 0 ? somma / nv : null;
    var cv = null;
    if (nv >= 2 && media !== null) {
      var q = 0.0;
      for (i = 0; i < nT; i++) if (valido[i]) q += (t[i] - media) * (t[i] - media);
      cv = Math.sqrt(q / (nv - 1)) / media * 100.0;
    }
    var d = [], coppia = [], istante = [];
    for (i = 0; i < nT - 1; i++) {
      if (valido[i] && valido[i + 1]) {
        d.push(Math.abs(t[i + 1] - t[i]));
        coppia.push((t[i] + t[i + 1]) / 2.0);
        istante.push(tempi[i + 2]);
      }
    }
    var diffMedia = null, diffRel = null, ind = null;
    if (d.length > 0 && media !== null) {
      var s = 0.0;
      for (i = 0; i < d.length; i++) s += d[i];
      diffMedia = s / d.length;
      diffRel = diffMedia / media * 100.0;
      ind = indiceRegolarita(diffRel, cfg);
    }
    var w = cfg.finestra_intervalli, st = [], si = [];
    for (var k = 0; k < d.length; k++) {
      var da = Math.max(0, k - w + 1), sd = 0.0, sc = 0.0;
      for (var j = da; j <= k; j++) { sd += d[j]; sc += coppia[j]; }
      st.push(istante[k]);
      si.push(indiceRegolarita(sd / sc * 100.0, cfg));
    }
    return {
      configurazione: cfg,
      n_intervalli: nv,
      n_differenze: d.length,
      media_s: media,
      cv_pct: cv,
      diff_media_s: diffMedia,
      diff_rel_pct: diffRel,
      indice: ind,
      serie_tempi_s: st,
      serie_indice: si
    };
  }

  var api = {
    CONFIG_PREDEFINITA: CONFIG_PREDEFINITA,
    configura: configura,
    leggiCsv: leggiCsv,
    leggiApp: leggiApp,
    leggiWeb: leggiWeb,
    butterworth2: butterworth2,
    filtfilt: filtfilt,
    ricampiona: ricampiona,
    puntiGriglia: puntiGriglia,
    ampiezzeArmoniche: ampiezzeArmoniche,
    rapporto: rapporto,
    analizza: analizza,
    perJson: perJson,
    reportCsv: reportCsv,
    reportTesto: reportTesto,
    principali: principali,
    formatta: formatta,
    CONFIG_REGOLARITA: CONFIG_REGOLARITA,
    regolarita: regolarita
  };

  if (typeof module !== "undefined" && module.exports) module.exports = api;
  else radice.AnalisiCore = api;
})(this);
