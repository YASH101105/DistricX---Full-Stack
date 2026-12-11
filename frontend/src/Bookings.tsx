import {useEffect,useState} from 'react'
import BookingSupport,{SupportInbox} from './BookingSupport'
import TicketView from './TicketView'
import {api,restore} from './accountClient'
import './activities.css'
import './cinema360.css'
type Booking={id:string;title:string;venue_name:string;city:string;starts_at:string;ends_at:string;summary:string;status:string;subtotal:number;discount:number;gift_amount:number;paid_amount:number;mode:string}
type Note={id:number;message:string;created_at:string;read_at:string|null}
export default function Bookings(){
 const [bookings,setBookings]=useState<Booking[]>([]),[notes,setNotes]=useState<Note[]>([]),[balance,setBalance]=useState(0),[busy,setBusy]=useState(true),[error,setError]=useState(''),[signedIn,setSignedIn]=useState(false),[ticket,setTicket]=useState('')
 async function load(){const [b,n,g]=await Promise.all([api('/me/bookings'),api('/me/notifications'),api('/me/gift-card')]);setBookings(await b.json());setNotes(await n.json());setBalance(Number((await g.json()).balance))}
 async function act(f:()=>Promise<void>){setBusy(true);setError('');try{await f()}catch(e){setError((e as Error).message)}finally{setBusy(false)}}
 useEffect(()=>{void act(async()=>{const ok=await restore();setSignedIn(ok);if(ok)await load()})},[])
 const date=(s:string)=>new Intl.DateTimeFormat('en-IN',{dateStyle:'medium',timeStyle:'short',timeZone:'Asia/Kolkata'}).format(new Date(s))
 return <><header className="dx-secondary-head"><a className="dx-home-link" href="/">district<span>x</span></a><a href="/account">Your account</a></header><main className="account"><h1>My bookings</h1><p>DEMO bookings · simulated payments · not valid for real venue admission.</p>{error&&<p role="alert">{error}</p>}{busy&&<p role="status">Updating…</p>}{!signedIn&&!busy?<p><a href="/account">Sign in to view your bookings</a></p>:signedIn&&<>
 <section className="demo-checkout"><h2>Demo gift card</h2><p>₹{balance.toFixed(2)} balance · no cash value</p><button disabled={busy} onClick={()=>void act(async()=>{await api('/me/gift-card','POST');await load()})}>Create / view free ₹1,000 demo card</button><small>One card per account; repeated clicks do not top it up.</small></section>
 <h2>Your reservations</h2>{!bookings.length&&<p>No confirmed bookings yet. <a href="/">Explore your city</a>.</p>}{bookings.map(b=><article className="demo-checkout" id={b.id} key={b.id}><span className="activity-badge">DEMO · {b.status}</span><h2>{b.title}</h2><p>{b.venue_name} · {b.city}</p><p>{date(b.starts_at)} IST</p><p>{b.summary}</p><p>Order ₹{Number(b.subtotal).toFixed(2)} · Discount ₹{Number(b.discount).toFixed(2)} · Gift card ₹{Number(b.gift_amount).toFixed(2)} · Simulated payment ₹{Number(b.paid_amount).toFixed(2)}</p><small>Booking {b.id}</small><button onClick={()=>setTicket(ticket===b.id?'':b.id)}>View QR & PDF ticket</button>{ticket===b.id&&<TicketView key={b.id+':'+b.status} booking={b.id}/>}{b.status==='CONFIRMED'&&<button disabled={busy} onClick={()=>void act(async()=>{await api('/me/bookings/'+b.id+'/cancel','POST');await load()})}>Cancel & simulate full refund</button>}<BookingSupport booking={b.id} ended={b.status==='CONFIRMED'&&Date.parse(b.ends_at)<Date.now()}/>{b.status==='CANCELLED'&&<p>Cancelled · simulated payment refunded; any demo gift credit restored.</p>}</article>)}
 <SupportInbox/><h2>Notifications</h2>{!notes.length&&<p>No notifications yet.</p>}{notes.map(n=><article key={n.id}><p>{n.message}</p><small>{date(n.created_at)} IST</small>{!n.read_at&&<button disabled={busy} onClick={()=>void act(async()=>{await api('/me/notifications/'+n.id+'/read','POST');await load()})}>Mark read</button>}</article>)}
 </>}</main></>
}
