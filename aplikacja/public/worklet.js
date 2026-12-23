// Zbiera dźwięk w porcjach po 2048 próbek i wysyła wszystkie kanały do aplikacji.
class Zbieracz extends AudioWorkletProcessor {
  constructor() { super(); this.n = 0; this.buf = []; }
  process(inputs) {
    const ch = inputs[0];
    if (!ch.length) return true;
    if (this.buf.length !== ch.length) { this.buf = ch.map(() => new Float32Array(2048)); this.n = 0; }
    ch.forEach((c, i) => this.buf[i].set(c, this.n));
    this.n += ch[0].length;
    if (this.n >= 2048) {
      this.port.postMessage(this.buf, this.buf.map((b) => b.buffer));
      this.buf = ch.map(() => new Float32Array(2048));
      this.n = 0;
    }
    return true;
  }
}
registerProcessor('zbieracz', Zbieracz);
