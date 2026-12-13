import {useState} from 'react'
import {useQuery,useQueryClient} from '@tanstack/react-query'
import {api} from './accountClient'
import './waitlists.css'

type Entry={id:string;tier_id:number;quantity:number;status:'WAITING'|'NOTIFIED'|'CLOSED'|'LEFT';title:string;label:string;starts_at:string;remaining:number;sale_status:string}
type Tier={id:number;label:string;status:string}
const labels={WAITING:'Waiting for availability',NOTIFIED:'Availability alert sent',CLOSED:'Alert closed',LEFT:'Alert stopped'}
async function entries(session?:number):Promise<Entry[]>{return (await api('/me/event-waitlist'+(session?'?sessionId='+session:''))).json()}

export default function EventWaitlists({session,tiers}:{session:number;tiers:Tier[]}){
 const client=useQueryClient(),[busy,setBusy]=useState(false),[message,setMessage]=useState(''),[quantities,setQuantities]=useState<Record<number,number>>({})
 const result=useQuery({queryKey:['event-waitlist',session],queryFn:()=>entries(session),retry:false,refetchInterval:10000})
 async function change(path:string,method:string,body?:unknown){setBusy(true);setMessage('');try{await api(path,method,body);await client.invalidateQueries({queryKey:['event-waitlist']})}catch(e){setMessage((e as Error).message)}finally{setBusy(false)}}
 const visible=tiers.filter(t=>t.status==='SOLD_OUT'||result.data?.some(w=>w.tier_id===t.id&&['WAITING','NOTIFIED'].includes(w.status)))
 if(!visible.length)return null
 return <section className="event-waitlist" aria-label="Ticket availability alerts"><h3>Get a ticket availability alert</h3><p>We’ll notify you in My bookings if tickets become available. An alert does not reserve tickets or give booking priority.</p>
  {visible.map(t=>{const entry=result.data?.find(w=>w.tier_id===t.id&&['WAITING','NOTIFIED'].includes(w.status));return <div key={t.id} className="waitlist-option"><strong>{t.label}</strong>{entry?<><p role="status">{labels[entry.status]} · {entry.quantity} {entry.quantity===1?'ticket':'tickets'}{entry.status==='NOTIFIED'&&'. Check current availability above.'}</p><button disabled={busy} onClick={()=>void change('/me/event-waitlist/'+entry.id,'DELETE')}>Stop alert</button></>:<><label htmlFor={'waitlist-quantity-'+t.id}>Tickets needed<select id={'waitlist-quantity-'+t.id} disabled={busy} value={quantities[t.id]||1} onChange={e=>setQuantities(q=>({...q,[t.id]:Number(e.target.value)}))}>{Array.from({length:10},(_,i)=><option key={i+1}>{i+1}</option>)}</select></label><button disabled={busy||result.isPending} onClick={()=>void change('/me/event-waitlist','POST',{tierId:t.id,quantity:quantities[t.id]||1})}>Notify me</button></>}</div>})}
  {(message||result.isError)&&<p role="status">{message||'Sign in to view or manage your availability alerts.'} <a href="/account">Open account</a></p>}
 </section>
}

export function EventWaitlistSummary(){
 const client=useQueryClient(),[busy,setBusy]=useState(false),[message,setMessage]=useState('')
 const result=useQuery({queryKey:['event-waitlist','all'],queryFn:()=>entries(),retry:false,refetchInterval:10000})
 async function leave(id:string){setBusy(true);setMessage('');try{await api('/me/event-waitlist/'+id,'DELETE');await client.invalidateQueries({queryKey:['event-waitlist']})}catch(e){setMessage((e as Error).message)}finally{setBusy(false)}}
 return <section className="event-waitlist" aria-label="My ticket availability alerts"><h2>Ticket availability alerts</h2><p>Alerts are informational. Reserve available tickets from the event page to get a hold.</p>{result.isPending?<p>Loading alerts…</p>:result.isError?<p role="alert">Could not load your alerts. <button onClick={()=>void result.refetch()}>Retry</button></p>:!result.data?.length?<p>No alerts yet. Join from a sold-out event ticket option.</p>:result.data.map(w=><article key={w.id}><strong>{w.title}</strong><p>{w.label} · {w.quantity} {w.quantity===1?'ticket':'tickets'} · {labels[w.status]}</p><small>{new Date(w.starts_at).toLocaleString('en-IN',{timeZone:'Asia/Kolkata'})} IST</small>{['WAITING','NOTIFIED'].includes(w.status)&&<button disabled={busy} onClick={()=>void leave(w.id)}>Stop alert</button>}</article>)}{message&&<p role="alert">{message}</p>}<a href="/">Browse events</a></section>
}
