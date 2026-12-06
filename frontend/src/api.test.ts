import {describe,it,expect,vi,beforeEach} from 'vitest';
describe('API boundary',()=>{
  beforeEach(()=>{vi.resetModules();vi.restoreAllMocks();});
  it('uses the csrf token for state-changing requests without persisting passwords',async()=>{
    const fetch=vi.fn().mockResolvedValueOnce(new Response(JSON.stringify({token:'test-token',header:'X-XSRF-TOKEN'})))
      .mockResolvedValueOnce(new Response(JSON.stringify({email:'test@example.test'})));
    vi.stubGlobal('fetch',fetch);
    const {api}=await import('./api');await api('/auth/login',{method:'POST',body:JSON.stringify({email:'test@example.test',password:'synthetic-password'})});
    expect(fetch).toHaveBeenCalledTimes(2);
    expect(fetch.mock.calls[1][1].headers.get('X-XSRF-TOKEN')).toBe('test-token');
    expect(localStorage.length).toBe(0);
  });
  it('surfaces a server diagnostic rather than treating an upload error as success',async()=>{
    vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(new Response(JSON.stringify({message:'Statement does not reconcile'}),{status:400})));
    const {api}=await import('./api');await expect(api('/portfolio')).rejects.toThrow('Statement does not reconcile');
  });
  it('does not turn missing values into zero',async()=>{const {money,percent}=await import('./api');expect(money(null)).toBe('Unavailable');expect(percent(null)).toBe('—');expect(money(0)).toContain('0');});
});
