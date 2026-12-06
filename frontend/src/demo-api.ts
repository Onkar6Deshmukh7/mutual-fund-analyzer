import raw from './demo-data.json';
import type {Snapshot,Report,Comparison,ImportRow} from './types';
const data=raw as unknown as {snapshot:Snapshot;imports:ImportRow[];reports:Record<string,Report>;comparisons:Record<string,Comparison>;reportVariants:Record<string,Record<string,Report>>};
type State={active:boolean;imports:ImportRow[];classes:Record<string,string>};
function state():State{try{const saved=sessionStorage.getItem('folio-sample');if(saved)return JSON.parse(saved);}catch{}return{active:true,imports:data.imports,classes:{}};}
function save(value:State){sessionStorage.setItem('folio-sample',JSON.stringify(value));}
export async function demoApi<T>(path:string,options:RequestInit={}):Promise<T>{
  const url=new URL(path,'https://sample.invalid'),method=options.method??'GET',s=state();let result:unknown;
  if(url.pathname==='/auth/me')result={email:'Sample workspace'};
  else if(url.pathname==='/portfolio')result=s.active?data.snapshot:{holdings:[],value:0,cost:0,realizedGain:0,xirr:{rate:null,reason:'Load the sample portfolio'},history:[],years:[],warnings:[],demo:true};
  else if(url.pathname==='/nav/status')result={status:'SAMPLE',message:'Synthetic NAV history. Live prices are disabled in this hosted demo.'};
  else if(url.pathname==='/imports'&&method==='GET')result=s.imports;
  else if(url.pathname==='/demo'||url.pathname==='/demo/import'){
    const added=s.active?0:22,duplicates=s.active?22:0;s.active=true;
    const row={...data.imports[0],id:crypto.randomUUID(),uploaded_at:new Date().toISOString(),added_count:added,duplicate_count:duplicates};
    s.imports=[row,...s.imports];save(s);result={id:row.id,added,duplicates,total:22};
  }else if(url.pathname.startsWith('/reports/')){
    const year=url.pathname.split('/')[2],base=data.reports[year];
    result=base?{...base,rows:base.rows.map((r,i)=>{const asset=s.classes[r.scheme];return asset&&asset!=='UNKNOWN'?data.reportVariants[asset]?.[year]?.rows[i]??r:r;})}:{year:Number(year),gain:0,rows:[],notice:'Synthetic example. Not tax advice.',source:'https://www.incometaxindia.gov.in/w/capital-gain'};
  }else if(url.pathname.endsWith('/classification')){const scheme=decodeURIComponent(url.pathname.split('/')[2]);s.classes[scheme]=JSON.parse(String(options.body)).asset;save(s);}
  else if(url.pathname.endsWith('/comparison')){
    const scheme=decodeURIComponent(url.pathname.split('/')[2]),base=data.comparisons[scheme];
    if(!base)throw new Error('No sample comparison for this fund');
    const years=Number(url.searchParams.get('years')??10),gap=base.method==='MEASURED'?base.annualGap:Number(url.searchParams.get('gap')??.01);
    const value=data.snapshot.holdings.find(h=>h.scheme===scheme)?.value??0;
    result={...base,years,annualGap:gap,projectedDifference:value*(Math.pow(1+gap,years)-1)};
  }else if(url.pathname==='/account'||url.pathname==='/auth/logout'){save({active:false,imports:[],classes:{}});}
  else throw new Error('This hosted demo accepts sample data only. Use the local app for PDF imports.');
  return structuredClone(result) as T;
}
export function downloadDemoReport(report:Report){
  const cell=(v:unknown)=>'"'+String(v??'').replaceAll('"','""')+'"';
  const rows=[['Fund','Bought','Sold','Units','Proceeds','Cost','Gain','Term','Indicative rate','Notice'],...report.rows.map(r=>[r.name,r.boughtOn,r.soldOn,r.units,r.proceeds,r.cost,r.gain,r.tax.term,r.tax.indicativeRate,'Synthetic sample. Not tax advice.'])];
  const blob=new Blob([rows.map(r=>r.map(cell).join(',')).join('\r\n')],{type:'text/csv;charset=utf-8'}),url=URL.createObjectURL(blob),link=document.createElement('a');
  link.href=url;link.download=`sample-capital-gains-${report.year}.csv`;link.click();setTimeout(()=>URL.revokeObjectURL(url),1000);
}
