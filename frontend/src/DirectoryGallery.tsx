import {lazy,Suspense,useEffect,useRef,useState} from 'react'
import {useQuery} from '@tanstack/react-query'
import {Camera,X} from 'lucide-react'
const Panorama=lazy(()=>import('./Panorama'))
type Photo={id:number;auditoriumId:number|null;category:string;kind:string;path:string;caption:string;author:string;capturedOn:string|null;sourceUrl:string;license:string;licenseUrl:string}
type Auditorium={id:number;name:string;sourceUrl:string;checkedOn:string}
type Show={id:number;auditoriumId:number|null;movieTitle:string;startsAt:string;sourceUrl:string;checkedAt:string;validUntil:string}
type Gallery={photos:Photo[];auditoriums:Auditorium[];shows:Show[]}
function Pictures({photos}:{photos:Photo[]}){
 const [selected,setSelected]=useState(0),[failed,setFailed]=useState(false)
 const photo=photos[selected]||photos[0]
 useEffect(()=>setFailed(false),[photo?.id])
 if(!photo)return <p className="venue-empty"><Camera size={22}/> Verified photos are not available yet.</p>
 return <div className="venue-pictures"><figure>{failed?<p role="status">This image could not load. You can view its source below.</p>:photo.kind==='PANORAMA'?<Suspense fallback={<p>Loading 360° viewer…</p>}><Panorama key={photo.id} url={photo.path}/></Suspense>:<img src={photo.path} alt={photo.caption} loading="lazy" onError={()=>setFailed(true)}/>}
 <figcaption><strong>{photo.caption}</strong><span>Photo: {photo.author}{photo.capturedOn?' · Taken '+photo.capturedOn:''}</span><span><a href={photo.sourceUrl} target="_blank" rel="noopener noreferrer">Image source</a> · <a href={photo.licenseUrl} target="_blank" rel="noopener noreferrer">{photo.license}</a> · Original image</span></figcaption></figure>
 {photos.length>1&&<div className="venue-photo-choices" aria-label="Choose photo">{photos.map((p,i)=><button key={p.id} aria-pressed={i===selected} onClick={()=>setSelected(i)}>{i+1} · {p.kind==='PANORAMA'?'360°':p.caption}</button>)}</div>}
 </div>
}
export default function DirectoryGallery({id,name,area,onClose}:{id:number;name:string;area:string;onClose:()=>void}){
 const dialog=useRef<HTMLDialogElement>(null)
 const [section,setSection]=useState<'MALL'|'CINEMA'|'AUDITORIUM'>('MALL'),[auditorium,setAuditorium]=useState<number|null>(null)
 useEffect(()=>{const d=dialog.current;d?.showModal();return()=>d?.close()},[])
 const data=useQuery({queryKey:['directory-gallery',id],refetchInterval:60000,queryFn:async({signal})=>{
  const response=await fetch(`/api/v1/cinema/directory/${id}/gallery`,{signal});if(!response.ok)throw Error('Gallery unavailable');return response.json() as Promise<Gallery>
 }})
 const selected=auditorium??data.data?.auditoriums[0]?.id??null
 const photos=data.data?.photos.filter(p=>p.category===section&&(section!=='AUDITORIUM'||p.auditoriumId===selected))||[]
 return <dialog ref={dialog} className="dx-dialog venue-dialog" aria-label={name+' photos and auditoriums'} onCancel={onClose} onClick={e=>{if(e.target===e.currentTarget)onClose()}}><div className="dx-dialog-body"><div className="dx-dialog-head"><h2>{name}</h2><button aria-label="Close gallery" onClick={onClose}><X/></button></div><p>{area}</p>
 <div className="venue-gallery-tabs" aria-label="Image sections">{(['MALL','CINEMA','AUDITORIUM'] as const).map(s=><button key={s} aria-pressed={s===section} onClick={()=>setSection(s)}>{s==='MALL'?'Mall photos':s==='CINEMA'?'Cinema & lobby':'Auditoriums'}</button>)}</div>
 {data.isPending?<p role="status">Loading venue images…</p>:data.isError?<p role="alert">Gallery could not load. <button onClick={()=>data.refetch()}>Retry</button></p>:<>
 {section==='AUDITORIUM'&&(data.data?.auditoriums.length?<label className="venue-audi-select">Choose auditorium<select value={selected??''} onChange={e=>setAuditorium(Number(e.target.value))}>{data.data.auditoriums.map(a=><option key={a.id} value={a.id}>{a.name}</option>)}</select></label>:<p>Auditorium names and screen-specific photos have not been verified for this cinema.</p>)}
 <Pictures key={section+':'+selected} photos={photos}/><p className="venue-photo-note">Photos show the capture date, when known. Renovations may have changed the venue.</p>
 <h3>Shows & auditorium photos</h3>{!data.data?.shows.length?<p>Verified current showtimes and auditorium assignments are unavailable. Check the cinema’s source listing for current shows.</p>:<div className="venue-show-list">{data.data.shows.filter(s=>Date.parse(s.validUntil)>Date.now()&&Date.parse(s.startsAt)>Date.now()).map(s=>{const a=data.data.auditoriums.find(a=>a.id===s.auditoriumId);return <article key={s.id}><strong>{s.movieTitle}</strong><time dateTime={s.startsAt}>{new Intl.DateTimeFormat('en-IN',{dateStyle:'medium',timeStyle:'short',timeZone:'Asia/Kolkata'}).format(new Date(s.startsAt))} IST</time><span>{a?.name||'Auditorium not supplied'}</span>{a&&<button onClick={()=>{setAuditorium(a.id);setSection('AUDITORIUM')}}>View {a.name} photos</button>}<a href={s.sourceUrl} target="_blank" rel="noopener noreferrer">Confirm show at source</a><small>Source checked {new Date(s.checkedAt).toLocaleString('en-IN',{timeZone:'Asia/Kolkata'})} IST · not live seat inventory</small></article>})}</div>}
 </>}
 </div></dialog>
}
