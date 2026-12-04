// Carica il nucleo di analisi direttamente da docs/web/analisi.html, così i test
// verificano esattamente il codice che gira nel browser (nessuna copia separata).
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import path from 'node:path';

const qui = path.dirname(fileURLToPath(import.meta.url));
export const RADICE = path.resolve(qui, '..', '..');
export const HTML = readFileSync(path.join(RADICE, 'docs', 'web', 'analisi.html'), 'utf8');

function blocco(inizio, fine) {
  const a = HTML.indexOf(inizio);
  const b = HTML.indexOf(fine, a);
  if (a < 0 || b < 0) throw new Error(`blocco non trovato: ${inizio}`);
  return HTML.slice(a + inizio.length, b);
}

const codice = blocco('/* INIZIO-NUCLEO', '/* FINE-NUCLEO */');
// Il blocco inizia dentro un commento: lo si riapre per mantenere il codice valido.
export const AnalisiCore = new Function('/*' + codice + '\nreturn AnalisiCore;')();

export const CONFIG_HTML = JSON.parse(blocco('<script type="application/json" id="config-analisi">', '</script>'));
export const CONFIG_FILE = JSON.parse(readFileSync(path.join(RADICE, 'analisi', 'config.json'), 'utf8'));
export const cfg = AnalisiCore.config(CONFIG_FILE);
