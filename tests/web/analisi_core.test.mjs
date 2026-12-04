// Criteri S1–S12 sul porting JavaScript (sezione 9.1). Esegui: node --test tests/web/*.test.mjs
import test from 'node:test';
import assert from 'node:assert/strict';
import { AnalisiCore as A, cfg, CONFIG_HTML, CONFIG_FILE, HTML } from './carica_core.mjs';
import * as S from './sintetici.mjs';

const conModifica = (sez, k, v) => A.config({ ...CONFIG_FILE, [sez]: { ...CONFIG_FILE[sez], [k]: v } });
const rms = (v, a, b) => { let s = 0; for (let i = a; i < b; i++) s += v[i] * v[i]; return Math.sqrt(s / (b - a)); };
const vicino = (x, atteso, tol, msg) => assert.ok(Math.abs(x - atteso) <= tol, `${msg ?? ''} valore ${x}, atteso ${atteso} ± ${tol}`);

test('config incorporata nella pagina identica ad analisi/config.json', () => {
  assert.deepEqual(CONFIG_HTML, CONFIG_FILE);
});

test('la pagina non contiene chiamate di rete e blocca connect-src', () => {
  for (const vietato of ['fetch(', 'XMLHttpRequest', 'WebSocket', 'sendBeacon', 'EventSource', 'http://', 'https://']) {
    assert.ok(!HTML.includes(vietato), `trovato ${vietato}`);
  }
  assert.match(HTML, /connect-src 'none'/);
});

test('S1 ricampionamento di una retta esatto', () => {
  const t = S.tempi(60, 20, 0.002, new S.Rumore(11));
  const x = t.map((tt) => 3 * tt + 1);
  const n = A.puntiGriglia(t, 100);
  const y = A.ricampiona(t, x, 100, n, 0.05);
  let max = 0;
  for (let k = 0; k < n; k++) { assert.ok(!Number.isNaN(y[k])); max = Math.max(max, Math.abs(y[k] - (3 * (k / 100) + 1))); }
  assert.ok(max <= 1e-12, `errore ${max}`);
});

test('S2 buco non valido e finestra esclusa', () => {
  const t = S.conBuco(S.tempi(100, S.S4_DURATA, 0, new S.Rumore(1)), 20.0, 20.08);
  const e = A.analizzaCsv(S.csvApp(t, S.s4, 0.1, 4, false, cfg), cfg);
  for (let k = 2001; k <= 2007; k++) assert.ok(Number.isNaN(e.serie.ax[k]));
  assert.ok(!Number.isNaN(e.serie.ax[2000]) && !Number.isNaN(e.serie.ax[2008]));
  assert.equal(e.risultato.ingresso.buchi.numero, 1);
  assert.equal(e.serie.finestreAccettate[10], false);
  assert.ok(e.serie.finestreAccettate[9] && e.serie.finestreAccettate[11]);
});

test('S3 risposta del filtro', () => {
  const c = A.coefficienti(15, 100);
  const g = (f) => {
    const x = Float64Array.from({ length: 1000 }, (_, i) => S.sinusoide(i / 100, f));
    const y = new Float64Array(1000);
    A.filtra(x, 0, 1000, y, c, true, 30);
    return rms(y, 100, 900) / rms(x, 100, 900);
  };
  vicino(g(1), 1, 0.001, '1 Hz');
  vicino(g(15), 0.5, 0.01, '15 Hz');
  assert.ok(g(40) <= 0.002);
});

test('S4 cento picchi a 100 Hz (app)', () => {
  const t = S.tempi(100, S.S4_DURATA, 0, new S.Rumore(1));
  const r = A.analizzaCsv(S.csvApp(t, S.s4, 0.1, 4, false, cfg), cfg).risultato;
  assert.equal(r.eventi.picchi, 100);
  vicino(r.metriche.cadenza_picchi.valore, 100, 0.5);
});

test('S4 cento picchi a 60 Hz (web, jitter, gravità)', () => {
  const t = S.tempi(60, S.S4_DURATA, 0.002, new S.Rumore(7));
  const r = A.analizzaCsv(S.csvWeb(t, S.s4, 0.1, 5, true), cfg).risultato;
  assert.equal(r.eventi.picchi, 100);
  vicino(r.metriche.cadenza_picchi.valore, 100, 0.5);
  vicino(r.ingresso.fs_ingresso_misurata_hz, 60, 1);
  assert.equal(r.ingresso.ricampionato_da_bassa_frequenza, true);
});

