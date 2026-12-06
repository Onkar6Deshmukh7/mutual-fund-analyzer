export interface ReturnValue {rate:number|null;reason:string}
export interface Holding {scheme:string;name:string;plan:string;option:string;units:number;cost:number;value:number|null;nav:number|null;navDate:string|null;stale:boolean;xirr:ReturnValue}
export interface Snapshot {holdings:Holding[];value:number|null;cost:number;realizedGain:number;xirr:ReturnValue;history:{date:string;value:number;netInvested:number}[];years:number[];warnings:string[];demo:boolean}
export interface ImportResult {id:string;added:number;duplicates:number;total:number}
export interface ImportRow {id:string;uploaded_at:string;source:string;period_start:string;period_end:string;transaction_count:number;added_count:number;duplicate_count:number}
export interface ReportRow {folio:string;scheme:string;name:string;boughtOn:string;soldOn:string;units:number;proceeds:number;cost:number;gain:number;asset:string;tax:{term:string;indicativeRate:number|null;review:string}}
export interface Report {year:number;gain:number;rows:ReportRow[];notice:string;source:string}
export interface Comparison {method:string;annualGap:number;years:number;projectedDifference:number;twin:string;historyDays:number;explanation:string;valueAvailable:boolean}
