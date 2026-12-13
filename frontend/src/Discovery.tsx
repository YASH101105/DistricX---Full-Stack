import { useEffect, useRef, useState, type ReactNode } from 'react'
import { QueryClient, QueryClientProvider, useQuery } from '@tanstack/react-query'
import { ArrowRight, CalendarDays, Check, ChevronDown, ChevronLeft, ChevronRight, CircleUserRound, Clapperboard, ConciergeBell, Ticket, Volleyball, Guitar, CircleDot, Salad, Trophy, MapPin, Search, SlidersHorizontal, X } from 'lucide-react'
import {FavouriteButton} from './SavedExperiences'
import EventProgramme from './EventProgramme'
import MovieProgramme from './MovieProgramme'
import CinemaDirectory from './CinemaDirectory'
import ActivityProgramme from './ActivityProgramme'
import './discovery.css'

type Option = {code:string; label:string}
type Card = {id:number;title:string;category:string;genre:string;description:string;venue:string;area:string;city:string;host:string;language:string;photo:string;price:number;startsAt:string;timeZone:string;mode:string;distanceKm:number|null}
type Page = {items:Card[];hasMore:boolean}
const homeTiles = [
  {label:'Dining',category:'DINING',term:'',icon:ConciergeBell,color:'#ff907b'},
  {label:'Movies',category:'MOVIES',term:'',icon:Clapperboard,color:'#b699ff'},
  {label:'Events',category:'EVENTS',term:'',icon:Ticket,color:'#ffd061'},
  {label:'Play',category:'SPORTS',term:'',icon:Volleyball,color:'#6adbd0'},
  {label:'Live gigs',category:'EVENTS',term:'live music',icon:Guitar,color:'#ff92d0'},
  {label:'Tennis',category:'SPORTS',term:'tennis',icon:CircleDot,color:'#bfe77e'},
  {label:'Lunch',category:'DINING',term:'lunch',icon:Salad,color:'#ffad69'},
  {label:'Basketball',category:'SPORTS',term:'basketball',icon:Trophy,color:'#d09aff'}
]
const client = new QueryClient({defaultOptions:{queries:{staleTime:60000,retry:1}}})
const emptyFilters = {maxPrice:'',language:'',date:'',sort:'featured',lat:'',lon:'',radiusKm:''}
async function get<T>(path:string,signal:AbortSignal):Promise<T> {
  const r=await fetch('/api/v1/discovery/'+path,{signal})
  if(!r.ok) throw new Error('Discovery is unavailable.')
  return r.json()
}
function readLocal(key:string) {
  try { return localStorage.getItem(key)||'' } catch {return ''}
}
function saveLocal(key:string,value:string) {
  try {localStorage.setItem(key,value)} catch { /* Browsing works without local storage. */ }
}
function formatDate(c:Card,full=false) {
  return new Intl.DateTimeFormat('en-IN',{weekday:'short',day:'numeric',month:'short',timeZone:c.timeZone,
    ...(full?{hour:'numeric',minute:'2-digit'}:{})}).format(new Date(c.startsAt))
}
function price(c:Card) { return c.price===0?'Free entry':'₹'+c.price.toLocaleString('en-IN') }
function Modal({title,onClose,children}:{title:string;onClose:()=>void;children:ReactNode}) {
  const ref=useRef<HTMLDialogElement>(null)
  useEffect(()=>{const d=ref.current; d?.showModal();return ()=>d?.close()},[])
  return <dialog ref={ref} className="dx-dialog" aria-label={title} onCancel={onClose}
    onClick={e=>{if(e.target===e.currentTarget)onClose()}}>
    <div className="dx-dialog-body"><div className="dx-dialog-head"><h2>{title}</h2><button aria-label="Close" onClick={onClose}><X/></button></div>{children}</div>
  </dialog>
}

