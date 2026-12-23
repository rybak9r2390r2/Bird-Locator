import * as ort from 'onnxruntime-web/wasm';
import { resample } from '../dsp/resample';

const FS = 32000;
const LEN = FS * 3;
let audio: ort.InferenceSession | null = null;
let geo: ort.InferenceSession | null = null;

export type Req =
  | { id: number; type: 'start'; audio: ArrayBuffer; geo: ArrayBuffer }
  | { id: number; type: 'glos'; samples: Float32Array; fs: number }
  | { id: number; type: 'miejsce'; lat: number; lon: number; week: number };

async function run(m: Req): Promise<unknown> {
  if (m.type === 'start') {
    ort.env.wasm.numThreads = 1;
    audio = await ort.InferenceSession.create(m.audio);
    geo = await ort.InferenceSession.create(m.geo);
    return true;
  }
  if (m.type === 'glos') {
    const x = new Float32Array(LEN);
    x.set(resample(m.samples, m.fs, FS).subarray(0, LEN));
    const out = await audio!.run({ input: new ort.Tensor('float32', x, [1, LEN]) }, ['predictions']);
    return (out.predictions.data as Float32Array).slice();
  }
  const out = await geo!.run({ input: new ort.Tensor('float32', new Float32Array([m.lat, m.lon, m.week]), [1, 3]) });
  return (out.probabilities.data as Float32Array).slice();
}

// Po kolei: jedna sesja nie obsługuje równoległych obliczeń.
let chain: Promise<void> = Promise.resolve();
self.onmessage = (e: MessageEvent<Req>) => {
  chain = chain.then(async () => {
    try { postMessage({ id: e.data.id, ok: await run(e.data) }); }
    catch (err) { postMessage({ id: e.data.id, error: String(err) }); }
  });
};
