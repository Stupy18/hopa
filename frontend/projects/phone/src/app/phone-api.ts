const KEY = 'hopa-invite';
const PHONE_KEY = 'hopa-phone';

/** The two requests a guest may make, with the token from the QR code. */
export class PhoneApi {
  private readonly token: string | null;
  private readonly phone: string;

  constructor() {
    const fromLink = location.hash.slice(1);
    if (fromLink) {
      sessionStorage.setItem(KEY, fromLink);
      history.replaceState(null, '', location.pathname); // not visible in screenshots
    }
    this.token = sessionStorage.getItem(KEY);
    this.phone = sessionStorage.getItem(PHONE_KEY) ?? crypto.randomUUID();
    sessionStorage.setItem(PHONE_KEY, this.phone);
  }

  get invited(): boolean {
    return this.token !== null;
  }

  ride(): Promise<{ name: string; street: string }> {
    return this.post('rides', {});
  }

  shake(severity: number): Promise<{ street: string }> {
    return this.post('shakes', { severity });
  }

  private async post<T>(path: string, body: object): Promise<T> {
    const response = await fetch(`/api/v1/phone/${path}`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${this.token}` },
      body: JSON.stringify({ phone: this.phone, ...body }),
    });
    if (response.ok) return (await response.json()) as T;
    if (response.status === 401) throw new Error('This invitation has expired. Scan the QR code again.');
    const problem = (await response.json().catch(() => ({}))) as { detail?: string };
    throw new Error(problem.detail ?? 'Hopa is not reachable right now.');
  }
}
