import {useEffect,useRef,useState} from 'react'
import {QueryClient,QueryClientProvider,useQuery,useQueryClient} from '@tanstack/react-query'
import {ArrowLeft,Bookmark,CalendarDays,MapPin,Sparkles,X} from 'lucide-react'
import {api,restore} from './accountClient'
import MovieProgramme from './MovieProgramme'
import EventProgramme from './EventProgramme'
import ActivityProgramme from './ActivityProgramme'
import './discovery.css'
import './savedExperiences.css'

type Card={id:number;title:string;category:string;genre:string;description:string;venue:string;area:string;city:string;citySlug:string;photo:string;price:number|null;startsAt:string|null;timeZone:string;mode:string;saved:boolean;available:boolean;reasons:string[]}
type Option={code:string;label:string}
const client=new QueryClient({defaultOptions:{queries:{staleTime:15000,retry:1}}})
const labels:Record<string,string>={MOVIES:'Movies',EVENTS:'Events',DINING:'Dining',SPORTS:'Play'}
const date=(card:Card)=>card.startsAt?new Intl.DateTimeFormat('en-IN',{dateStyle:'medium',timeStyle:'short',timeZone:card.timeZone}).format(new Date(card.startsAt)):''

/** Detail-page control. The authoritative saved state always comes from the current account. */
export function FavouriteButton({listingId}:{listingId:number}) {
 const [saved,setSaved]=useState<boolean|null>(null),[busy,setBusy]=useState(true),[error,setError]=useState('')
 useEffect(()=>{let active=true;setSaved(null);setBusy(true);setError('');void api('/me/favourites/'+listingId).then(r=>r.json()).then(data=>{if(active)setSaved(data.saved)}).catch(e=>{if(active)setError((e as Error).message)}).finally(()=>{if(active)setBusy(false)});return()=>{active=false}},[listingId])
 async function toggle(){setBusy(true);setError('');try{if(saved===null){setSaved((await (await api('/me/favourites/'+listingId)).json()).saved);return}await api('/me/favourites/'+listingId,saved?'DELETE':'POST');setSaved(!saved)}catch(e){setError((e as Error).message)}finally{setBusy(false)}}
 if(saved===null&&!busy&&error.includes('Sign in'))return <a className="dx-save-signin" href="/account">Sign in to save this experience</a>
 return <div className="dx-save-control"><button className="dx-save-button" type="button" disabled={busy} aria-pressed={saved===true} onClick={()=>void toggle()}><Bookmark size={16} fill={saved?'currentColor':'none'}/>{busy?'Updating…':saved?'Saved to your list':saved===null?'Retry saved status':'Save experience'}</button>{error&&<p role="alert">{error}</p>}</div>
}

function Programme({card,onClose}:{card:Card;onClose:()=>void}) {
 const ref=useRef<HTMLDialogElement>(null)
 useEffect(()=>{const dialog=ref.current!;dialog.showModal();return()=>dialog.close()},[])
 const initialDate=card.startsAt?new Intl.DateTimeFormat('en-CA',{year:'numeric',month:'2-digit',day:'2-digit',timeZone:card.timeZone}).format(new Date(card.startsAt)):''
 return <dialog className="dx-dialog dx-saved-dialog" ref={ref} onClose={onClose} aria-labelledby="saved-detail-title"><div className="dx-saved-dialog-head"><h2 id="saved-detail-title">{card.title}</h2><button type="button" onClick={onClose} aria-label="Close experience"><X size={20}/></button></div><img className="dx-detail-img" src={'/photos/'+card.photo+'.jpg'} alt=""/><p>{card.description}</p><p className="dx-saved-demo">DEMO · Simulated bookings, no real venue admission</p>
 {card.category==='MOVIES'?<MovieProgramme listing={card.id} initialDate={initialDate} title={card.title} photo={'/photos/'+card.photo+'.jpg'}/>:card.category==='EVENTS'?<EventProgramme listing={card.id} startsAt={card.startsAt||''} zone={card.timeZone} venue={card.venue+' · '+card.area+', '+card.city}/>:<ActivityProgramme listing={card.id}/>}
 </dialog>
}

