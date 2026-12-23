import { describe, expect, it } from 'vitest';
import { diff } from '../src/dsp/kat';
import { songBand } from '../src/dsp/pasmo';
import { resample } from '../src/dsp/resample';
import { DEFAULT_ARRAY, formatArray, locateArray, parseArray } from '../src/dsp/uklad';
import { simulateArray, simulateTurn } from '../src/symulacja';

const band = { lo: 1000, hi: 4000 };
const err = (a: number, b: number) => Math.abs(diff(a, b));

describe('układ 4 mikrofonów', () => {
  for (const [az, el] of [[0, 0], [75, 30], [200, 60], [330, 15]])
    it(`azymut ${az}°, wysokość ${el}°`, () => {
      const r = locateArray(simulateArray(DEFAULT_ARRAY, az, el), 48000, DEFAULT_ARRAY, band);
      expect(r.ok).toBe(true);
      expect(err(r.azimuth, az)).toBeLessThan(3);
      expect(Math.abs(r.elevation - el)).toBeLessThan(3);
    });
  it('czyta wymiary w milimetrach', () => {
    expect(parseArray(formatArray(DEFAULT_ARRAY))).toHaveLength(4);
    expect(parseArray('1 2\n3 4')).toBeNull();
  });
});

it('znajduje pasmo śpiewu', () => {
  const { channels, fs } = simulateTurn({ bearing: 0, stereo: false, seconds: 3 });
  const b = songBand(channels[0], fs);
  expect(b.lo).toBeLessThan(1600);
  expect(b.lo).toBeGreaterThan(400);
  expect(b.hi).toBeGreaterThan(2400);
  expect(b.hi).toBeLessThan(5000);
});

it('zmienia próbkowanie bez aliasów', () => {
  const tone = (f: number) => Float32Array.from({ length: 48000 }, (_, i) => Math.sin((2 * Math.PI * f * i) / 48000));
  const rms = (x: Float32Array) => Math.sqrt(x.slice(500, -500).reduce((s, v) => s + v * v, 0) / (x.length - 1000));
  expect(rms(resample(tone(5000), 48000, 32000))).toBeCloseTo(Math.SQRT1_2, 2);
  expect(rms(resample(tone(19000), 48000, 32000))).toBeLessThan(0.02);
});
