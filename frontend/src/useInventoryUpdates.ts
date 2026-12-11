import {useEffect,useState} from 'react'
import {useQueryClient} from '@tanstack/react-query'
export function useInventoryUpdates(kind:'cinema'|'event',id:number){
 const client=useQueryClient(),[live,setLive]=useState(false)
 useEffect(()=>{
  if(!('EventSource' in window))return
  const key=kind==='cinema'?['seats',id]:['event-tiers',id]
  const source=new EventSource(`/api/v1/${kind==='cinema'?'cinema/shows':'events/sessions'}/${id}/stream`)
  const update=()=>{setLive(true);void client.invalidateQueries({queryKey:key})}
  source.addEventListener('inventory',update);source.addEventListener('invalidate',update);source.addEventListener('heartbeat',update)
  source.onopen=()=>setLive(true);source.onerror=()=>setLive(false)
  const foreground=()=>{if(!document.hidden)void client.invalidateQueries({queryKey:key})}
  document.addEventListener('visibilitychange',foreground)
  return()=>{source.close();document.removeEventListener('visibilitychange',foreground);setLive(false)}
 },[kind,id,client])
 return live
}
