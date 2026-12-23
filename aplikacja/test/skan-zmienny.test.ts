import { expect, it } from 'vitest';
import { diff } from '../src/dsp/kat';
import { analyseScan } from '../src/dsp/skan';
import { simulateTurn } from '../src/symulacja';

// Ptak śpiewa raz głośniej, raz ciszej. Wynik może być niepewny, ale nie może kłamać.
for (const stereo of [true, false])
  it(`${stereo ? 'dwa mikrofony' : 'jeden mikrofon'}: błąd mieści się w podanej niepewności`, { timeout: 20000 }, () => {
    let answered = 0;
    for (let s = 0; s < 6; s++) {
      const bearing = (s * 67) % 360;
      const r = analyseScan({ ...simulateTurn({ bearing, stereo, seed: s * 7 + 1, jitterDb: 6, shadowDb: 3 }), band: { lo: 1000, hi: 4000 } });
      if (!r.ok) continue;
      answered++;
      const e = Math.abs(diff(r.bearing, bearing));
      expect(r.ambiguous ? Math.min(e, 180 - e) : e).toBeLessThan(3 * r.sigma);
    }
    expect(answered).toBeGreaterThan(3);
  });
