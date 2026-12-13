import {useState} from 'react'
import {useQuery} from '@tanstack/react-query'
import ReservationPanel, {type Hold} from './ReservationPanel'
import './cinema360.css'
import {useInventoryUpdates} from './useInventoryUpdates'
import {MapPin, Ticket} from 'lucide-react'
import EventWaitlists from './EventWaitlists'

type Session={id:number;startsAt:string;endsAt:string;opensAt:string;closesAt:string;cancelled:boolean}
type Programme={organizer:string;rules:string;minimumAge:number;sessions:Session[]}
type Tier={id:number;label:string;price:number;effectivePrice:number;earlyUntil:string|null;remaining:number;status:string}
async function load<T>(path:string,signal:AbortSignal):Promise<T>{
  const response=await fetch('/api/v1/events/'+path,{signal})
  if(!response.ok)throw new Error('Event unavailable')
  return response.json()
}
const states:Record<string,string>={ON_SALE:'On sale',SOLD_OUT:'Sold out',CANCELLED:'Cancelled',CLOSED:'Sales closed',UPCOMING:'Sales open later'}
const money=(price:number)=>price===0?'Free':'₹'+price.toLocaleString('en-IN')
function TicketTiers({session}:{session:number}){
  const live=useInventoryUpdates('event',session)
  const [hold,setHold]=useState<Hold|null>(null)
  const [selected,setSelected]=useState<number|null>(null)
  const [quantity,setQuantity]=useState(1)
  const data=useQuery({queryKey:['event-tiers',session],queryFn:({signal})=>load<Tier[]>('sessions/'+session+'/tiers',signal),refetchInterval:10000})
  if(data.isPending)return <p role="status">Loading tickets…</p>
  if(data.isError)return <p role="alert">Tickets could not load. <button onClick={()=>data.refetch()}>Retry</button></p>
  const tier=data.data.find(t=>t.id===selected&&t.status==='ON_SALE')
  const count=tier?Math.min(quantity,tier.remaining):0
  return <div className="event-tiers"><p className="cinema-price-hint">{live?'● Live ticket availability':'Availability refreshes every 10 seconds'}</p><h3><Ticket size={18}/> Ticket options</h3>
    {data.data.map(t=><button type="button" className="event-tier" key={t.id} aria-pressed={t.id===tier?.id} disabled={!!hold||t.status!=='ON_SALE'}
      onClick={()=>{setSelected(t.id);setQuantity(1)}}><span><strong>{t.label}</strong><small>{t.status==='ON_SALE'?t.remaining+' available':states[t.status]}</small></span>
      <span>{t.effectivePrice<t.price&&<small>Early bird · <s>{money(t.price)}</s></small>}{money(t.effectivePrice)}</span></button>)}
    {tier&&<div className="event-summary"><div><label htmlFor="ticket-quantity">Tickets</label><select id="ticket-quantity" disabled={!!hold} value={count} onChange={e=>setQuantity(Number(e.target.value))}>
      {Array.from({length:Math.min(10,tier.remaining)},(_,i)=><option key={i+1}>{i+1}</option>)}</select></div>
      <div role="status"><span>Estimated total</span><strong>{money(tier.effectivePrice*count)}</strong></div></div>}
    <ReservationPanel scope={'event-'+session} selection={{tierId:selected||undefined,seatIds:[],quantity:count||1}} enabled={!!tier&&count>0} total={tier?tier.effectivePrice*count:0} onHold={setHold}/>
    <EventWaitlists session={session} tiers={data.data}/>
  </div>
}
export default function EventProgramme({listing,startsAt,zone,venue}:{listing:number;startsAt:string;zone:string;venue:string}){
  const [id,setId]=useState<number|null>(null)
  const result=useQuery({queryKey:['event-programme',listing],queryFn:({signal})=>load<Programme>('listings/'+listing,signal)})
  if(result.isPending)return <p role="status">Loading event dates…</p>
  if(result.isError)return <p role="alert">Event dates could not load. <button onClick={()=>result.refetch()}>Retry</button></p>
  const data=result.data
  const date=(s:string)=>new Intl.DateTimeFormat('en-IN',{dateStyle:'medium',timeStyle:'short',timeZone:zone}).format(new Date(s))
  const active=data.sessions.find(s=>s.id===id)||data.sessions.find(s=>s.startsAt===startsAt)||data.sessions[0]
  return <div className="event-programme"><p className="dx-detail-line"><MapPin size={16}/>{venue}</p><p>Hosted by {data.organizer}</p>
    {active?<><label>Event date<select value={active.id} onChange={e=>setId(Number(e.target.value))}>{data.sessions.map(s=><option key={s.id} value={s.id}>{date(s.startsAt)}{s.cancelled?' · Cancelled':''}</option>)}</select></label>
      <TicketTiers key={active.id} session={active.id}/><details><summary>Timing and entry rules</summary><p>Ends {date(active.endsAt)}. Ticket sales run from {date(active.opensAt)} to {date(active.closesAt)}.</p><p>{data.minimumAge?('Ages '+data.minimumAge+'+. '):'All ages. '}{data.rules}</p></details></>:<p>No upcoming sessions.</p>}
  </div>
}
