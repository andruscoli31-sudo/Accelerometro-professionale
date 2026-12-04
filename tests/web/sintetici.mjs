// Segnali sintetici dei criteri S1–S12: stessa costruzione di Sintetici.kt (stesso generatore xorshift32).
export class Rumore {
  constructor(seme) { this.s = (seme === 0 ? 1 : seme) | 0; }
  prossimo() {
    let s = this.s;
    s ^= s << 13; s ^= s >>> 17; s ^= s << 5;
    this.s = s | 0;
    return (s >>> 0) / 4294967296 * 2 - 1;
  }
}

export function impulsi(t, centri, ampiezza, sigma = 0.025) {
  let v = 0;
  for (const c of centri) { const d = (t - c) / sigma; if (d > -8 && d < 8) v += ampiezza * Math.exp(-0.5 * d * d); }
  return v;
}
export const centri = (inizio, periodo, n) => Array.from({ length: n }, (_, i) => inizio + i * periodo);
export const sinusoide = (t, f, a = 1) => a * Math.sin(2 * Math.PI * f * t);
export const cosinusoide = (t, f, a = 1) => a * Math.cos(2 * Math.PI * f * t);

export function tempi(fs, durata, jitter, rumore) {
  const n = Math.floor(durata * fs) + 1;
  return Float64Array.from({ length: n }, (_, i) => {
    const base = i / fs;
    return jitter > 0 && i > 0 && i < n - 1 ? base + jitter * rumore.prossimo() : base;
  });
}

export function csvApp(t, segnale, ampRumore, seme, gravita = false, cfg) {
  const r = new Rumore(seme);
  const base = 1733300000000000000n;
  let s = 't_ns,sensor_id,ax,ay,az,gx,gy,gz\n';
  for (const tt of t) {
    const v = segnale(tt);
    const x = v[0] + ampRumore * r.prossimo(), y = v[1] + ampRumore * r.prossimo(), z = v[2] + ampRumore * r.prossimo();
    const tns = base + BigInt(Math.round(tt * 1e9));
    s += `${tns},${cfg.sensorIdLineare},${x},${y},${z},,,\n`;
    if (gravita) s += `${tns + 1000n},${cfg.sensorIdGravita},${x},${y},${z + 9.81},,,\n`;
  }
  return s;
}

export function csvWeb(t, segnale, ampRumore, seme, gravita = false) {
  const r = new Rumore(seme);
  let s = gravita ? 't_ms,ax,ay,az,gx,gy,gz,ax_g,ay_g,az_g\n' : 't_ms,ax,ay,az,gx,gy,gz\n';
  for (const tt of t) {
    const v = segnale(tt);
    const x = v[0] + ampRumore * r.prossimo(), y = v[1] + ampRumore * r.prossimo(), z = v[2] + ampRumore * r.prossimo();
    s += `${12345.5 + tt * 1000},${x},${y},${z},,,` + (gravita ? `,${x},${y},${z + 9.81}` : '') + '\n';
  }
  return s;
}

export const S4_DURATA = 62;
export const s4 = (t) => [0, 0, impulsi(t, centri(1.0, 0.6, 100), 3.0)];
export const s5 = (t) => [0, 0, -cosinusoide(t, 1.5)];
export const s7 = (t) => [0, 0, impulsi(t, centri(0.3, 0.6, 50), 3.0)];
export const s9 = (t) => {
  const a = cosinusoide(t, 1.0, 0.1) + cosinusoide(t, 3.0, 0.1) + sinusoide(t, 2.0, 0.2) + sinusoide(t, 4.0, 0.2);
  return [a, a, impulsi(t, centri(0.25, 0.5, 80), 8.0)];
};
export const s10 = (t) => [sinusoide(t, 2.0), 0, impulsi(t, centri(0.25, 0.5, 80), 8.0)];
export const conBuco = (t, da, a) => Float64Array.from(Array.from(t).filter((x) => x <= da || x >= a));
