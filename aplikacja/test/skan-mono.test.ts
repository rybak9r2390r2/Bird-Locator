import { describe, expect, it } from 'vitest';
import { diff } from '../src/dsp/kat';
import { analyseScan, isRealStereo } from '../src/dsp/skan';
import { simulateTurn } from '../src/symulacja';

const band = { lo: 1000, hi: 4000 };
const err = (a: number, b: number) => Math.abs(diff(a, b));

describe('jeden mikrofon i odmowa', () => {
  for (const bearing of [40, 170, 280])
    it(`jeden mikrofon: ptak na ${bearing}°`, () => {
      const r = analyseScan({ ...simulateTurn({ bearing, stereo: false, seed: bearing }), band });
      expect(r).toMatchObject({ ok: true, method: 'glosnosc' });
      expect(err(r.bearing, bearing)).toBeLessThan(15);
      expect(r.sigma).toBeGreaterThanOrEqual(15);
    });
  it('sam szum nie daje kierunku', () => {
    for (let seed = 0; seed < 5; seed++) {
      const s = simulateTurn({ bearing: 0, stereo: true, seed });
      const n = simulateTurn({ bearing: 0, stereo: true, seed: seed + 50 });
      // Szum = różnica dwóch symulacji z tym samym śpiewem.
      const channels = s.channels.map((c, k) => c.map((v, i) => v - n.channels[k][i]));
      expect(analyseScan({ ...s, channels, band }).ok).toBe(false);
    }
  });
  it('jeden mikrofon bez zasłaniania nie zmyśla kierunku', () => {
    expect(analyseScan({ ...simulateTurn({ bearing: 90, stereo: false, shadowDb: 0 }), band }).ok).toBe(false);
  });
  it('rozpoznaje fałszywe stereo', () => {
    const { channels } = simulateTurn({ bearing: 0, stereo: true, seconds: 2 });
    expect(isRealStereo(channels)).toBe(true);
    expect(isRealStereo([channels[0], channels[0]])).toBe(false);
  });
});
