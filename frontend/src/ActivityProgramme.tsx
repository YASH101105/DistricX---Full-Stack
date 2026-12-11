import {useEffect,useState} from 'react'
import {useQuery} from '@tanstack/react-query'
import ReservationPanel,{type Hold} from './ReservationPanel'
import './activities.css'
type Slot={id:number;name:string;capacity:number;starts_at:string;ends_at:string;price:number;status:string}
type Programme={name:string;category:string;cuisine_or_sport:string;facilities:string;policy:string;opens_at:string;closes_at:string;price_for_two:number|null;time_zone:string;mode:string;menu:{id:number;name:string;dietary:string;price:number}[];dates:string[];slots:Slot[]}
export default function ActivityProgramme({listing}:{listing:number}){
 const [date,setDate]=useState(''),[slot,setSlot]=useState<number|null>(null),[guests,setGuests]=useState(2),[hold,setHold]=useState<Hold|null>(null)
 const result=useQuery({queryKey:['activity',listing,date],refetchInterval:10000,queryFn:async({signal})=>{
  const r=await fetch(`/api/v1/activities/listings/${listing}${date?'?date='+date:''}`,{signal});if(!r.ok)throw Error('Unavailable');return r.json() as Promise<Programme>
 }})
 useEffect(()=>{if(!date&&result.data?.dates.length)setDate(result.data.dates[0])},[date,result.data])
 if(result.isPending)return <p role="status">Loading tables and time slots…</p>
 if(result.isError)return <p role="alert">Availability could not load. <button onClick={()=>result.refetch()}>Retry</button></p>
 const data=result.data,dining=data.category==='DINING',selected=data.slots.find(s=>s.id===slot)
 const time=(s:string)=>new Intl.DateTimeFormat('en-IN',{hour:'numeric',minute:'2-digit',timeZone:data.time_zone}).format(new Date(s))
 return <section className="activity-programme"><span className="activity-badge">{data.mode} · {dining?'TABLE RESERVATION':'COURT BOOKING'}</span><h3>{data.name}</h3><p>{data.cuisine_or_sport}</p><p>Open {data.opens_at.slice(0,5)}–{data.closes_at.slice(0,5)} IST · {data.facilities}</p>
 {dining&&<details><summary>Menu & average spend</summary><p>Approx. ₹{Number(data.price_for_two).toLocaleString('en-IN')} for two. Food is separate from the table reservation.</p><div className="activity-menu">{data.menu.map(m=><div key={m.id}><span><strong>{m.name}</strong><small>{m.dietary}</small></span><b>₹{Number(m.price).toLocaleString('en-IN')}</b></div>)}</div></details>}
 <div className="activity-controls"><label>Date<select disabled={!!hold} value={date} onChange={e=>{setDate(e.target.value);setSlot(null)}}>{data.dates.map(d=><option key={d} value={d}>{d}</option>)}</select></label><label>{dining?'Guests':'Players'}<select disabled={!!hold} value={guests} onChange={e=>{setGuests(Number(e.target.value));setSlot(null)}}>{Array.from({length:10},(_,i)=><option key={i+1}>{i+1}</option>)}</select></label></div>
 <p className="activity-hint">Availability refreshes every 10 seconds. {dining?'The whole table is reserved for your party.':'Prices cover the whole court for the displayed time.'}</p>
 <div className="activity-slots">{data.slots.map(s=><button key={s.id} aria-pressed={s.id===slot} disabled={!!hold||s.status!=='AVAILABLE'||s.capacity<guests} onClick={()=>setSlot(s.id)}><strong>{s.name}</strong><span>{time(s.starts_at)} – {time(s.ends_at)}</span><small>Up to {s.capacity} · {s.status==='AVAILABLE'?(s.capacity<guests?'Party too large':'Available'):s.status.toLowerCase()}</small><b>{Number(s.price)===0?'Free reservation':'₹'+Number(s.price).toLocaleString('en-IN')}</b></button>)}</div>
 {!data.slots.length&&<p>No slots are available for this date.</p>}
 {selected&&<ReservationPanel key={selected.id} scope={'activity-'+selected.id} selection={{slotId:selected.id,seatIds:[],quantity:guests}} enabled={selected.status==='AVAILABLE'&&guests<=selected.capacity} total={Number(selected.price)} onHold={setHold}/>}
 <details><summary>Reservation policy</summary><p>{data.policy}</p></details></section>
}
