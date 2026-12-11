/// <reference types="vite/client" />
import { useEffect, useRef } from 'react'

type IdentityApi = {
  initialize: (options: {client_id:string;callback:(result:{credential:string})=>void})=>void
  renderButton: (target: HTMLElement,options:{theme:string;size:string})=>void
}
declare global { interface Window { google?: { accounts?: { id?: IdentityApi } } } }

export default function GoogleSignIn({onCredential,onError}:{onCredential:(value:string)=>void;onError:()=>void}) {
  const root=useRef<HTMLDivElement>(null)
  const callbacks=useRef({onCredential,onError})
  callbacks.current={onCredential,onError}
  const client=import.meta.env.VITE_GOOGLE_CLIENT_ID
  useEffect(()=>{
    if(!client) return
    let active=true
    function render() {
      const id=window.google?.accounts?.id
      if(!active||!id||!root.current) return
      id.initialize({client_id:client,callback:r=>{if(active) callbacks.current.onCredential(r.credential)}})
      id.renderButton(root.current,{theme:'outline',size:'large'})
    }
    if(window.google?.accounts?.id) {render();return ()=>{active=false}}
    const script=document.createElement('script')
    script.src='https://accounts.google.com/gsi/client'
    script.async=true
    script.onload=render
    script.onerror=()=>{if(active) callbacks.current.onError()}
    document.head.appendChild(script)
    return ()=>{active=false;script.remove()}
  },[client])
  return client?<div ref={root} aria-label="Google sign-in"/>:null
}