test('S5 novanta salite per lo zero', () => {
  const t = S.tempi(100, 60, 0, new S.Rumore(1));
  const c = conModifica('eventi', 'sorgente', 'zero');
  for (const gravita of [false, true]) {
    const r = A.analizzaCsv(S.csvApp(t, S.s5, 0.15, 9, gravita, cfg), c).risultato;
    assert.equal(r.eventi.zero, 90);
    vicino(r.metriche.cadenza_zero.valore, 90, 0.5);
    assert.equal(r.assi.segmenti[0].verticale_usato, gravita ? 'gravita' : cfg.asseVerticaleRipiego);
  }
});

test('S6 solo rumore: nessun passo', () => {
  const t = S.tempi(100, 30, 0, new S.Rumore(1));
  const r = A.analizzaCsv(S.csvApp(t, () => [0, 0, 0], 0.15, 13, false, cfg), cfg).risultato;
  assert.equal(r.eventi.zero, 0);
  assert.equal(r.finestre.accettate, 0);
  assert.equal(r.metriche.cadenza_picchi.valore, null);
});

test('S7 tempo di cammino', () => {
  const t = S.tempi(100, 40, 0, new S.Rumore(1));
  const r = A.analizzaCsv(S.csvApp(t, S.s7, 0.05, 17, false, cfg), cfg).risultato;
  vicino(r.finestre.tempo_cammino_s, 30, 2);
});

test('S8 statistiche note', () => {
  const v = [0.5, 0.6, 0.55, 0.65, 0.45];
  vicino(A.media(v), 0.55, 1e-9);
  vicino(A.ds(v), Math.sqrt(0.025 / 4), 1e-9);
  vicino(A.mediana(v), 0.55, 1e-12);
  vicino(A.percentile(v, 87.5), 0.625, 1e-12);
});

test('S9 harmonic ratio noto', () => {
  const t = S.tempi(100, 40, 0, new S.Rumore(1));
  const r = A.analizzaCsv(S.csvApp(t, S.s9, 0, 1, false, cfg), cfg).risultato;
  vicino(r.metriche.hr_ap.valore, 2, 0.02);
  vicino(r.metriche.hr_ml.valore, 0.5, 0.005);
});

test('S10 jerk di una sinusoide', () => {
  const t = S.tempi(100, 40, 0, new S.Rumore(1));
  const r = A.analizzaCsv(S.csvApp(t, S.s10, 0, 1, false, cfg), cfg).risultato;
  const atteso = 2 * Math.PI * 2 / Math.sqrt(2);
  assert.ok(Math.abs(r.metriche.jerk_rms_ax.valore - atteso) / atteso <= 0.01);
});

test('S11 S12 simmetria vuota e configurazione nel risultato', () => {
  const t = S.tempi(100, S.S4_DURATA, 0, new S.Rumore(1));
  const r = A.analizzaCsv(S.csvApp(t, S.s4, 0.1, 4, false, cfg), cfg).risultato;
  assert.equal(r.metriche.indice_simmetria.valore, null);
  assert.equal(r.metriche.indice_simmetria.motivo, 'richiede due sensori');
  assert.deepEqual(r.configurazione, CONFIG_FILE);
  assert.ok(typeof r.ingresso.fs_ingresso_misurata_hz === 'number');
  for (const [nome, m] of Object.entries(r.metriche)) assert.deepEqual(Object.keys(m).sort(), ['motivo', 'n', 'unita', 'valore'], nome);
  const csv = A.reportCsv(r), txt = A.reportTesto(r);
  for (const s of [csv, txt]) { assert.ok(s.includes('fc_hz')); assert.ok(s.includes('fs_ingresso_misurata_hz')); }
});

test('tempi epoca letti senza perdita (BigInt)', () => {
  const reg = A.leggiCsv('t_ns,sensor_id,ax,ay,az,gx,gy,gz\n1733300000000000001,linear_acc,0,0,0,,,\n1733300000010000001,linear_acc,0,0,1,,,\n', cfg);
  assert.equal(reg.t[1], 0.01);
});

test('tempi non crescenti scartati', () => {
  const reg = A.leggiCsv('t_ms,ax,ay,az\n0,0,0,0\n10,1,1,1\n10,2,2,2\n5,3,3,3\n20,4,4,4\n', cfg);
  assert.equal(reg.t.length, 3);
  assert.equal(reg.campioniScartati, 2);
});

test('generatore di rumore identico a Kotlin (primi valori)', () => {
  // Valori del xorshift32 standard con seme 1 (verificati anche in Python): 270369, 67634689, 2647435461
  const r = new S.Rumore(1);
  const attesi = [270369, 67634689, 2647435461].map((u) => u / 4294967296 * 2 - 1);
  for (const a of attesi) assert.equal(r.prossimo(), a);
});