function Guide() {
  const [city,setCity]=useState(()=>readLocal('dx-city')||'delhi')
  const [category,setCategory]=useState('')
  const [text,setText]=useState('')
  const [query,setQuery]=useState('')
  const [focused,setFocused]=useState(false)
  const [recent,setRecent]=useState<string[]>(()=>{try{return (JSON.parse(readLocal('dx-searches')||'[]') as string[]).filter(x=>typeof x==='string').slice(0,5)}catch{return []}})
  const [panel,setPanel]=useState<'city'|'filter'|null>(null)
  const [filters,setFilters]=useState(emptyFilters)
  const [draft,setDraft]=useState(emptyFilters)
  const [geoError,setGeoError]=useState('')
  const [page,setPage]=useState(0)
  const [slide,setSlide]=useState(0)
  const [detail,setDetail]=useState<Card|null>(null)
  const options=useQuery({queryKey:['options'],queryFn:({signal})=>get<{cities:Option[];categories:Option[]}>('options',signal)})
  const params=new URLSearchParams({city,category,q:query,page:String(page),size:'8'})
  Object.entries(filters).forEach(([k,v])=>{if(v) params.set(k,v)})
  const results=useQuery({queryKey:['listings',params.toString()],queryFn:({signal})=>get<Page>('listings?'+params,signal)})
  const cards=results.data?.items||[]
  const selectedCity=options.data?.cities.find(c=>c.code===city)?.label||city
  const categories=options.data?.categories||[]
  const selectedCategory=categories.find(c=>c.code===category)?.label
  const filterCount=Object.keys(emptyFilters).filter(k=>!['lat','lon'].includes(k)&&filters[k as keyof typeof filters]!==emptyFilters[k as keyof typeof filters]).length
  const browsing=!category&&!query&&!filterCount&&!page
  const features=cards.slice(0,3)
  const feature=features[slide%Math.max(features.length,1)]
  const [prefix,setPrefix]=useState('')
  useEffect(()=>{const timer=setTimeout(()=>setPrefix(text.trim()),180);return ()=>clearTimeout(timer)},[text])
  const suggestions=useQuery({queryKey:['suggest',city,prefix],enabled:focused&&prefix.length>0,
    queryFn:({signal})=>get<Page>('listings?'+new URLSearchParams({city,q:prefix,size:'4'}),signal)})
  function search(value:string) {
    const q=value.trim();setQuery(q);setText(q);setFocused(false);setPage(0);setSlide(0)
    if(q) {const next=[q,...recent.filter(r=>r!==q)].slice(0,5);setRecent(next);saveLocal('dx-searches',JSON.stringify(next))}
  }
  function chooseCity(c:string) {
    setCity(c);saveLocal('dx-city',c);setPanel(null);setPage(0);setSlide(0)
    setFilters(f=>({...f,lat:'',lon:'',radiusKm:'',sort:f.sort==='distance'?'featured':f.sort}))
  }
  function clear() {
    search('');setFilters(emptyFilters);setCategory('');setSlide(0);setPage(0)
  }
  return <div className="dx">
    <header className="dx-header"><div className="dx-wrap dx-mast">
      <a className="dx-brand" href="/" aria-label="DistrictX home">district<span>x</span></a>
      <button className="dx-location" onClick={()=>setPanel('city')}><MapPin size={18}/>{selectedCity}<ChevronDown size={14}/></button>
      <div className="dx-searchbox" onBlur={e=>{if(!e.currentTarget.contains(e.relatedTarget))setFocused(false)}}>
        <form onSubmit={e=>{e.preventDefault();search(text)}}><Search size={18}/><input aria-label="Search experiences and venues" placeholder="Search experiences and venues" value={text} maxLength={100}
          onChange={e=>setText(e.target.value)} onFocus={()=>setFocused(true)} onKeyDown={e=>{if(e.key==='Escape')setFocused(false)}}/>
          {text&&<button aria-label="Clear search" type="button" onClick={()=>search('')}><X size={15}/></button>}
        </form>
        {focused&&(text.trim()||recent.length>0)&&<div className="dx-suggest">
          {text.trim()?<><button onClick={()=>search(text)}><Search size={15}/>Search for “{text.trim()}”</button>
          {suggestions.data?.items.map(c=><button key={c.id} onClick={()=>{setDetail(c);setFocused(false)}}>{c.title}<small>{c.venue}</small></button>)}</>
          :<><small>Recent searches</small>{recent.map(q=><button key={q} onClick={()=>search(q)}>{q}</button>)}</>}
        </div>}
      </div>
      <a className="dx-account" href="/account" aria-label="Your account"><CircleUserRound size={23}/></a>
    </div>
    </header>
    <main className="dx-wrap dx-content">
    <div className="dx-home-intro"><h1>Movies, events, dining<br/>and play in one place</h1>
    <nav className="dx-tile-grid" aria-label="Explore categories">{homeTiles.map(({label,category:code,term,icon:Icon,color})=>
      <button key={label} aria-pressed={category===code&&query===term} onClick={()=>{
        setCategory(code);search(term);setFilters(emptyFilters)
      }}><Icon aria-hidden="true" style={{color}}/><span>{label}</span></button>)}</nav></div>
    {!browsing&&<button className="dx-all" onClick={clear}><ChevronLeft size={16}/> All experiences</button>}
    {options.isError&&<p role="alert">Cities could not load. <button onClick={()=>void options.refetch()}>Retry</button></p>}
    {browsing&&feature&&<article className={'dx-hero dx-tone-'+feature.category} aria-label="Featured experience">
      <img className="dx-hero-img" src={'/photos/'+feature.photo+'.jpg'} alt=""/>
      <div className="dx-hero-shade"/><div className="dx-hero-info">
      <p className="dx-kicker"><span className="dx-live-dot"/>{feature.genre} <b>/</b> {feature.city}</p>
      <h2>{feature.title}</h2><p className="dx-hero-meta">{formatDate(feature,true)}<span>·</span>{feature.venue}</p>
      <button className="dx-primary" onClick={()=>setDetail(feature)}>View experience <ArrowRight size={17}/></button></div>
      <div className="dx-hero-controls"><button aria-label="Previous featured experience" onClick={()=>setSlide((slide+features.length-1)%features.length)}><ChevronLeft/></button>
      <span>{slide%features.length+1} / {features.length}</span><button aria-label="Next featured experience" onClick={()=>setSlide((slide+1)%features.length)}><ChevronRight/></button></div>
    </article>}
    {browsing&&cards.some(c=>c.category==='MOVIES')&&<section className="dx-releases" aria-label="Cinema releases">
      <h2>Demo screenings</h2><div className="dx-filmstrip">{cards.filter(c=>c.category==='MOVIES').map(c=>
        <button key={c.id} onClick={()=>setDetail(c)}><img src={'/photos/'+c.photo+'.jpg'} alt=""/>
        <span><small>{c.genre}</small><strong>{c.title}</strong></span></button>)}</div>
    </section>}
    {(category==='MOVIES'||browsing)&&<CinemaDirectory key={city} city={city} label={selectedCity}/>}
    <div className="dx-list-head"><div>
      <h2>{query?'Results for “'+query+'”':(selectedCategory||'Discover')+' in '+selectedCity}</h2></div>
      <button className="dx-filter" onClick={()=>{setDraft(filters);setGeoError('');setPanel('filter')}}><SlidersHorizontal size={16}/>Filters{filterCount?' · '+filterCount:''}</button>
    </div>
    {results.isPending?<div className="dx-grid" role="status" aria-label="Loading experiences">{[0,1,2,3].map(k=><div key={k} className="dx-skeleton"/>)}</div>:
    results.isError?<div role="alert" className="dx-empty">Experiences could not load. <button onClick={()=>void results.refetch()}>Retry</button></div>:
    !cards.length?<div className="dx-empty"><h3>No experiences match this search.</h3><button onClick={clear}>Clear filters and search</button></div>:
    <div className="dx-grid">{cards.map(c=><button key={c.id} className="dx-card" onClick={()=>setDetail(c)}>
      <div className="dx-card-poster"><img src={'/photos/'+c.photo+'.jpg'} alt="" loading="lazy"/>
      <span className="dx-date">{formatDate(c)}</span></div>
      <div className="dx-card-type">{c.genre}</div><h3>{c.title}</h3><p>{c.venue} <span>·</span> {c.area}</p>
      <div className="dx-price">{price(c)}{c.distanceKm!=null&&<small> · {c.distanceKm.toFixed(1)} km</small>}</div>
    </button>)}</div>}
    {(page>0||results.data?.hasMore)&&<div className="dx-pager"><button disabled={!page} onClick={()=>setPage(page-1)}>Previous</button><span>Page {page+1}</span>
      <button disabled={!results.data?.hasMore} onClick={()=>setPage(page+1)}>Next</button></div>}
    </main><footer className="dx-wrap dx-footer"><span>DistrictX · Demo catalogue</span><a href="/saved">Saved & for you</a><a href="/bookings">My bookings</a><a href="/status">Service status</a></footer>
    {panel==='city'&&<Modal title="Choose your city" onClose={()=>setPanel(null)}><div className="dx-city-list">{options.data?.cities.map(c=><button key={c.code} onClick={()=>chooseCity(c.code)}>{c.label}{city===c.code&&<Check size={17}/>}</button>)}</div></Modal>}
    {panel==='filter'&&<Modal title="Filter experiences" onClose={()=>setPanel(null)}><form className="dx-fields" onSubmit={e=>{e.preventDefault();setFilters(draft);setPage(0);setPanel(null)}}>
      <label>Date<input type="date" value={draft.date} onChange={e=>setDraft({...draft,date:e.target.value})}/></label>
      <label>Maximum price (₹)<input type="number" min="0" step=".01" placeholder="Any price" value={draft.maxPrice} onChange={e=>setDraft({...draft,maxPrice:e.target.value})}/></label>
      <label>Language<select value={draft.language} onChange={e=>setDraft({...draft,language:e.target.value})}><option value="">All languages</option>{['Hindi','English','Instrumental'].map(l=><option key={l}>{l}</option>)}</select></label>
      <label>Sort by<select value={draft.sort} onChange={e=>setDraft({...draft,sort:e.target.value})}><option value="featured">Editor's picks</option><option value="price">Lowest price</option><option value="soonest">Soonest first</option>{draft.lat&&<option value="distance">Nearest first</option>}</select></label>
      <button type="button" className="dx-filter" onClick={()=>{
        if(!navigator.geolocation){setGeoError('Location is unavailable in this browser.');return}
        navigator.geolocation.getCurrentPosition(p=>{setDraft(d=>({...d,lat:String(p.coords.latitude),lon:String(p.coords.longitude),radiusKm:'25',sort:'distance'}));setGeoError('')},
          ()=>setGeoError('Location unavailable. You can still browse by city.'),{timeout:8000})
      }}><MapPin size={16}/>{draft.lat?'Location selected · 25 km':'Use my location · within 25 km'}</button>
      {geoError&&<p role="status">{geoError}</p>}<div className="dx-actions"><button type="button" onClick={()=>setDraft(emptyFilters)}>Reset</button><button className="dx-primary">Apply filters</button></div>
    </form></Modal>}
    {detail&&<Modal title={detail.title} onClose={()=>setDetail(null)}><img className="dx-detail-img" src={'/photos/'+detail.photo+'.jpg'} alt=""/>
      <p className="dx-detail-genre">{detail.genre} · {detail.language}</p><p>{detail.description}</p><FavouriteButton key={detail.id} listingId={detail.id}/>
      {detail.category==='MOVIES'?<MovieProgramme listing={detail.id} initialDate={filters.date} title={detail.title} photo={'/photos/'+detail.photo+'.jpg'}/>:detail.category==='EVENTS'?<EventProgramme listing={detail.id} startsAt={detail.startsAt} zone={detail.timeZone} venue={detail.venue+' · '+detail.area+', '+detail.city}/>:detail.category==='DINING'||detail.category==='SPORTS'?<ActivityProgramme listing={detail.id}/>:<><p className="dx-detail-line"><CalendarDays size={17}/>{formatDate(detail,true)} IST</p>
      <p className="dx-detail-line"><MapPin size={17}/>{detail.venue} · {detail.area}, {detail.city}</p>
      <p>Hosted by {detail.host}</p></>}<div className="dx-detail-foot"><strong>{detail.category==='MOVIES'?'Demo cinema':price(detail)}</strong><span>Demo listing · discovery preview</span></div>
    </Modal>}
  </div>
}
export default function Discovery() {return <QueryClientProvider client={client}><Guide/></QueryClientProvider>}
