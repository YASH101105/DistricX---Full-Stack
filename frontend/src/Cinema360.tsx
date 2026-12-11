import {useEffect, useRef, useState} from 'react'
import * as THREE from 'three'
import {RoundedBoxGeometry} from 'three/addons/geometries/RoundedBoxGeometry.js'
import type {Seat} from './MovieProgramme'

type Props={seats:Seat[];selected:number[];focusId:number|null;title:string;photo:string;overview:boolean;reset:number;onPick:(id:number)=>void}
// A local, procedural auditorium: no remote panorama, model service or API key.
export default function Cinema360(props:Props){
  const host=useRef<HTMLDivElement>(null)
  const current=useRef(props);current.current=props
  const [failed,setFailed]=useState(false)
  useEffect(()=>{
    const element=host.current!
    let renderer:THREE.WebGLRenderer
    try{renderer=new THREE.WebGLRenderer({antialias:true,powerPreference:'low-power'})}catch{setFailed(true);return}
    renderer.setPixelRatio(Math.min(devicePixelRatio,1.5));renderer.setClearColor('#08080b')
    renderer.toneMapping=THREE.ACESFilmicToneMapping;renderer.toneMappingExposure=1.3
    const canvas=renderer.domElement
    canvas.tabIndex=0;canvas.setAttribute('aria-label','360 degree auditorium. Drag or use arrow keys to look around. Plus and minus zoom.');canvas.setAttribute('role','img')
    element.appendChild(canvas)
    const scene=new THREE.Scene()
    const camera=new THREE.PerspectiveCamera(65,1,.08,100)
    const rows=Array.from(new Set(props.seats.map(s=>s.row)))
    const count=Math.max(...props.seats.map(s=>s.number)), half=Math.ceil(count/2)
    const width=Math.max(12,count*1.18+3), depth=rows.length*1.75+8, wallX=width/2
    const geometries=new Set<THREE.BufferGeometry>(),materials=new Set<THREE.Material>(),textures=new Set<THREE.Texture>()
    const material=(color:string)=>{const m=new THREE.MeshStandardMaterial({color,roughness:.88});materials.add(m);return m}
    const dark=material('#19191c'),floor=material('#303036'),arm=material('#242429'),wall=material('#29272d')
    function box(w:number,h:number,d:number,x:number,y:number,z:number,m:THREE.Material,rounded=false){
      const g=rounded?new RoundedBoxGeometry(w,h,d,3,.13):new THREE.BoxGeometry(w,h,d);geometries.add(g)
      const mesh=new THREE.Mesh(g,m);mesh.position.set(x,y,z);scene.add(mesh);return mesh
    }
    const glow=new THREE.MeshBasicMaterial({color:'#fff0d4'});materials.add(glow)
    box(width,.15,depth,0,-.12,depth/2-4,floor)
    for(const side of [-1,1]){
      box(.25,8,depth,side*wallX,3.8,depth/2-4,wall)
      for(let z=-3;z<depth-4;z+=1.05){
        box(.15,7,.46,side*(wallX-.18),3.5,z,dark)
        box(.04,6.6,.035,side*(wallX-.28),3.5,z,glow)
      }
      for(let z=0;z<depth-4;z+=4){box(.3,1,.65,side*(wallX-.32),4.9,z,arm)}
    }
    box(width,8,.25,0,3.8,depth-4,wall)
    box(width,.1,depth,0,8,depth/2-4,dark)
    box(width-.5,.3,1.4,0,.15,-2.7,arm)
    scene.add(new THREE.HemisphereLight('#e8e2f8','#25202d',2.1))
    const front=new THREE.PointLight('#dfd3ff',85,24,2);front.position.set(0,5,-1);scene.add(front)
    const overhead=new THREE.DirectionalLight('#fff0dc',2);overhead.position.set(3,8,6);scene.add(overhead)
    for(let z=-1;z<depth-4;z+=3){for(const x of [-width*.28,width*.28])box(.12,.02,.12,x,7.9,z,glow)}
    // The screen uses the film's already bundled artwork and a readable title.
    const screenCanvas=document.createElement('canvas');screenCanvas.width=1536;screenCanvas.height=768
    const ctx=screenCanvas.getContext('2d')!
    const texture=new THREE.CanvasTexture(screenCanvas);texture.colorSpace=THREE.SRGBColorSpace;textures.add(texture)
    function drawScreen(img?:HTMLImageElement){
      ctx.fillStyle='#211535';ctx.fillRect(0,0,1536,768)
      if(img){const scale=Math.max(1536/img.width,768/img.height);ctx.drawImage(img,(1536-img.width*scale)/2,(768-img.height*scale)/2,img.width*scale,img.height*scale)}
      const gradient=ctx.createLinearGradient(0,0,0,768);gradient.addColorStop(0,'#130d2422');gradient.addColorStop(1,'#10081cee');ctx.fillStyle=gradient;ctx.fillRect(0,0,1536,768)
      ctx.textAlign='center';ctx.fillStyle='#e3ceff';ctx.font='600 25px sans-serif';ctx.fillText('D I S T R I C T X   •   C I N E M A',768,555)
      ctx.fillStyle='#fff';ctx.font='700 70px sans-serif';ctx.fillText(props.title,768,650,1380)
      texture.needsUpdate=true
    }
    drawScreen()
    let alive=true
    const poster=new Image();poster.onload=()=>{if(alive)drawScreen(poster)};poster.src=props.photo
    const screenMaterial=new THREE.MeshBasicMaterial({map:texture});materials.add(screenMaterial)
    box(width-1.4,(width-1.4)/2,.1,0,4.3,-3.75,screenMaterial)
    const positions=new Map<number,THREE.Vector3>(),seatMaterials=new Map<number,THREE.MeshStandardMaterial>(),targets:THREE.Object3D[]=[]
    const backGeometry=new RoundedBoxGeometry(.87,1.05,.25,3,.12),baseGeometry=new RoundedBoxGeometry(.88,.24,.84,3,.1),armGeometry=new RoundedBoxGeometry(.14,.24,.9,2,.05)
    for(const g of [backGeometry,baseGeometry,armGeometry])geometries.add(g)
    rows.forEach((row,r)=>{
      const z=1+r*1.75,y=r*.3
      box(width-.7,.3,1.75,0,y-.15,z,floor)
      for(const side of [-1,1])box(.6,.025,.06,side*(wallX-.75),y+.02,z-.8,glow)
      props.seats.filter(s=>s.row===row).forEach(s=>{
        const x=(s.number-(count+1)/2)*1.08+(s.number<=half?-.55:.55)
        positions.set(s.id,new THREE.Vector3(x,y+1.3,z-.04))
        const m=material('#44434b');seatMaterials.set(s.id,m)
        for(const [g,dx,dy,dz] of [[backGeometry,0,.82,.4],[baseGeometry,0,.36,0],[armGeometry,-.49,.55,0],[armGeometry,.49,.55,0]] as const){
          const mesh=new THREE.Mesh(g,g===armGeometry?arm:m);mesh.position.set(x+dx,y+dy,z+dz);mesh.userData.seatId=s.id;scene.add(mesh);targets.push(mesh)
        }
      })
    })
    camera.position.set(0,7.1,depth-4.8)
    let yaw=0,pitch=.45,zoom=65,down:{x:number;y:number;px:number;py:number}|null=null,moved=false,lastMode='',started=performance.now(),frame=0,previous=started
    let from=camera.position.clone(),destination=from.clone(),fromPitch=pitch,targetPitch=pitch
    const reduced=matchMedia('(prefers-reduced-motion: reduce)').matches
    const ray=new THREE.Raycaster()
    function onDown(e:PointerEvent){down={x:e.clientX,y:e.clientY,px:e.clientX,py:e.clientY};moved=false;canvas.setPointerCapture(e.pointerId);canvas.focus()}
    function onMove(e:PointerEvent){if(!down)return;const dx=e.clientX-down.px,dy=e.clientY-down.py;if(Math.hypot(e.clientX-down.x,e.clientY-down.y)>5)moved=true; yaw-=dx*.005;pitch=Math.max(-1.25,Math.min(1.25,pitch+dy*.004));down.px=e.clientX;down.py=e.clientY}
    function onUp(e:PointerEvent){if(down&&!moved&&current.current.overview){const b=canvas.getBoundingClientRect();ray.setFromCamera(new THREE.Vector2((e.clientX-b.left)/b.width*2-1,-(e.clientY-b.top)/b.height*2+1),camera);const hit=ray.intersectObjects(targets)[0];if(hit)current.current.onPick(hit.object.userData.seatId)}down=null}
    function onKey(e:KeyboardEvent){if(!['ArrowLeft','ArrowRight','ArrowUp','ArrowDown','+','=','-'].includes(e.key))return;e.preventDefault();if(e.key==='ArrowLeft')yaw+=.13;if(e.key==='ArrowRight')yaw-=.13;if(e.key==='ArrowUp')pitch-=.1;if(e.key==='ArrowDown')pitch+=.1;if(e.key==='+'||e.key==='=')zoom-=4;if(e.key==='-')zoom+=4;pitch=Math.max(-1.25,Math.min(1.25,pitch));zoom=Math.max(40,Math.min(85,zoom))}
    function onWheel(e:WheelEvent){e.preventDefault();zoom=Math.max(40,Math.min(85,zoom+e.deltaY*.03))}
    const contextLost=(e:Event)=>{e.preventDefault();setFailed(true)}
    canvas.addEventListener('pointerdown',onDown);canvas.addEventListener('pointermove',onMove);canvas.addEventListener('pointerup',onUp);canvas.addEventListener('pointercancel',onUp);canvas.addEventListener('keydown',onKey);canvas.addEventListener('wheel',onWheel,{passive:false});canvas.addEventListener('webglcontextlost',contextLost)
    const resize=new ResizeObserver(()=>{const w=element.clientWidth,h=element.clientHeight;renderer.setSize(w,h);camera.aspect=w/h;camera.updateProjectionMatrix()});resize.observe(element)
    function animate(now:number){
      frame=requestAnimationFrame(animate)
      if(now-previous<30||document.hidden)return;previous=now
      const p=current.current,mode=`${p.overview}:${p.focusId}:${p.reset}`
      if(mode!==lastMode){
        lastMode=mode;from=camera.position.clone();fromPitch=pitch;started=now;yaw=0;zoom=65
        destination=p.overview?new THREE.Vector3(0,7.1,depth-4.8):(positions.get(p.focusId||0)?.clone()||new THREE.Vector3(0,2,5))
        targetPitch=p.overview?.48:Math.atan2(destination.y-4.3,destination.z+3.75)
      }
      const t=reduced?1:Math.min(1,(now-started)/1450),smooth=t*t*(3-2*t)
      camera.position.lerpVectors(from,destination,smooth)
      if(t<1)pitch=fromPitch+(targetPitch-fromPitch)*smooth
      else if(now-started<1500&&!down)pitch=targetPitch
      camera.rotation.set(-pitch,yaw,0,'YXZ');camera.fov=zoom;camera.updateProjectionMatrix()
      for(const s of p.seats){const m=seatMaterials.get(s.id);if(m){const selected=p.selected.includes(s.id);m.color.set(selected?'#9966ee':s.status==='AVAILABLE'?'#4b4952':'#24232a');m.emissive.set(selected?'#4c2193':'#000000');m.emissiveIntensity=.4}}
      renderer.render(scene,camera)
    }
    frame=requestAnimationFrame(animate)
    return()=>{alive=false;cancelAnimationFrame(frame);resize.disconnect();poster.onload=null;canvas.removeEventListener('pointerdown',onDown);canvas.removeEventListener('pointermove',onMove);canvas.removeEventListener('pointerup',onUp);canvas.removeEventListener('pointercancel',onUp);canvas.removeEventListener('keydown',onKey);canvas.removeEventListener('wheel',onWheel);canvas.removeEventListener('webglcontextlost',contextLost);geometries.forEach(g=>g.dispose());materials.forEach(m=>m.dispose());textures.forEach(t=>t.dispose());renderer.dispose();canvas.remove()}
  },[props.photo,props.title])
  return <><div className="cinema-webgl" ref={host}/>{failed&&<div className="cinema-fallback" role="status">3D isn’t supported on this device. Use “Seats” below to choose your tickets.</div>}</>
}
