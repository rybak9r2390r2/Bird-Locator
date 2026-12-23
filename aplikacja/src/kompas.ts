import geomagnetism from 'geomagnetism';
import { norm360, RAD } from './dsp/kat';
import type { HeadingSample } from './dsp/skan';
import { now } from './dzwiek';

/**
 * Kierunek, w który patrzy użytkownik trzymający telefon przed sobą.
 * Suma osi „góra telefonu” i „od ekranu” działa od położenia płaskiego do pionowego.
 */
export function headingFromAngles(alpha: number, beta: number, gamma: number): number {
  const sa = Math.sin(alpha * RAD), ca = Math.cos(alpha * RAD);
  const sb = Math.sin(beta * RAD), cb = Math.cos(beta * RAD);
  const sg = Math.sin(gamma * RAD), cg = Math.cos(gamma * RAD);
  const x = -cb * sa - (ca * sg + cg * sa * sb);
  const y = ca * cb - (sa * sg - ca * cg * sb);
  return norm360(Math.atan2(x, y) / RAD);
}

type IosEvent = DeviceOrientationEvent & { webkitCompassHeading?: number; webkitCompassAccuracy?: number };

export class Compass {
  heading: number | null = null;
  /** Poprawka z północy magnetycznej na geograficzną. */
  declination = 0;
  private log: HeadingSample[] | null = null;
  private on = false;
  private handler = (e: Event) => {
    const o = e as IosEvent;
    let h: number;
    if (typeof o.webkitCompassHeading === 'number') {
      if ((o.webkitCompassAccuracy ?? 0) < 0) return;
      h = o.webkitCompassHeading;
    } else {
      if (e.type === 'deviceorientation' && !o.absolute) return;
      if (o.alpha === null || o.beta === null || o.gamma === null) return;
      h = headingFromAngles(o.alpha, o.beta, o.gamma);
    }
    this.heading = norm360(h + this.declination);
    this.log?.push({ t: now(), heading: this.heading });
  };
  /** Wywołaj bezpośrednio po dotknięciu ekranu: iPhone pyta wtedy o zgodę. */
  async start(): Promise<boolean> {
    if (this.on) return true;
    const D = globalThis.DeviceOrientationEvent as unknown as { requestPermission?: () => Promise<string> } | undefined;
    if (!D) return false;
    // O zgodę pyta iPhone, a od niedawna także Chrome na Androidzie.
    if (D.requestPermission) {
      try { if ((await D.requestPermission()) !== 'granted') return false; } catch { return false; }
    }
    addEventListener('ondeviceorientationabsolute' in window ? 'deviceorientationabsolute' : 'deviceorientation', this.handler);
    this.on = true;
    return true;
  }
  setPlace(lat: number, lon: number) {
    try { this.declination = geomagnetism.model(new Date(), { allowOutOfBoundsModel: true }).point([lat, lon]).decl; }
    catch { this.declination = 0; }
  }
  startLog() { this.log = []; }
  endLog(): HeadingSample[] { const l = this.log ?? []; this.log = null; return l; }
}

export interface Place { lat: number; lon: number; acc: number; t: number }
export class Gps {
  last: Place | null = null;
  error: string | null = null;
  private id: number | null = null;
  private log: Place[] | null = null;
  onFirst: ((p: Place) => void) | null = null;
  start() {
    if (this.id !== null || !navigator.geolocation) return;
    this.id = navigator.geolocation.watchPosition((p) => {
      const first = !this.last;
      this.error = null;
      this.last = { lat: p.coords.latitude, lon: p.coords.longitude, acc: p.coords.accuracy, t: Date.now() };
      this.log?.push(this.last);
      if (first) this.onFirst?.(this.last);
    }, (e) => { this.error = e.code === 1 ? 'Brak zgody na lokalizację.' : 'Nie widzę jeszcze GPS.'; }, { enableHighAccuracy: true, maximumAge: 2000 });
  }
  startLog() { this.log = this.last && Date.now() - this.last.t < 5000 ? [this.last] : []; }
  /** Średnia ważona dokładnością. Błędy GPS są ze sobą powiązane, więc zostawiamy ostrożny margines. */
  endLog(): Place | null {
    const l = this.log ?? [];
    this.log = null;
    if (!l.length) return this.last && Date.now() - this.last.t < 30000 ? this.last : null;
    let w = 0, a = 0, b = 0;
    for (const p of l) { const k = 1 / Math.max(p.acc, 1) ** 2; w += k; a += k * p.lat; b += k * p.lon; }
    return { lat: a / w, lon: b / w, acc: Math.min(...l.map((p) => p.acc)), t: Date.now() };
  }
}
