import { expect, it } from 'vitest';
import { decodeObs, encodeObs, type Obs } from '../src/namiary';
import { headingFromAngles } from '../src/kompas';
import { pickHits, type Species } from '../src/ml/ptaki';

const obs: Obs = { id: '0123456789ab', species: 6591, lat: 52.123456, lon: 21.654321, posSigma: 4, bearing: 123, sigma: 9, t: 1750000000000, source: 'stereo', who: 'Wujek Żółw' };

it('namiar przechodzi przez link bez zmian', () => {
  expect(decodeObs(encodeObs(obs))).toEqual({ ...obs, remote: true });
});
it('odrzuca zepsute i podstawione linki', () => {
  expect(decodeObs('%%%')).toBeNull();
  expect(decodeObs(encodeObs({ ...obs, id: '<img src=x>' }))).toBeNull();
  expect(decodeObs(encodeObs({ ...obs, lat: 200 }))).toBeNull();
  expect(decodeObs(encodeObs({ ...obs, bearing: NaN }))).toBeNull();
});
it('kompas działa, gdy telefon leży, i gdy stoi', () => {
  for (const beta of [0, 40, 89]) {
    expect(headingFromAngles(0, beta, 0) % 360).toBeCloseTo(0, 5);
    expect(headingFromAngles(270, beta, 0)).toBeCloseTo(90, 5);
  }
});
it('gatunek nietypowy dla miejsca musi być bardzo wyraźny', () => {
  const list: Species[] = [0, 1, 2].map((id) => ({ id, name: `p${id}`, latin: '', ebird: '', bias: 0 }));
  const hits = pickHits(new Float32Array([0.6, 0.6, 0.95]), list, new Float32Array([0.5, 0.001, 0.001]));
  expect(hits.map((h) => h.id)).toEqual([2, 0]);
  expect(hits[0].rare).toBe(true);
});
