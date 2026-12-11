import {useEffect,useRef,useState} from 'react'
import {api,restore} from './accountClient'
type Detector={detect:(source:HTMLVideoElement)=>Promise<{rawValue:string}[]>}
export default function Verifier(){
 const [code,setCode]=useState(''),[message,setMessage]=useState(''),[busy,setBusy]=useState(false),[camera,setCamera]=useState(false)
 const video=useRef<HTMLVideoElement>(null),stream=useRef<MediaStream|null>(null),timer=useRef<ReturnType<typeof setTimeout>|null>(null)
 function stop(){stream.current?.getTracks().forEach(t=>t.stop());stream.current=null;if(timer.current)clearTimeout(timer.current);setCamera(false)}
 useEffect(()=>()=>{stream.current?.getTracks().forEach(t=>t.stop());if(timer.current)clearTimeout(timer.current)},[])
 async function start(){
  setMessage('');const Constructor=(window as unknown as {BarcodeDetector?:new(options:{formats:string[]})=>Detector}).BarcodeDetector
  if(!Constructor){setMessage('Camera QR scanning is unavailable in this browser. Paste the ticket code below.');return}
  try{const detector=new Constructor({formats:['qr_code']});stream.current=await navigator.mediaDevices.getUserMedia({video:{facingMode:'environment'},audio:false});setCamera(true);video.current!.srcObject=stream.current;await video.current!.play()
   const scan=async()=>{if(!stream.current||!video.current)return;try{const found=await detector.detect(video.current);if(found[0]){setCode(found[0].rawValue);stop();setMessage('Code captured. Verify admission below.');return}}catch{}timer.current=setTimeout(()=>void scan(),400)};void scan()
  }catch{stop();setMessage('Camera unavailable or permission declined. Paste the ticket code below.')}
 }
 async function verify(){stop();setBusy(true);setMessage('');try{await restore();const r=await(await api('/verification/scan','POST',{code:code.trim()})).json();setMessage('DEMO · '+r.result+(r.title?' · '+r.title+' · '+r.summary:''))}catch(e){setMessage((e as Error).message)}finally{setBusy(false)}}
 return <><header className="dx-secondary-head"><a className="dx-home-link" href="/">district<span>x</span></a><a href="/account">Account</a></header><main className="account"><h1>Ticket verification</h1><p>DEMO only. Sign in with a verifier account assigned to this venue.</p><video ref={video} muted playsInline style={{display:camera?'block':'none',width:'100%'}}/>{camera?<button onClick={stop}>Stop camera</button>:<button onClick={start} disabled={busy}>Scan QR with camera</button>}<form onSubmit={e=>{e.preventDefault();void verify()}}><label>Ticket code<input value={code} onChange={e=>setCode(e.target.value)} maxLength={64} required placeholder="DX-DEMO:…"/></label><button disabled={busy}>Verify & admit once</button></form><p role="status">{message}</p></main></>
}
