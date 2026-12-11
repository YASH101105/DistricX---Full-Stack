import { lazy, Suspense, useEffect, useRef, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Accessibility, Armchair, Box, Grid2X2, RotateCcw, ChevronLeft, MapPin, Minus, Plus } from 'lucide-react'

import ReservationPanel, {type Hold} from './ReservationPanel'
import './cinema360.css'
import AuditoriumGallery from './AuditoriumGallery'
import {useInventoryUpdates} from './useInventoryUpdates'
const Cinema360=lazy(()=>import('./Cinema360'))

type Show = {id:number;cinema:string;area:string;chain:string;screen:string;format:string;startsAt:string;endsAt:string;fromPrice:number|null;seatsAvailable:number}
type Programme = {film:{id:number;minutes:number;certification:string;releaseDate:string;language:string};city:string;zone:string;credits:{name:string;role:string}[];shows:Show[]}
export type Seat = {id:number;row:string;number:number;tier:string;accessible:boolean;status:string;price:number}

async function fetchCinema<T>(path:string, signal:AbortSignal):Promise<T> {
  const response=await fetch('/api/v1/cinema/'+path,{signal})
  if(!response.ok) throw new Error('Cinema information is unavailable.')
  return response.json()
}

function SeatMap({show,title,photo}:{show:Show;title:string;photo:string}) {
  const live=useInventoryUpdates('cinema',show.id)
  const [selected,setSelected]=useState<number[]>([])
  const [tickets,setTickets]=useState(2)
  const [preview,setPreview]=useState(false)
  const [overview,setOverview]=useState(false)
  const [reset,setReset]=useState(0)
  const [held,setHeld]=useState<Hold|null>(null)
  const [notice,setNotice]=useState('')
  const layout=useQuery({queryKey:['seats',show.id],queryFn:({signal})=>fetchCinema<{seats:Seat[]}>('shows/'+show.id+'/seats',signal),refetchInterval:10000})
  const heading=useRef<HTMLHeadingElement>(null)
  useEffect(()=>{if(layout.isSuccess) heading.current?.focus()},[layout.isSuccess])
  if(layout.isPending) return <p role="status">Loading seats…</p>
  if(layout.isError) return <p role="alert">Seats could not load. <button onClick={()=>layout.refetch()}>Retry</button></p>
  const seats=layout.data.seats
  const rows=Array.from(new Set(seats.map(s=>s.row)))
  const heldIds=held?.items.flatMap(i=>i.seat_id?[i.seat_id]:[])||[]
  const chosen=seats.filter(s=>(held?heldIds:selected).includes(s.id)&&(s.status==='AVAILABLE'||heldIds.includes(s.id)))
  const ids=chosen.map(s=>s.id),focus=chosen[0]||seats.find(s=>s.status==='AVAILABLE')
  const total=chosen.reduce((sum,s)=>sum+s.price,0)
  function pick(id:number){
    if(held)return
    const first=seats.find(s=>s.id===id)
    if(!first||first.status!=='AVAILABLE')return
    const row=seats.filter(s=>s.row===first.row).sort((a,b)=>a.number-b.number),half=Math.ceil(row.length/2)
    const start=row.findIndex(s=>s.id===id),block=start<half?row.slice(0,half):row.slice(half)
    const index=block.findIndex(s=>s.id===id),batch=block.slice(index,index+tickets)
    if(batch.length===tickets&&batch.every((s,i)=>s.status==='AVAILABLE'&&s.number===first.number+i)){
      setSelected(batch.map(s=>s.id));setNotice('')
    }else {setSelected(current=>current.includes(id)?current.filter(s=>s!==id):[...current.filter(s=>seats.some(t=>t.id===s&&t.status==='AVAILABLE')).slice(0,Math.max(0,tickets-1)),id].slice(-tickets));setNotice('Choose available seats individually, or tap the first seat of a free group.')}
  }
  function seatButton(s:Seat,mini=false){return <button type="button" key={s.id} data-status={s.status} disabled={!!held||s.status!=='AVAILABLE'}
    aria-pressed={ids.includes(s.id)} aria-label={s.row+s.number+', '+s.tier+', ₹'+s.price+(s.accessible?', accessible':'')+', '+s.status}
    title={s.row+s.number+' · '+s.tier+' · ₹'+s.price} onClick={()=>pick(s.id)}>
    {ids.includes(s.id)||mini?s.number:s.accessible?<Accessibility size={13}/>:s.number}</button>}
  return <div className={'cinema-booking'+(preview?' is-preview':'')}>
    <div className="cinema-booking-head"><div><h3 ref={heading} tabIndex={-1}>{title}</h3><p>{show.screen} · {show.format}</p></div>
      <div className="cinema-count"><button aria-label="Fewer tickets" disabled={tickets<=1||!!held} onClick={()=>{setTickets(tickets-1);setSelected([])}}><Minus size={14}/></button><span>{held?chosen.length:tickets} tickets</span><button aria-label="More tickets" disabled={tickets>=10||!!held} onClick={()=>{setTickets(tickets+1);setSelected([])}}><Plus size={14}/></button></div>
    </div>
    {preview?<div className="cinema-stage">
      <Suspense fallback={<p className="cinema-loading" role="status">Building your auditorium…</p>}><Cinema360 seats={seats} selected={ids} focusId={focus?.id||null} title={title} photo={photo} overview={overview} reset={reset} onPick={pick}/></Suspense>
      <div className="cinema-stage-tools"><span>360° · {overview?'Auditorium':focus?'View from '+focus.row+focus.number:'Preview'}</span><button onClick={()=>setOverview(!overview)}>{overview?'View from seat':'Overview'}</button><button aria-label="Reset camera" onClick={()=>setReset(reset+1)}><RotateCcw size={15}/></button></div>
      <p className="cinema-drag">Drag to look around · Scroll to zoom</p>
      {focus&&<div className="cinema-mini"><span>Row {focus.row}</span><div className="cinema-row">{seats.filter(s=>s.row===focus.row).map(s=>seatButton(s,true))}</div></div>}
    </div>:<div className="cinema-plan">
      <div className="cinema-screen"><span>SCREEN</span></div>
      <div className="cinema-grid">{rows.map(row=><div className="cinema-row" key={row}><span>{row}</span>{seats.filter(s=>s.row===row).map(s=>seatButton(s))}<span>{row}</span></div>)}</div>
      <div className="cinema-legend"><span><i/>Available</span><span><i/>Taken</span><span><i/>Yours</span></div>
      <p className="cinema-price-hint">{Array.from(new Set(seats.map(s=>s.tier.toLowerCase()+' ₹'+s.price))).join(' · ')}</p>
    </div>}
    <p className="cinema-price-hint">{live?'● Live seat availability':'Availability refreshes every 10 seconds'}</p>
    <AuditoriumGallery show={show.id}/>
    <div className="cinema-booking-foot"><div className="cinema-selection" role="status"><span>{chosen.length?<><b>{chosen.map(s=>s.row+s.number).join(', ')}</b> · {chosen.length} seats</>:'Choose your seats'}</span><span>₹{total.toLocaleString('en-IN')}</span></div>
      <div className="cinema-booking-actions"><button className="cinema-preview" onClick={()=>{setPreview(!preview);setOverview(false)}}>{preview?<Grid2X2 size={17}/>:<Box size={17}/>} {preview?'Seats':'Preview 360°'}</button>
      <ReservationPanel scope={'show-'+show.id} selection={{showId:show.id,seatIds:ids,quantity:1}} total={total} enabled={chosen.length===tickets} onHold={h=>{setHeld(h);if(h)setSelected(h.items.flatMap(i=>i.seat_id?[i.seat_id]:[]))}}/></div>
      {notice&&<p className="cinema-price-hint" role="status">{notice}</p>}
      <p className="cinema-demo">Demo auditorium · illustrative view, not a scan of the venue. Holds last up to 5 minutes.</p>
    </div>
  </div>
}

