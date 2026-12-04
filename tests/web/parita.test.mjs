// Test di parità Kotlin/JavaScript (sezione 9.2 di docs/analisi-specifica.md).
// Prima esegui i test Kotlin, che scrivono ingressi e risultati in sensing-core/analysis/build/parita:
//   (cd sensing-core/analysis && gradle test)
//   node --test tests/web/*.test.mjs
// La cartella si può cambiare con la variabile PARITA_DIR. Se manca, il test viene saltato.
import test from 'node:test';
import assert from 'node:assert/strict';
import { existsSync, readFileSync } from 'node:fs';
import path from 'node:path';
import { AnalisiCore as A, cfg, RADICE } from './carica_core.mjs';

const CARTELLA = process.env.PARITA_DIR || path.join(RADICE, 'sensing-core', 'analysis', 'build', 'parita');
const MANIFEST = path.join(CARTELLA, 'manifest.json');
const TOLLERANZA = 1e-9;

// Confronto ricorsivo: numeri entro |K − J| ≤ 1e-9 · max(1, |K|), tutto il resto identico.
function confronta(k, j, percorso, differenze) {
  if (percorso === '.implementazione.linguaggio') return;
  if (typeof k === 'number' && typeof j === 'number') {
    if (Math.abs(k - j) > TOLLERANZA * Math.max(1, Math.abs(k))) differenze.push(`${percorso}: kotlin ${k}, js ${j}`);
    return;
  }
  if (k === null || j === null || typeof k !== 'object' || typeof j !== 'object') {
    if (k !== j) differenze.push(`${percorso}: kotlin ${JSON.stringify(k)}, js ${JSON.stringify(j)}`);
    return;
  }
  if (Array.isArray(k) !== Array.isArray(j)) { differenze.push(`${percorso}: tipo diverso`); return; }
  const chiavi = new Set([...Object.keys(k), ...Object.keys(j)]);
  for (const c of chiavi) {
    if (!(c in k) || !(c in j)) { differenze.push(`${percorso}.${c}: presente solo in ${c in k ? 'kotlin' : 'js'}`); continue; }
    confronta(k[c], j[c], `${percorso}.${c}`, differenze);
  }
}

const casi = existsSync(MANIFEST) ? JSON.parse(readFileSync(MANIFEST, 'utf8')) : [];

test('manifest di parità presente', { skip: casi.length === 0 ? `manca ${MANIFEST}: esegui prima i test Kotlin` : false }, () => {
  assert.ok(casi.length >= 8);
});

for (const caso of casi) {
  test(`parità ${caso.nome}`, () => {
    const kotlin = JSON.parse(readFileSync(caso.risultato_kotlin, 'utf8'));
    const js = A.analizzaCsv(readFileSync(caso.ingresso, 'utf8'), cfg, null).risultato;
    // Il JSON azzera la differenza tra 3 e 3.0: si confronta l'oggetto JS dopo un giro JSON.
    const differenze = [];
    confronta(kotlin, JSON.parse(JSON.stringify(js)), '', differenze);
    assert.deepEqual(differenze, [], differenze.slice(0, 20).join('\n'));
    // Conteggi ed eventi identici (non solo entro tolleranza)
    assert.equal(js.eventi.picchi, kotlin.eventi.picchi);
    assert.equal(js.eventi.zero, kotlin.eventi.zero);
    assert.equal(js.finestre.accettate, kotlin.finestre.accettate);
  });
}
