import {useEffect,useRef,useState} from 'react'
import * as THREE from 'three'
export default function Panorama({url}:{url:string}){
 const host=useRef<HTMLDivElement>(null),[error,setError]=useState('')
 useEffect(()=>{
  const el=host.current!;let renderer:THREE.WebGLRenderer
  try{renderer=new THREE.WebGLRenderer({antialias:true,powerPreference:'low-power'})}catch{setError('360° viewing is unavailable on this device.');return}
  renderer.setPixelRatio(Math.min(devicePixelRatio,1.5));const canvas=renderer.domElement
  canvas.tabIndex=0;canvas.setAttribute('role','img');canvas.setAttribute('aria-label','Auditorium panorama. Drag or use arrow keys to look around; plus and minus zoom.');el.appendChild(canvas)
  const scene=new THREE.Scene(),camera=new THREE.PerspectiveCamera(70,1,.1,100)
  const geometry=new THREE.SphereGeometry(20,48,24);geometry.scale(-1,1,1)
  const material=new THREE.MeshBasicMaterial({color:'#ffffff'});scene.add(new THREE.Mesh(geometry,material))
  let alive=true,yaw=0,pitch=0,frame=0,down:{x:number;y:number}|null=null
  const texture=new THREE.TextureLoader().load(url,t=>{if(alive){t.colorSpace=THREE.SRGBColorSpace;material.map=t;material.needsUpdate=true}},undefined,()=>{if(alive)setError('This panorama could not load. Try another image.')})
  const resize=new ResizeObserver(()=>{renderer.setSize(el.clientWidth,el.clientHeight);camera.aspect=el.clientWidth/el.clientHeight;camera.updateProjectionMatrix()});resize.observe(el)
  const start=(e:PointerEvent)=>{down={x:e.clientX,y:e.clientY};canvas.setPointerCapture(e.pointerId);canvas.focus()}
  const move=(e:PointerEvent)=>{if(down){yaw-=(e.clientX-down.x)*.005;pitch=Math.max(-1.4,Math.min(1.4,pitch+(e.clientY-down.y)*.005));down={x:e.clientX,y:e.clientY}}}
  const end=()=>{down=null}
  const key=(e:KeyboardEvent)=>{if(!['ArrowLeft','ArrowRight','ArrowUp','ArrowDown','+','-','='].includes(e.key))return;e.preventDefault();if(e.key==='ArrowLeft')yaw+=.12;if(e.key==='ArrowRight')yaw-=.12;if(e.key==='ArrowUp')pitch-=.1;if(e.key==='ArrowDown')pitch+=.1;if(e.key==='+'||e.key==='=')camera.fov-=4;if(e.key==='-')camera.fov+=4;pitch=Math.max(-1.4,Math.min(1.4,pitch));camera.fov=Math.max(35,Math.min(90,camera.fov));camera.updateProjectionMatrix()}
  canvas.addEventListener('pointerdown',start);canvas.addEventListener('pointermove',move);canvas.addEventListener('pointerup',end);canvas.addEventListener('pointercancel',end);canvas.addEventListener('keydown',key)
  let previous=0
  function render(now:number){frame=requestAnimationFrame(render);if(now-previous<30||document.hidden)return;previous=now;camera.rotation.set(-pitch,yaw,0,'YXZ');renderer.render(scene,camera)}
  frame=requestAnimationFrame(render)
  return()=>{alive=false;cancelAnimationFrame(frame);resize.disconnect();canvas.removeEventListener('pointerdown',start);canvas.removeEventListener('pointermove',move);canvas.removeEventListener('pointerup',end);canvas.removeEventListener('pointercancel',end);canvas.removeEventListener('keydown',key);geometry.dispose();material.dispose();texture.dispose();renderer.dispose();canvas.remove()}
 },[url])
 return <div className="auditorium-panorama" ref={host}>{error&&<p role="alert">{error}</p>}</div>
}
