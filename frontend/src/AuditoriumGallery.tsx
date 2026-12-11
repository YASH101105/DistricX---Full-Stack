import {lazy,Suspense,useState} from 'react'
import {useQuery} from '@tanstack/react-query'
import './cinemaMedia.css'
const Panorama=lazy(()=>import('./Panorama'))
export type AuditoriumImage={id:string;kind:'PHOTO'|'PANORAMA';caption:string;credit:string;capturedOn:string;width:number;height:number}
export default function AuditoriumGallery({show}:{show:number}){
 const [selected,setSelected]=useState<string|null>(null)
 const data=useQuery({queryKey:['auditorium-media',show],queryFn:async({signal})=>{const r=await fetch(`/api/v1/cinema/shows/${show}/media`,{signal});if(!r.ok)throw Error('Unavailable');return r.json() as Promise<AuditoriumImage[]>}})
 const active=data.data?.find(m=>m.id===selected)
 return <details className="auditorium-gallery"><summary>Auditorium photos & actual 360° tours</summary>
 {data.isPending?<p>Loading auditorium media…</p>:data.isError?<p role="alert">Media could not load. <button onClick={()=>data.refetch()}>Retry</button></p>:!data.data?.length?<p>No auditorium photos or actual 360° tour have been supplied for this screen. “Preview 360°” is an illustrative 3D auditorium.</p>:<>
 <div className="auditorium-thumbnails">{data.data.map(m=><button key={m.id} aria-pressed={m.id===selected} onClick={()=>setSelected(m.id)}><img src={'/api/v1/cinema/media/'+m.id} alt={m.caption}/><span>{m.kind==='PANORAMA'?'360° photo':'Photo'} · {m.caption}</span></button>)}</div>
 {active&&<figure>{active.kind==='PANORAMA'?<Suspense fallback={<p>Opening panorama…</p>}><Panorama key={active.id} url={'/api/v1/cinema/media/'+active.id}/></Suspense>:<img src={'/api/v1/cinema/media/'+active.id} alt={active.caption}/>}<figcaption>{active.caption} · {active.credit} · Captured {active.capturedOn}{active.kind==='PANORAMA'&&' · Fixed capture point; does not represent every seat’s view.'}</figcaption></figure>}
 </>}
 </details>
}
