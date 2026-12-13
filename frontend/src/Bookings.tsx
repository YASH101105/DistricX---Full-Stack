import {useEffect,useState} from 'react'
import {QueryClient,QueryClientProvider} from '@tanstack/react-query'
import {EventWaitlistSummary} from './EventWaitlists'
import BookingSupport,{SupportInbox} from './BookingSupport'
import TicketView from './TicketView'
import {api,restore} from './accountClient'
import './activities.css'
import './cinema360.css'
import './bookings.css'
type Booking={id:string;title:string;venue_name:string;city:string;starts_at:string;ends_at:string;summary:string;status:string;subtotal:number;discount:number;gift_amount:number;paid_amount:number;mode:string}
type Note={id:number;message:string;created_at:string;read_at:string|null}
type Payment={id:string;booking_id:string|null;status:string;amount:number;created_at:string}
type Refund={id:string;booking_id:string;amount:number;gift_amount:number;created_at:string}
type Filter='All'|'Upcoming'|'Past'|'Cancelled'
const money=(v:number)=>'₹'+Number(v).toFixed(2)
const date=(s:string)=>new Intl.DateTimeFormat('en-IN',{dateStyle:'medium',timeStyle:'short',timeZone:'Asia/Kolkata'}).format(new Date(s))
const client=new QueryClient()
export default function Bookings(){
 const [bookings,setBookings]=useState<Booking[]>([]),[notes,setNotes]=useState<Note[]>([]),[balance,setBalance]=useState(0),[busy,setBusy]=useState(true),[error,setError]=useState(''),[signedIn,setSignedIn]=useState(false),[ticket,setTicket]=useState('')
 const [payments,setPayments]=useState<Payment[]>([]),[refunds,setRefunds]=useState<Refund[]>([]),[filter,setFilter]=useState<Filter>('All')
 async function load(){const [b,n,g,p,r]=await Promise.all(['/me/bookings','/me/notifications','/me/gift-card','/me/payments','/me/refunds'].map(async path=>(await api(path)).json()));setBookings(b);setNotes(n);setBalance(Number(g.balance));setPayments(p);setRefunds(r)}
 async function act(f:()=>Promise<void>){setBusy(true);setError('');try{await f()}catch(e){setError((e as Error).message)}finally{setBusy(false)}}
 useEffect(()=>{void act(async()=>{const ok=await restore();setSignedIn(ok);if(ok)await load()})},[])
 useEffect(()=>{if(bookings.length&&location.hash)document.getElementById(location.hash.slice(1))?.scrollIntoView()},[bookings.length])
 const shown=bookings.filter(b=>filter==='All'||(filter==='Cancelled'?b.status==='CANCELLED':b.status==='CONFIRMED'&&(filter==='Upcoming'?Date.parse(b.ends_at)>=Date.now():Date.parse(b.ends_at)<Date.now())))
 return <><header className="dx-secondary-head"><a className="dx-home-link" href="/">district<span>x</span></a><nav aria-label="Your space"><a href="/saved">Saved</a> · <a href="/account">Your account</a></nav></header><main className="account dx-bookings"><p className="eyebrow">Your plans, in one place</p><h1>My bookings</h1><p>DEMO bookings · simulated payments · not valid for real venue admission.</p>{error&&<p role="alert">{error}</p>}{busy&&<p role="status">Updating…</p>}{!signedIn&&!busy?<p><a href="/account">Sign in to view your bookings</a></p>:signedIn&&<>
 <button disabled={busy} onClick={()=>void act(load)}>Refresh bookings</button>
 <section className="demo-checkout"><h2>Demo gift card</h2><p>{money(balance)} balance · no cash value</p><button disabled={busy} onClick={()=>void act(async()=>{await api('/me/gift-card','POST');await load()})}>Create / view free ₹1,000 demo card</button><small>One card per account; repeated clicks do not top it up.</small></section>
 <h2>Your reservations</h2><nav className="booking-filters" aria-label="Filter bookings">{(['All','Upcoming','Past','Cancelled'] as Filter[]).map(f=><button key={f} aria-pressed={filter===f} onClick={()=>setFilter(f)}>{f}</button>)}</nav>
 {!shown.length&&<p>No {filter==='All'?'':filter.toLowerCase()+' '}bookings yet. <a href="/">Explore your city</a>.</p>}
 {shown.map(b=><article className="demo-checkout" id={b.id} key={b.id}><span className="activity-badge">DEMO · {b.status}</span><h2>{b.title}</h2><p>{b.venue_name} · {b.city}</p><p>{date(b.starts_at)} IST</p><p>{b.summary}</p>
 <dl><div><dt>Order amount</dt><dd>{money(b.subtotal)}</dd></div><div><dt>Discount</dt><dd>−{money(b.discount)}</dd></div><div><dt>Demo gift card</dt><dd>{money(b.gift_amount)}</dd></div><div><dt>Simulated payment</dt><dd>{money(b.paid_amount)}</dd></div></dl>
 <small className="booking-reference">Booking {b.id}</small><button onClick={()=>setTicket(ticket===b.id?'':b.id)} aria-expanded={ticket===b.id}>View QR & PDF ticket</button>{ticket===b.id&&<TicketView key={b.id+':'+b.status} booking={b.id}/>}
 {b.status==='CONFIRMED'&&Date.parse(b.starts_at)>Date.now()&&<button disabled={busy} onClick={()=>void act(async()=>{await api('/me/bookings/'+b.id+'/cancel','POST');await load()})}>Cancel & simulate full refund</button>}
 <BookingSupport booking={b.id} ended={b.status==='CONFIRMED'&&Date.parse(b.ends_at)<Date.now()}/>{b.status==='CANCELLED'&&<p>Cancelled · simulated payment refunded; any demo gift credit restored.</p>}</article>)}
 <section aria-label="Payment and refund history"><h2>Payments & refunds</h2><p>Latest 100 payment attempts. All amounts are simulated; no real money moves.</p>
 {!payments.length&&<p>No payment attempts yet.</p>}{payments.map(p=><article className="booking-transaction" key={p.id}><div><strong>{p.status==='SUCCEEDED'?'Payment confirmed':'Payment failed'}</strong><small>{date(p.created_at)} IST</small>{p.booking_id&&<a href={'#'+p.booking_id} onClick={()=>setFilter('All')}>View booking</a>}</div><span>{money(p.amount)}</span></article>)}
 {refunds.map(r=><article className="booking-transaction" key={r.id}><div><strong>Simulated refund completed</strong><small>{date(r.created_at)} IST</small><a href={'#'+r.booking_id} onClick={()=>setFilter('All')}>View booking</a></div><span>{money(r.amount)}<small>+ {money(r.gift_amount)} gift credit restored</small></span></article>)}</section>
 <QueryClientProvider client={client}><EventWaitlistSummary/></QueryClientProvider><SupportInbox/><h2>Notifications</h2>{!notes.length&&<p>No notifications yet.</p>}{notes.map(n=><article className="booking-notice" key={n.id}><p>{n.message}</p><small>{date(n.created_at)} IST</small>{!n.read_at&&<button disabled={busy} onClick={()=>void act(async()=>{await api('/me/notifications/'+n.id+'/read','POST');await load()})}>Mark read</button>}</article>)}
 </>}</main></>
}