function SavedPage() {
 const cache=useQueryClient()
 const [signedIn,setSignedIn]=useState<boolean|null>(null),[sessionError,setSessionError]=useState(''),[attempt,setAttempt]=useState(0)
 const [tab,setTab]=useState<'recommendations'|'favourites'>('recommendations'),[city,setCity]=useState(''),[busy,setBusy]=useState<number|null>(null),[error,setError]=useState(''),[detail,setDetail]=useState<Card|null>(null)
 useEffect(()=>{document.title='DistrictX · Your picks';let active=true;setSessionError('');setSignedIn(null);void restore().then(ok=>{if(active)setSignedIn(ok)}).catch(e=>{if(active)setSessionError((e as Error).message)});return()=>{active=false}},[attempt])
 const recommendations=useQuery({queryKey:['personal-recommendations',city],enabled:signedIn===true,queryFn:async()=> (await (await api('/me/recommendations'+(city?'?city='+encodeURIComponent(city):''))).json()) as Card[]})
 const favourites=useQuery({queryKey:['personal-favourites'],enabled:signedIn===true,queryFn:async()=> (await (await api('/me/favourites')).json()) as Card[]})
 const options=useQuery({queryKey:['personal-cities'],enabled:signedIn===true,queryFn:async({signal})=>{const r=await fetch('/api/v1/discovery/options',{signal});if(!r.ok)throw new Error('Cities could not load.');return r.json() as Promise<{cities:Option[]}>}})
 const current=tab==='recommendations'?recommendations:favourites
 async function toggle(card:Card) {setBusy(card.id);setError('');try{await api('/me/favourites/'+card.id,card.saved?'DELETE':'POST');await Promise.all([cache.invalidateQueries({queryKey:['personal-favourites']}),cache.invalidateQueries({queryKey:['personal-recommendations']})])}catch(e){setError((e as Error).message)}finally{setBusy(null)}}
 return <div className="dx-saved-page"><header className="dx-secondary-head"><a className="dx-home-link" href="/">district<span>x</span></a><nav aria-label="Account navigation"><a href="/bookings">My bookings</a><a href="/account">Account</a></nav></header><main className="dx-saved-main"><a className="dx-saved-back" href="/"><ArrowLeft size={16}/> Explore your city</a><div className="dx-saved-intro"><span className="dx-saved-eyebrow"><Sparkles size={16}/> Made for your next plan</span><h1>Your kind of going out.</h1><p>Save a favourite. Find your next plan. Picks use your account preferences, saved categories and previous bookings.</p></div>
 {sessionError?<p role="alert">{sessionError} <button onClick={()=>setAttempt(n=>n+1)}>Retry</button></p>:signedIn===null?<p role="status">Opening your picks…</p>:!signedIn?<div className="dx-saved-empty"><Bookmark size={32}/><h2>Keep good plans close.</h2><p>Sign in to save experiences and see picks based on your interests.</p><a className="dx-saved-link" href="/account">Sign in or create an account</a></div>:<>
 <div className="dx-saved-toolbar"><div className="dx-saved-tabs" role="group" aria-label="Choose experiences"><button type="button" aria-pressed={tab==='recommendations'} onClick={()=>setTab('recommendations')}><Sparkles size={16}/> For you</button><button type="button" aria-pressed={tab==='favourites'} onClick={()=>setTab('favourites')}><Bookmark size={16}/> Saved{favourites.data?' · '+favourites.data.length:''}</button></div>{tab==='recommendations'&&<label>City<select value={city} onChange={e=>setCity(e.target.value)}><option value="">All cities</option>{options.data?.cities.map(o=><option key={o.code} value={o.code}>{o.label}</option>)}</select></label>}</div>
 <div className="dx-saved-caption"><p>{tab==='recommendations'?'Upcoming demo experiences, with a reason for every pick.':'Your private list, saved to your account across devices.'}</p><a href="/account">Edit your interests</a></div>
 {options.isError&&tab==='recommendations'&&<p role="alert">Cities could not load. <button onClick={()=>void options.refetch()}>Retry</button></p>}{error&&<p role="alert">{error}</p>}
 {current.isPending?<p role="status">Finding your plans…</p>:current.isError?<p role="alert">Your experiences could not load. <button onClick={()=>void current.refetch()}>Retry</button></p>:current.data.length===0?<div className="dx-saved-empty"><Bookmark size={32}/><h2>{tab==='favourites'?'Nothing saved. Yet.':'More plans are on the way.'}</h2><p>{tab==='favourites'?'Tap Save on an experience to keep it here.':'No available demo experiences in this city right now. Try another city.'}</p><a className="dx-saved-link" href="/">Explore experiences</a></div>:<div className="dx-saved-grid">{current.data.map(card=><article className="dx-saved-card" key={card.id}><button className="dx-saved-open" type="button" onClick={()=>setDetail(card)} aria-label={'View '+card.title+' in '+card.city}><div className="dx-saved-poster"><img src={'/photos/'+card.photo+'.jpg'} alt="" loading="lazy"/><span>{labels[card.category]} · DEMO</span></div><div className="dx-saved-copy"><small>{card.genre}</small><h2>{card.title}</h2><p><MapPin size={14}/>{card.venue} · {card.city}</p>{card.available?<><p><CalendarDays size={14}/>{date(card)}</p><strong>{card.price===0?(card.category==='DINING'?'No table reservation charge':'Free demo'):new Intl.NumberFormat('en-IN',{style:'currency',currency:'INR',maximumFractionDigits:0}).format(card.price||0)+(card.category==='SPORTS'?' / slot':' onwards')}</strong></>:<p>No available demo slots right now</p>}</div></button><div className="dx-saved-card-bottom"><ul aria-label="Why this experience">{card.reasons.map(reason=><li key={reason}><Sparkles size={12}/>{reason}</li>)}</ul><button className="dx-save-button" type="button" disabled={busy!==null} aria-pressed={card.saved} aria-label={(card.saved?'Remove ':'Save ')+card.title+' in '+card.city} onClick={()=>void toggle(card)}><Bookmark size={16} fill={card.saved?'currentColor':'none'}/>{busy===card.id?'Updating…':card.saved?'Saved':'Save'}</button></div></article>)}</div>}
 <p className="dx-saved-fineprint">These are demo listings. Availability is checked again when you select a seat, ticket or slot. No paid recommendation service or advertising profile is used.</p>
 </>}{detail&&<Programme card={detail} onClose={()=>{setDetail(null);void cache.invalidateQueries({queryKey:['personal-recommendations']});void cache.invalidateQueries({queryKey:['personal-favourites']})}}/>}</main></div>
}

export default function SavedExperiences(){return <QueryClientProvider client={client}><SavedPage/></QueryClientProvider>}
