import { describe, expect, it } from 'vitest';
import { diff } from '../src/dsp/kat';
import { analyseScan } from '../src/dsp/skan';
import { simulateTurn } from '../src/symulacja';

const band = { lo: 1000, hi: 4000 };
const err = (a: number, b: number) => Math.abs(diff(a, b));

describe('obrót z telefonem', () => {
  for (const bearing of [5, 80, 200, 310])
    it(`dwa mikrofony: ptak na ${bearing}°`, () => {
      const r = analyseScan({ ...simulateTurn({ bearing, stereo: true, seed: bearing }), band });
      expect(r).toMatchObject({ ok: true, method: 'stereo', ambiguous: false });
      expect(err(r.bearing, bearing)).toBeLessThan(6);
    });
  it('odwrócona kolejność mikrofonów nie obraca wyniku o 180°', () => {
    const r = analyseScan({ ...simulateTurn({ bearing: 120, stereo: true, swap: true }), band });
    expect(err(r.bearing, 120)).toBeLessThan(6);
    expect(r.usedSign).toBe(-1);
  });
  it('bez zasłaniania przez ciało przyznaje, że nie zna strony', () => {
    const sim = simulateTurn({ bearing: 120, stereo: true, shadowDb: 0 });
    expect(analyseScan({ ...sim, band }).ambiguous).toBe(true);
    const known = analyseScan({ ...sim, band, micSign: 1 });
    expect(known.ambiguous).toBe(false);
    expect(err(known.bearing, 120)).toBeLessThan(6);
  });
});
