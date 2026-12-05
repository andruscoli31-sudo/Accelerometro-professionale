// Prova di parità Kotlin / JavaScript (docs/analisi-specifica.md, sezione 9.2).
// Uso: node docs/web/test/parita.mjs [cartella_parita]
// La cartella (predefinita android/sensing-core/build/parita) è scritta dai test Kotlin:
//   input/<caso>.csv  e  kotlin/<caso>.json
import { createRequire } from "node:module";
import { readFileSync, readdirSync, existsSync } from "node:fs";
import { join, dirname } from "node:path";
import { fileURLToPath } from "node:url";

const require = createRequire(import.meta.url);
const qui = dirname(fileURLToPath(import.meta.url));
const radice = join(qui, "..", "..", "..");
const core = require(join(qui, "..", "analisi-core.js"));

const TOLL_REL = 1e-9;
const TOLL_ABS = 1e-12;
const CHIAVI_ESATTE = /^(indici_picchi|indici_zero|finestre_accettate|passi_picchi|passi_zero|n|campioni.*|buchi|punti_in_buco|finestre_totali|finestre_accettate|blocchi|armoniche_usate|n_intervalli|n_differenze|finestra_intervalli)$/;

let errori = 0;
function errore(msg) { errori++; console.log("ERRORE  " + msg); }

// 1. Configurazione JS uguale ad analisi/config.json.
const configFile = JSON.parse(readFileSync(join(radice, "analisi", "config.json"), "utf8"));
const chiaviFile = Object.keys(configFile).sort().join(",");
const chiaviJs = Object.keys(core.CONFIG_PREDEFINITA).sort().join(",");
if (chiaviFile !== chiaviJs) errore("chiavi di configurazione diverse: file [" + chiaviFile + "] js [" + chiaviJs + "]");
for (const k of Object.keys(configFile)) {
  if (configFile[k] !== core.CONFIG_PREDEFINITA[k]) errore(`config.${k}: file ${configFile[k]} js ${core.CONFIG_PREDEFINITA[k]}`);
}
console.log("Configurazione JS = analisi/config.json: " + (errori === 0 ? "OK" : "DIVERSA"));

