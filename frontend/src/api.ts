let csrf: {token: string; header: string} | undefined;
export const runtimeConfig = {sampleOnly: false, ephemeral: false};
export async function api<T>(path: string, options: RequestInit = {}): Promise<T> {
  if (import.meta.env.VITE_DEMO_MODE === 'true') return (await import('./demo-api')).demoApi<T>(path, options);
  const method = options.method ?? 'GET';
  const headers = new Headers(options.headers);
  if (!['GET', 'HEAD'].includes(method)) {
    {
      const response = await fetch('/api/csrf', {credentials: 'same-origin'});
      if (!response.ok) throw new Error('Unable to verify this browser session');
      csrf = await response.json();
    }
    headers.set(csrf!.header, csrf!.token);
  }
  if (options.body && !(options.body instanceof FormData)) headers.set('Content-Type', 'application/json');
  const response = await fetch('/api' + path, {...options, headers, credentials: 'same-origin'});
  if (!response.ok) {
    if (response.status === 403) csrf = undefined;
    const error = await response.json().catch(() => ({message: 'The server could not complete this request'}));
    throw new Error(error.message ?? 'Request failed');
  }
  const text = await response.text();
  return (text ? JSON.parse(text) : undefined) as T;
}
export const money = (value: number | null | undefined) => value == null ? 'Unavailable' : new Intl.NumberFormat('en-IN', {style:'currency',currency:'INR',maximumFractionDigits:0}).format(value);
export const percent = (value: number | null | undefined) => value == null ? '—' : new Intl.NumberFormat('en-IN',{style:'percent',maximumFractionDigits:2}).format(value);
export const date = (value: string) => new Date(value.slice(0,10) + 'T00:00:00').toLocaleDateString('en-IN',{day:'numeric',month:'short',year:'numeric'});
