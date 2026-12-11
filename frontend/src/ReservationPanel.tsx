import {useEffect,useRef,useState} from 'react'
import {useQueryClient} from '@tanstack/react-query'
import {api} from './accountClient'
import Checkout from './Checkout'
export type Hold={id:string;status:string;expires_at:string;server_time:string;total:number;items:{seat_id:number|null;tier_id:number|null;quantity:number}[]}
type Selection={showId?:number;tierId?:number;slotId?:number;seatIds:number[];quantity:number}
export default function ReservationPanel({scope,selection,enabled,total,onHold}:{scope:string;selection:Selection;enabled:boolean;total:number;onHold?:(hold:Hold|null)=>void}){
  const client=useQueryClient(),notify=useRef(onHold);notify.current=onHold
  const [hold,setHold]=useState<Hold|null>(null),[busy,setBusy]=useState(false),[error,setError]=useState(''),[seconds,setSeconds]=useState(0)
  const [restoring,setRestoring]=useState(true),[checkoutId,setCheckoutId]=useState('')
  const key=useRef({body:'',key:crypto.randomUUID()}),version=useRef(0)
  const storage='districtx-hold-'+scope
  function invalidate(){void client.invalidateQueries({queryKey:['seats']});void client.invalidateQueries({queryKey:['event-tiers']});void client.invalidateQueries({queryKey:['activity']})}
  const accept=useRef((h:Hold)=>{})
  accept.current=(h:Hold)=>{
    setHold(h);notify.current?.(h.status==='RESERVED'?h:null)
    try{if(h.status==='RESERVED')sessionStorage.setItem(storage,h.id);else sessionStorage.removeItem(storage)}catch{}
    setSeconds(Math.max(0,Math.ceil((Date.parse(h.expires_at)-Date.parse(h.server_time))/1000)))
    if(h.status!=='RESERVED'){key.current={body:'',key:crypto.randomUUID()};invalidate()}
  }
  useEffect(()=>{
    let active=true
    let id:string|null=null;try{id=sessionStorage.getItem(storage)}catch{}
    if(id){api('/me/reservations/'+id).then(r=>r.json()).then(h=>{if(active)accept.current(h)}).catch(()=>{if(active)setError('Could not restore your hold. Sign in and reopen this show to check it.')}).finally(()=>{if(active)setRestoring(false)})}
    else setRestoring(false)
    return()=>{active=false;version.current++}
  },[storage])
  useEffect(()=>{
    if(hold?.status!=='RESERVED')return
    const deadline=Date.now()+Math.max(0,Date.parse(hold.expires_at)-Date.parse(hold.server_time))
    const timer=setInterval(()=>setSeconds(Math.max(0,Math.ceil((deadline-Date.now())/1000))),1000)
    let active=true
    const poll=setInterval(()=>{api('/me/reservations/'+hold.id).then(r=>r.json()).then(h=>{if(active){accept.current(h);setError('')}}).catch(()=>{if(active)setError('Connection lost. Checking your reservation again…')})},4000)
    return()=>{active=false;clearInterval(timer);clearInterval(poll)}
  },[hold])
  async function reserve(){
    setBusy(true);setError('');const v=version.current
    const body=JSON.stringify(selection)
    if(key.current.body!==body)key.current={body,key:crypto.randomUUID()}
    try{const response=await api('/me/reservations','POST',{...selection,key:key.current.key});const h=await response.json();if(v===version.current){accept.current(h);invalidate()}}
    catch(e){if(v===version.current){setError(e instanceof Error?e.message:'Reservation failed. Try again.');invalidate()}}
    finally{if(v===version.current)setBusy(false)}
  }
  async function release(){if(!hold)return;setBusy(true);setError('');try{accept.current(await (await api('/me/reservations/'+hold.id,'DELETE')).json());key.current={body:'',key:crypto.randomUUID()};invalidate()}catch(e){setError((e as Error).message)}finally{setBusy(false)}}
  const active=hold?.status==='RESERVED'
  return <div className="reservation-panel">
    {active?<div className="reservation-active"><div role="status"><strong>{seconds>0?'Reservation held for you':'Checking hold expiry…'}</strong><span>{Math.floor(seconds/60)}:{String(seconds%60).padStart(2,'0')} · ₹{Number(hold.total).toLocaleString('en-IN')}</span></div><button disabled={busy} onClick={release}>Release hold</button><button disabled={busy||seconds<=0} onClick={()=>setCheckoutId(hold.id)}>Continue to checkout</button><small>Demo only · no real money or venue admission.</small></div>:
    <><button className="cinema-book" disabled={!enabled||busy||restoring} onClick={reserve}>{restoring?'Checking reservation…':busy?'Reserving…':'Reserve'}{!restoring&&!busy&&' · ₹'+total.toLocaleString('en-IN')}</button>{hold&&<p role="status">{hold.status==='CONFIRMED'?<>Booking confirmed. <a href="/bookings">View your ticket</a>.</>:<>This hold has {hold.status==='EXPIRED'?'expired':'been released'}. Choose your tickets again.</>}</p>}</>}
    {checkoutId&&<Checkout reservationId={checkoutId} onDone={()=>{invalidate();if(hold)void api('/me/reservations/'+hold.id).then(r=>r.json()).then(h=>accept.current(h))}}/>}
    {error&&<p className="reservation-error" role="alert">{error} {error.includes('Sign in')&&<a href="/account">Open account</a>}</p>}
  </div>
}
