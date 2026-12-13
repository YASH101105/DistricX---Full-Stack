import {useEffect,useState} from 'react'
import {api,restore} from './accountClient'
import './operations.css'
import './reports.css'
type Money={bookings:number;confirmed:number;cancelled:number;subtotal:number;discounts:number;giftCredit:number;paid:number;refunded:number;giftRestored:number;retained:number}
type Report={mode:string;currency:string;from:string;to:string;basis:string;totals:Money;daily:{label:string;totals:Money}[];venues:{label:string;totals:Money}[]}
type Health={database:string;checkedAt:string;migrations:number;activeHolds:number;pendingNotifications:number;exhaustedNotifications:number;oldestPendingSeconds:number|null}
type Delivery={id:number;attempts:number;state:string;lastError:string|null;createdAt:string;deliveredAt:string|null}
const money=(value:number)=>'₹'+Number(value).toLocaleString('en-IN',{minimumFractionDigits:2,maximumFractionDigits:2})
function downloadReport(report:Report) {
 const columns:(keyof Money)[]=['bookings','confirmed','cancelled','subtotal','discounts','giftCredit','paid','refunded','giftRestored','retained']
 const rows=[['DEMO INR','From IST','To IST','Group',...columns]]
 function append(group:string,label:string,totals:Money) {
  // A venue name can contain punctuation or start with a spreadsheet formula.
  const safe=/^[\s]*[=+@-]/.test(label)?"'"+label:label
  rows.push([group,report.from,report.to,safe,...columns.map(k=>String(totals[k]))])
 }
 append('Total','All assigned venues',report.totals)
 for(const row of report.daily)append('Day',row.label,row.totals)
 for(const row of report.venues)append('Venue',row.label,row.totals)
 const csv=rows.map(row=>row.map(cell=>'"'+cell.replaceAll('"','""')+'"').join(',')).join('\r\n')
 const url=URL.createObjectURL(new Blob(['\uFEFF',csv],{type:'text/csv;charset=utf-8'}))
 const link=document.createElement('a')
 link.href=url
 link.download='DistrictX-DEMO-'+report.from+'-'+report.to+'.csv'
 link.click()
 setTimeout(()=>URL.revokeObjectURL(url),10000)
}
export default function Reports(){
 const [revision,setRevision]=useState(0)
 const [role,setRole]=useState(''),[report,setReport]=useState<Report|null>(null),[health,setHealth]=useState<Health|null>(null),[deliveries,setDeliveries]=useState<Delivery[]>([]),[message,setMessage]=useState(''),[busy,setBusy]=useState(false),[range,setRange]=useState('')
 const admin=role==='ADMIN'||role==='SUPER_ADMIN'
 const manager=['CINEMA_MANAGER','EVENT_ORGANIZER','RESTAURANT_MANAGER','SPORTS_VENUE_MANAGER'].includes(role)
 useEffect(()=>{restore().then(async ok=>{if(!ok)throw Error('Sign in to view reports.');setRole((await(await api('/me')).json()).role)}).catch(e=>setMessage(e.message))},[])
 useEffect(()=>{if(!admin&&!manager)return;let active=true;setBusy(true);setMessage('');setReport(null);setHealth(null);setDeliveries([]);const work=[api((admin?'/admin':'/business')+'/reports'+range).then(r=>r.json()),...(admin?[api('/admin/health').then(r=>r.json()),api('/admin/outbox').then(r=>r.json())]:[])];Promise.all(work).then(([r,h,d])=>{if(active){setReport(r);setHealth(h||null);setDeliveries(d||[])}}).catch(e=>{if(active)setMessage(e.message)}).finally(()=>{if(active)setBusy(false)});return()=>{active=false}},[role,range,admin,manager,revision])
 async function retry(id:number){setBusy(true);setMessage('');try{await api('/admin/outbox/'+id+'/retry','POST',{});setDeliveries(await(await api('/admin/outbox')).json());setHealth(await(await api('/admin/health')).json());setMessage('Queued for another local delivery attempt.')}catch(e){setMessage((e as Error).message)}finally{setBusy(false)}}
 return <><header className="dx-secondary-head"><a className="dx-home-link" href="/">district<span>x</span></a><a href="/account">Account</a></header><main className="operations"><p className="eyebrow">DEMO REPORTS</p><h1>Bookings & operations</h1><p>All amounts are simulated INR. {admin?<a href="/operations">Operations workspace</a>:<a href="/business">Business workspace</a>}</p><p role="status">{busy?'Loading…':message}</p>{(admin||manager)&&<><form key={(report?.from||'')+(report?.to||'')} onSubmit={e=>{e.preventDefault();const data=new FormData(e.currentTarget);setRevision(n=>n+1);setRange('?'+new URLSearchParams({from:String(data.get('from')),to:String(data.get('to'))}).toString())}}><label>Booking date from<input name="from" type="date" required defaultValue={report?.from}/></label><label>Booking date to<input name="to" type="date" required defaultValue={report?.to}/></label><button disabled={busy}>Apply dates</button></form>{report&&<><p>{report.basis}</p><button type="button" disabled={busy} onClick={()=>downloadReport(report)}>Download demo CSV</button><div className="ops-metrics"><div><strong>{report.totals.bookings}</strong><span>Bookings · {report.totals.confirmed} confirmed / {report.totals.cancelled} cancelled</span></div><div><strong>{money(report.totals.paid)}</strong><span>Simulated payments</span></div><div><strong>{money(report.totals.refunded)}</strong><span>Simulated refunds</span></div><div><strong>{money(report.totals.retained)}</strong><span>Retained simulated payments</span></div><div><strong>{money(report.totals.discounts)}</strong><span>Coupon discounts</span></div><div><strong>{money(report.totals.giftCredit)}</strong><span>Demo gift credit used · {money(report.totals.giftRestored)} restored</span></div></div>{(['daily','venues'] as const).map(group=><section key={group}><h2>{group==='daily'?'Daily bookings':'By venue'}</h2><div className="report-table-wrap"><table className="report-table"><thead><tr><th>{group==='daily'?'Date (IST)':'Venue'}</th><th>Bookings</th><th>Paid</th><th>Refunded</th><th>Retained</th></tr></thead><tbody>{report[group].map((row,i)=><tr key={row.label+i}><th scope="row">{row.label}</th><td>{row.totals.bookings}</td><td>{money(row.totals.paid)}</td><td>{money(row.totals.refunded)}</td><td>{money(row.totals.retained)}</td></tr>)}</tbody></table>{!report[group].length&&<p>No bookings in this range.</p>}</div></section>)}</>}{health&&<section><h2>Local service health</h2><p>Database {health.database} · {health.migrations} migrations · {health.activeHolds} active holds.</p><p>{health.pendingNotifications} pending local notifications · {health.exhaustedNotifications} exhausted retries. Oldest pending: {health.oldestPendingSeconds===null?'none':health.oldestPendingSeconds+' seconds'}.</p><h3>Notification delivery</h3><p>The outbox writes private local files. It does not send external email or SMS.</p><div className="ops-list">{deliveries.map(d=><article key={d.id}><strong>Notification {d.id} · {d.state}</strong><p>{d.attempts} attempts{d.lastError?' · '+d.lastError:''}</p>{d.state!=='DELIVERED'&&d.attempts>0&&<button disabled={busy} onClick={()=>void retry(d.id)}>Retry local delivery</button>}</article>)}</div></section>}</>}{role&&!admin&&!manager&&<p>A business manager or administrator role is required.</p>}</main></>
}
