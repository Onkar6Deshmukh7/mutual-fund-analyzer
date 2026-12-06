import fs from 'node:fs';
const origin=process.env.APP_URL??'http://127.0.0.1:8080';
let cookies=new Map();let csrf;
async function request(path,options={}) {
  if(options.method && options.method!=='GET')csrf=await request('/csrf');
  const headers=new Headers(options.headers);
  headers.set('Cookie',[...cookies].map(([k,v])=>`${k}=${v}`).join('; '));
  if(options.body)headers.set('Content-Type','application/json');
  if(csrf&&options.method&&options.method!=='GET')headers.set(csrf.header,csrf.token);
  const response=await fetch(origin+'/api'+path,{...options,headers});
  for(const cookie of response.headers.getSetCookie()) {const part=cookie.split(';')[0],separator=part.indexOf('=');cookies.set(part.slice(0,separator),part.slice(separator+1));}
  if(!response.ok)throw new Error(`Export failed: ${response.status} ${await response.text()}`);
  const text=await response.text();return text?JSON.parse(text):null;
}
csrf=await request('/csrf');
await request('/auth/register',{method:'POST',body:JSON.stringify({email:`sample-export-${Date.now()}@example.test`,password:crypto.randomUUID()})});
try {
  await request('/demo',{method:'POST'});
  const snapshot=await request('/portfolio'),imports=await request('/imports'),reports={},comparisons={},reportVariants={};
  for(const year of snapshot.years)reports[year]=await request('/reports/'+year);
  for(const h of snapshot.holdings.filter(h=>h.plan==='REGULAR'&&h.option==='GROWTH'))comparisons[h.scheme]=await request('/schemes/'+h.scheme+'/comparison');
  for(const asset of ['EQUITY_STT','SPECIFIED_DEBT','OTHER_UNLISTED']) {
    for(const h of snapshot.holdings)await request('/schemes/'+h.scheme+'/classification',{method:'PUT',body:JSON.stringify({asset})});
    reportVariants[asset]={};for(const year of snapshot.years)reportVariants[asset][year]=await request('/reports/'+year);
  }
  fs.writeFileSync(new URL('../frontend/src/demo-data.json',import.meta.url),JSON.stringify({snapshot,imports,reports,comparisons,reportVariants},null,2)+'\n');
  console.log('Exported synthetic engine results for the static demo.');
} finally {await request('/account',{method:'DELETE'});}
