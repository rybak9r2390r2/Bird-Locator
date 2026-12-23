/** Mikrofon telefonu bez filtrów do rozmów, które psują śpiew ptaków. */
const RING_SEC = 4;
const MAX_SCAN_SEC = 90;
export const now = () => performance.now() / 1000;

export class Mic {
  fs = 48000;
  level = -90;
  channels = 1;
  private ctx: AudioContext | null = null;
  private stream: MediaStream | null = null;
  private ring: { ch: Float32Array[]; end: number }[] = [];
  private scan: { ch: Float32Array[]; end: number }[] | null = null;
  onEnd: (() => void) | null = null;

  async start(): Promise<void> {
    if (!navigator.mediaDevices?.getUserMedia) throw new Error('Ta przeglądarka nie daje dostępu do mikrofonu.');
    // Kontekst tworzymy przed pytaniem o zgodę, bo iPhone wymaga dotknięcia ekranu.
    const ctx = new AudioContext({ latencyHint: 'interactive' });
    this.ctx = ctx;
    try {
      void ctx.resume();
      const stream = await navigator.mediaDevices.getUserMedia({
        audio: { echoCancellation: false, noiseSuppression: false, autoGainControl: false, channelCount: { ideal: 2 } },
      });
      this.stream = stream;
      await ctx.audioWorklet.addModule(`${import.meta.env.BASE_URL}worklet.js`);
      this.fs = ctx.sampleRate;
      const src = ctx.createMediaStreamSource(stream);
      const node = new AudioWorkletNode(ctx, 'zbieracz', { numberOfOutputs: 1 });
      node.port.onmessage = (e: MessageEvent<Float32Array[]>) => this.push(e.data);
      const mute = ctx.createGain();
      mute.gain.value = 0;
      src.connect(node).connect(mute).connect(ctx.destination);
      stream.getAudioTracks()[0].onended = () => { this.stop(); this.onEnd?.(); };
      await ctx.resume();
    } catch (e) { this.stop(); throw e; }
  }
  stop(): void {
    this.stream?.getTracks().forEach((t) => { t.onended = null; t.stop(); });
    void this.ctx?.close().catch(() => {});
    this.ctx = null; this.stream = null; this.ring = []; this.scan = null;
  }
  get running() { return !!this.stream; }
  async resume() { if (this.ctx && this.ctx.state !== 'running') await this.ctx.resume(); }

  private push(ch: Float32Array[]) {
    this.channels = ch.length;
    let s = 0;
    for (const v of ch[0]) s += v * v;
    this.level = 10 * Math.log10(s / ch[0].length + 1e-9);
    const item = { ch, end: now() };
    this.ring.push(item);
    while (this.ring.length > (RING_SEC * this.fs) / 2048) this.ring.shift();
    if (this.scan && this.scan.length < (MAX_SCAN_SEC * this.fs) / 2048) this.scan.push(item);
  }
  /** Ostatnie 3 sekundy, średnia z kanałów. */
  last3(): { x: Float32Array; end: number } | null {
    const need = Math.ceil((3 * this.fs) / 2048);
    if (this.ring.length < need) return null;
    const parts = this.ring.slice(-need);
    return { x: mono(join(parts.map((p) => p.ch))), end: parts[parts.length - 1].end };
  }
  startScan() { this.scan = []; }
  endScan(): { channels: Float32Array[]; t0: number } | null {
    const s = this.scan;
    this.scan = null;
    if (!s?.length) return null;
    const channels = join(s.map((p) => p.ch));
    return { channels, t0: s[s.length - 1].end - channels[0].length / this.fs };
  }
}

export function join(parts: Float32Array[][]): Float32Array[] {
  const n = Math.min(...parts.map((p) => p.length));
  const len = parts.reduce((s, p) => s + p[0].length, 0);
  return Array.from({ length: n }, (_, c) => {
    const out = new Float32Array(len);
    let o = 0;
    for (const p of parts) { out.set(p[c], o); o += p[c].length; }
    return out;
  });
}
export function mono(ch: Float32Array[]): Float32Array {
  if (ch.length === 1) return ch[0].slice();
  // Uśrednianie mikrofonów tłumiłoby wysokie tony, więc bierzemy głośniejszy kanał.
  const e = ch.map((c) => { let s = 0; for (let i = 0; i < c.length; i += 7) s += c[i] * c[i]; return s; });
  return ch[e.indexOf(Math.max(...e))].slice();
}
/** Wczytuje plik (np. WAV z 4 mikrofonów) z zachowaniem kanałów. */
export async function decodeFile(f: File): Promise<{ channels: Float32Array[]; fs: number }> {
  const b = await new OfflineAudioContext(1, 1, 48000).decodeAudioData(await f.arrayBuffer());
  return { channels: Array.from({ length: b.numberOfChannels }, (_, i) => b.getChannelData(i)), fs: b.sampleRate };
}