export default function MovieProgramme({listing,initialDate,title,photo}:{listing:number;initialDate:string;title:string;photo:string}) {
  const [day,setDay]=useState(initialDate)
  const [showId,setShowId]=useState<number|null>(null)
  const programme=useQuery({queryKey:['programme',listing],queryFn:({signal})=>fetchCinema<Programme>('listings/'+listing,signal)})
  if(programme.isPending) return <p role="status">Loading showtimes…</p>
  if(programme.isError) return <p role="alert">Showtimes could not load. <button onClick={()=>programme.refetch()}>Retry</button></p>
  const {film,credits,zone,shows}=programme.data
  const dayKey=(s:Show)=>new Intl.DateTimeFormat('en-CA',{timeZone:zone,year:'numeric',month:'2-digit',day:'2-digit'}).format(new Date(s.startsAt))
  const dates=Array.from(new Set(shows.map(dayKey)))
  const active=dates.includes(day)?day:dates[0]
  const daily=shows.filter(s=>dayKey(s)===active)
  const selected=daily.find(s=>s.id===showId)
  if(selected) return <div className="movie-programme">
    <button className="movie-back" onClick={()=>setShowId(null)}><ChevronLeft size={15}/> Change showtime</button>
    <p className="movie-selected-show">{selected.cinema} · {new Intl.DateTimeFormat('en-IN',{dateStyle:'medium',timeStyle:'short',timeZone:zone}).format(new Date(selected.startsAt))}</p>
    <SeatMap key={selected.id} show={selected} title={title} photo={photo}/>
  </div>
  return <div className="movie-programme">
    <p className="movie-runtime">{film.certification} <span>·</span> {film.minutes} min <span>·</span> {film.language} <span>·</span> Released {film.releaseDate}</p>
    <details><summary>Cast and crew</summary>{credits.map(c=><p key={c.name}>{c.name} · {c.role}</p>)}</details>
    <h3>Showtimes in {programme.data.city}</h3>
    {dates.length===0?<p>No upcoming shows in this city.</p>:<>
      <label className="movie-date">Show date<select value={active} onChange={e=>{setDay(e.target.value);setShowId(null)}}>
        {dates.map(d=><option key={d} value={d}>{new Intl.DateTimeFormat('en-IN',{dateStyle:'full',timeZone:'UTC'}).format(new Date(d+'T12:00:00Z'))}</option>)}
      </select></label>
      {Array.from(new Set(daily.map(s=>s.cinema))).map(cinema=><div className="movie-cinema" key={cinema}>
        <h4><MapPin size={15}/>{cinema}</h4><p>{daily.find(s=>s.cinema===cinema)?.area} · {daily.find(s=>s.cinema===cinema)?.chain}</p>
        <div className="movie-times">{daily.filter(s=>s.cinema===cinema).map(s=><button key={s.id} aria-pressed={s.id===showId}
          onClick={()=>setShowId(s.id)}>{new Intl.DateTimeFormat('en-IN',{timeStyle:'short',timeZone:zone}).format(new Date(s.startsAt))}
          <small>{s.screen} · {s.format} · {s.fromPrice==null?'Sold out':'From ₹'+s.fromPrice}</small></button>)}</div>
      </div>)}
    </>}
  </div>
}
