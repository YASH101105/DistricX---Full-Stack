import {useEffect,useState} from 'react'
import {api} from './accountClient'
export default function TicketView({booking}:{booking:string}){
 const [url,setUrl]=useState(''),[error,setError]=useState(''),[code,setCode]=useState(''),[status,setStatus]=useState('')
 useEffect(()=>{let active=true,object='';Promise.all([api('/me/bookings/'+booking+'/ticket.svg'),api('/me/bookings/'+booking+'/ticket')]).then(async([svg,info])=>{const [blob,data]=await Promise.all([svg.blob(),info.json()]);if(active){object=URL.createObjectURL(blob);setUrl(object);setCode(data.code);setStatus(data.status+(data.redeemed_at?' · REDEEMED':''))}}).catch(e=>{if(active)setError(e.message)});return()=>{active=false;if(object)URL.revokeObjectURL(object)}},[booking])
 async function download(){try{const response=await api('/me/bookings/'+booking+'/ticket.pdf');const object=URL.createObjectURL(await response.blob());const a=document.createElement('a');a.href=object;a.download='DistrictX-DEMO-'+booking+'.pdf';a.click();setTimeout(()=>URL.revokeObjectURL(object),10000)}catch(e){setError((e as Error).message)}}
 return <section aria-label="Demo ticket"><h3>DEMO ticket · {status}</h3><p>Not valid for real venue admission.</p>{url&&<img width="240" height="240" src={url} alt="Single-use DistrictX demo ticket QR code"/>}<p><code style={{overflowWrap:'anywhere'}}>{code}</code></p><button onClick={download}>Download demo PDF ticket</button>{error&&<p role="alert">{error}</p>}</section>
}
