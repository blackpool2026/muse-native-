// Amplificador con compresor + limitador (mismo algoritmo que la app de Android).
const NODES = [
  [0, 0, -20, 1, 0.90],
  [1 / 3, 2, -22, 1.8, 0.90],
  [2 / 3, 6, -27, 2.6, 0.80],
  [1, 18, -38, 8, 0.50]
];
class MuseBoost extends AudioWorkletProcessor {
  constructor(options) {
    super();
    const o = (options && options.processorOptions) || {};
    this.db = o.db || 0; this.env = 0; this.lim = 1;
    const sr = sampleRate;
    this.envA = 1 - Math.exp(-1 / (0.006 * sr));
    this.envR = 1 - Math.exp(-1 / (0.160 * sr));
    this.limA = 1 - Math.exp(-1 / (0.0003 * sr));
    this.limR = 1 - Math.exp(-1 / (0.040 * sr));
    this.curve(this.db);
    this.port.onmessage = (e) => { this.db = e.data.db; this.curve(this.db); };
  }
  curve(db) {
    const p = Math.min(Math.max(db / 30, 0), 1);
    let i = 0;
    while (i < NODES.length - 2 && p > NODES[i + 1][0]) i++;
    const a = NODES[i], b = NODES[i + 1];
    const f = Math.min(Math.max((p - a[0]) / (b[0] - a[0]), 0), 1);
    const mix = (j) => a[j] + (b[j] - a[j]) * f;
    const gref = mix(1), t = mix(2), r = mix(3);
    this.knee = mix(4);
    this.k = 1 - 1 / r;
    const g = Math.min(gref + (-10 - t) * this.k, 36);
    this.thr = Math.pow(10, t / 20);
    this.gMax = Math.pow(10, g / 20);
  }
  process(inputs, outputs) {
    const inp = inputs[0], out = outputs[0];
    if (!inp || !inp.length || !out || !out.length) return true;
    const n = inp[0].length, ch = Math.min(inp.length, out.length);
    if (this.db <= 0.05 && this.lim >= 0.9999) {
      for (let c = 0; c < ch; c++) out[c].set(inp[c]);
      return true;
    }
    const knee = this.knee, kk = 1 - knee;
    for (let s = 0; s < n; s++) {
      let peak = 0;
      for (let c = 0; c < ch; c++) { const v = Math.abs(inp[c][s]); if (v > peak) peak = v; }
      this.env += (peak - this.env) * (peak > this.env ? this.envA : this.envR);
      let g = this.env <= this.thr ? this.gMax : this.gMax * Math.pow(this.env / this.thr, -this.k);
      if (this.env < 0.001) { const q = this.env / 0.001; g = g * q + (1 - q); }
      const m = peak * g;
      const tgt = m > 0.95 ? 0.95 / m : 1;
      this.lim += (tgt - this.lim) * (tgt < this.lim ? this.limA : this.limR);
      const gg = g * this.lim;
      for (let c = 0; c < ch; c++) {
        let x = inp[c][s] * gg;
        if (x > knee) x = knee + kk * Math.tanh((x - knee) / kk);
        else if (x < -knee) x = -knee - kk * Math.tanh((-x - knee) / kk);
        out[c][s] = x;
      }
    }
    return true;
  }
}
registerProcessor('muse-boost', MuseBoost);
