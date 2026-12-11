import {useState} from 'react'
import {useQuery} from '@tanstack/react-query'
import {Building2,ExternalLink,MapPin} from 'lucide-react'
import './cinemaMedia.css'
import DirectoryGallery from './DirectoryGallery'
type Venue={id:number;name:string;area:string;sourceUrl:string;checkedOn:string}
export default function CinemaDirectory({city,label}:{city:string;label:string}){
 const [search,setSearch]=useState('')
 const [open,setOpen]=useState<Venue|null>(null)
 const data=useQuery({queryKey:['cinema-directory',city],queryFn:async({signal})=>{
  const r=await fetch('/api/v1/cinema/directory?'+new URLSearchParams({city}),{signal});if(!r.ok)throw Error('Unavailable');return r.json() as Promise<Venue[]>
 }})
 const venues=data.data?.filter(v=>(v.name+' '+v.area).toLowerCase().includes(search.toLowerCase()))||[]
 return <section className="cinema-directory" aria-label="Real cinema directory"><div className="cinema-directory-title"><div><span>YOUR CITY, YOUR CINEMAS</span><h2>Cinemas in {label}</h2></div><Building2 size={30}/></div>
 <p>Public venue directory · availability and opening details can change. This is not a complete list.</p>
 {data.isPending?<p role="status">Loading cinemas…</p>:data.isError?<p role="alert">Cinema directory could not load. <button onClick={()=>data.refetch()}>Retry</button></p>:!data.data?.length?<p>Real cinema listings for this city are not available yet. Demo screenings remain below.</p>:<>
 <label className="cinema-directory-search">Find a cinema or neighbourhood<input value={search} onChange={e=>setSearch(e.target.value)} placeholder="Search by cinema, mall or area"/></label>
 <div className="cinema-directory-grid">{venues.map(v=><article key={v.id}><div className="cinema-venue-icon"><Building2 size={24}/><span>REAL VENUE · PUBLIC LISTING</span></div><h3>{v.name}</h3><p><MapPin size={14}/>{v.area}</p>
 <button className="venue-open-gallery" onClick={()=>setOpen(v)}>View mall, cinema & auditorium photos</button>
 <a href={v.sourceUrl} target="_blank" rel="noopener noreferrer">View source listing <ExternalLink size={13}/></a><small>Source reviewed {v.checkedOn}</small></article>)}</div>
 {!venues.length&&<p>No listed cinemas match that name or area.</p>}<p className="cinema-directory-note">Search by neighbourhood for now. Exact distance sorting will appear when verified venue coordinates are available.</p></>}
 {open&&<DirectoryGallery id={open.id} name={open.name} area={open.area} onClose={()=>setOpen(null)}/>}
 </section>
}