// 2. Nessuna richiesta di rete nella pagina web.
const vietati = [/\bfetch\s*\(/, /XMLHttpRequest/, /WebSocket/, /sendBeacon/, /EventSource/, /\bimport\s*\(/, /<script[^>]+src=["']https?:/i, /<link[^>]+href=["']https?:/i, /url\(\s*["']?https?:/i];
for (const f of ["analisi.html", "analisi-core.js"]) {
  const p = join(qui, "..", f);
  if (!existsSync(p)) { errore("file mancante: " + f); continue; }
  const testo = readFileSync(p, "utf8");
  for (const re of vietati) if (re.test(testo)) errore(`${f}: contiene ${re}`);
}
console.log("Nessuna richiesta di rete in analisi.html e analisi-core.js: " + (errori === 0 ? "OK" : "NO"));

// 3. Parità dei risultati.
const cartella = process.argv[2] || join(radice, "android", "sensing-core", "build", "parita");
if (!existsSync(join(cartella, "input"))) {
  console.log(`Cartella ${cartella}/input assente: esegui prima i test Kotlin (./gradlew :sensing-core:test).`);
  process.exit(errori === 0 ? 2 : 1);
}

function confronta(percorso, k, j, stat) {
  const nome = percorso.split(".").pop();
  if (k === null || j === null || k === undefined || j === undefined) {
    if (!(k === null || k === undefined) || !(j === null || j === undefined)) errore(`${percorso}: kotlin ${k} js ${j}`);
    return;
  }
  if (Array.isArray(k)) {
    if (!Array.isArray(j) || k.length !== j.length) { errore(`${percorso}: lunghezze diverse ${k.length} / ${j && j.length}`); return; }
    for (let i = 0; i < k.length; i++) confronta(`${percorso}[${i}]`.replace(/\[\d+\]$/, "") === percorso ? percorso : percorso, k[i], j[i], stat);
    return;
  }
  if (typeof k === "object") {
    for (const c of new Set([...Object.keys(k), ...Object.keys(j)])) confronta(percorso ? percorso + "." + c : c, k[c], j[c], stat);
    return;
  }
  if (typeof k === "number") {
    if (typeof j !== "number") { errore(`${percorso}: kotlin ${k} js ${j}`); return; }
    if (CHIAVI_ESATTE.test(nome)) {
      if (k !== j) errore(`${percorso}: conteggio diverso kotlin ${k} js ${j}`);
      return;
    }
    const diff = Math.abs(k - j);
    const rel = diff / Math.max(Math.abs(k), Math.abs(j));
    if (diff > TOLL_ABS && rel > TOLL_REL) errore(`${percorso}: kotlin ${k} js ${j} (rel ${rel.toExponential(2)})`);
    if (diff > 0 && rel > stat.maxRel) { stat.maxRel = rel; stat.dove = percorso; }
    return;
  }
  if (k !== j) errore(`${percorso}: kotlin ${k} js ${j}`);
}

const casi = readdirSync(join(cartella, "input")).filter((f) => f.endsWith(".csv")).sort();
console.log("\ncaso                     passi A  passi B  finestre  cadenza A (K / JS)          diff. rel. max   esito");
let erroriPrima = errori;
for (const f of casi) {
  const nome = f.replace(/\.csv$/, "");
  const pk = join(cartella, "kotlin", nome + ".json");
  if (!existsSync(pk)) { errore(`${nome}: manca il risultato Kotlin`); continue; }
  const kotlin = JSON.parse(readFileSync(pk, "utf8"));
  const js = JSON.parse(JSON.stringify(core.perJson(core.analizza(core.leggiCsv(readFileSync(join(cartella, "input", f), "utf8"))))));
  const stat = { maxRel: 0, dove: "" };
  const prima = errori;
  confronta("", kotlin, js, stat);
  const m = js.metriche, q = js.qualita;
  console.log(
    nome.padEnd(24) + " " + String(m.passi_picchi).padStart(7) + "  " + String(m.passi_zero).padStart(7) + "  " +
    (q.finestre_accettate + "/" + q.finestre_totali).padStart(8) + "  " +
    (String(kotlin.metriche.cadenza_picchi) + " / " + String(m.cadenza_picchi)).padEnd(26).slice(0, 26) + "  " +
    stat.maxRel.toExponential(1).padStart(13) + "   " + (errori === prima ? "OK" : "DIVERSO")
  );
}
// 4. Regolarità passo-passo: configurazione e risultati.
const regFile = JSON.parse(readFileSync(join(radice, "analisi", "regolarita.json"), "utf8"));
for (const k of new Set([...Object.keys(regFile), ...Object.keys(core.CONFIG_REGOLARITA)])) {
  if (regFile[k] !== core.CONFIG_REGOLARITA[k]) errore(`regolarita.${k}: file ${regFile[k]} js ${core.CONFIG_REGOLARITA[k]}`);
}
const dirReg = join(cartella, "regolarita");
let casiReg = 0;
if (existsSync(dirReg)) {
  for (const f of readdirSync(dirReg).filter((x) => x.endsWith(".json")).sort()) {
    const c = JSON.parse(readFileSync(join(dirReg, f), "utf8"));
    const js = JSON.parse(JSON.stringify(core.regolarita(c.tempi)));
    const stat = { maxRel: 0, dove: "" };
    const prima = errori;
    confronta("regolarita." + f.replace(/\.json$/, ""), c.risultato, js, stat);
    casiReg++;
    console.log("regolarità " + f.replace(/\.json$/, "").padEnd(36) + " indice " + String(js.indice).slice(0, 8).padEnd(9) + (errori === prima ? "OK" : "DIVERSO"));
  }
} else errore("manca la cartella regolarita: esegui i test Kotlin");
console.log("Regolarità: configurazione JS = analisi/regolarita.json e " + casiReg + " casi confrontati.");

console.log(`\nTolleranza: conteggi e indici identici; decimali entro ${TOLL_REL} relativo o ${TOLL_ABS} assoluto.`);
console.log(errori === 0 ? `PARITÀ OK su ${casi.length} casi.` : `PARITÀ NON RAGGIUNTA: ${errori} differenze.`);
process.exit(errori === 0 ? 0 : 1);
