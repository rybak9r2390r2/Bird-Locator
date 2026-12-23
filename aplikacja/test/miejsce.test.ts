import { describe, expect, it } from 'vitest';
import { locate, toGeo, type Bearing } from '../src/miejsce';
import { norm360, RAD } from '../src/dsp/kat';

const o = { lat: 52.2, lon: 21 };
const from = (x: number, y: number, tx: number, ty: number, off = 0, sigma = 7): Bearing => ({
  ...toGeo(o, x, y), posSigma: 3, sigma, bearing: norm360(Math.atan2(tx - x, ty - y) / RAD + off),
});

describe('przecięcie kierunków', () => {
  it('dwa namiary', () => {
    const r = locate([from(0, 0, 20, 40), from(30, 0, 20, 40)]);
    expect(r.ok).toBe(true);
    if (!r.ok) return;
    expect(r.fix.x).toBeCloseTo(20, 0);
    expect(r.fix.y).toBeCloseTo(40, 0);
    expect(r.fix.major).toBeGreaterThan(r.fix.minor);
    expect(r.fix.major).toBeGreaterThan(4);
    expect(r.fix.axis < 45 || r.fix.axis > 135).toBe(true);
  });
  it('trzeci wyłapuje pomyłkę', () => {
    const r = locate([from(0, 0, 20, 40), from(40, 0, 20, 40), from(20, 80, 20, 40), from(-20, 40, 20, 40, 80)]);
    expect(r.ok && r.fix.outliers).toEqual([3]);
    if (r.ok) expect(Math.hypot(r.fix.x - 20, r.fix.y - 40)).toBeLessThan(2);
  });
  it('odmawia, gdy linie są prawie równoległe lub się rozchodzą', () => {
    expect(locate([from(0, 0, 0, 50)])).toMatchObject({ reason: 'za-malo' });
    expect(locate([from(0, 0, 0, 500), from(5, 0, 0, 500)])).toMatchObject({ reason: 'rownolegle' });
    expect(locate([from(0, 0, -40, 40), from(30, 0, 70, 40)])).toMatchObject({ reason: 'rozbiezne' });
  });
});
