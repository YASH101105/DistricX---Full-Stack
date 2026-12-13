import { useEffect, useState, type FormEvent } from 'react'
import GoogleSignIn from './GoogleSignIn'
import { api, remember, restore } from './accountClient'

const modes = {login:'Sign in',register:'Create account',verify:'Verify email',resend:'Resend verification code',forgot:'Request password reset',reset:'Reset password'}
type Mode = keyof typeof modes
type Profile = {email:string; display_name:string; category:string|null; marketing:boolean; favouriteCities:string[]; role:string}
type Session = {id:string;created_at:string;expires_at:string}
const cities = ['delhi','noida','greater-noida','gurugram','mumbai','bengaluru','hyderabad','pune','kolkata','lucknow','chennai','ahmedabad','jaipur','chandigarh','kochi','indore','surat','bhopal','nagpur','coimbatore']

export default function Account() {
  const [mode,setMode] = useState<Mode>('login')
  const [profile,setProfile] = useState<Profile|null>(null)
  const [sessions,setSessions] = useState<Session[]>([])
  const [busy,setBusy] = useState(true)
  const [message,setMessage] = useState('')
  async function load() {
    const [p,s] = await Promise.all([api('/me'),api('/me/sessions')])
    setProfile(await p.json()); setSessions(await s.json())
  }
  async function act(work: () => Promise<void>) {
    setBusy(true); setMessage('')
    try { await work() } catch(e) { setMessage(e instanceof Error ? e.message : 'Connection unavailable.') }
    finally { setBusy(false) }
  }
  useEffect(() => { void act(async () => { if(await restore()) await load() }) },[])
  function switchMode(value: Mode) { setMode(value); setMessage('') }
  function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const body=Object.fromEntries(new FormData(e.currentTarget))
    void act(async () => {
      const res=await api('/auth/'+mode,'POST',body)
      if(mode==='login') { remember((await res.json()).accessToken); await load(); return }
      if(mode==='register'||mode==='resend') {setMode('verify');setMessage('Check your mailbox for a verification code.');return}
      if(mode==='forgot') {setMode('reset');setMessage('If your account is eligible, a reset code is in your mailbox.');return}
      setMode('login');setMessage(mode==='verify'?'Email verified. You can sign in.':'Password updated. Sign in again.')
    })
  }
  function save(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const data=new FormData(e.currentTarget)
    void act(async () => {
      await api('/me','PUT',{displayName:data.get('displayName'),category:data.get('category')||null,
        marketing:data.has('marketing'),favouriteCities:data.getAll('city')})
      await load();setMessage('Preferences saved.')
    })
  }
  return <><header className="dx-secondary-head"><a className="dx-home-link" href="/" aria-label="DistrictX home">district<span>x</span></a><a href="/">Explore DistrictX</a></header><main className="account">
    <h1>{profile?'Your account':modes[mode]}</h1>
    <p role="status" aria-live="polite">{message || (busy?'Connecting…':'')}</p>
    {profile ? <>
      <p><a href="/bookings">My bookings, demo gift card & notifications</a></p><p><a href="/saved">Saved experiences & recommendations</a></p>{['CINEMA_MANAGER','EVENT_ORGANIZER','RESTAURANT_MANAGER','SPORTS_VENUE_MANAGER','ADMIN','SUPER_ADMIN'].includes(profile.role)&&<p><a href="/reports">Booking & refund reports</a></p>}<p>{profile.email} · {profile.role}</p>{['CINEMA_MANAGER','EVENT_ORGANIZER','RESTAURANT_MANAGER','SPORTS_VENUE_MANAGER'].includes(profile.role)&&<p><a href="/business">Business dashboard</a></p>}{['ADMIN','SUPER_ADMIN','SUPPORT_AGENT'].includes(profile.role)&&<p><a href="/operations">Admin & support dashboard</a></p>}{profile.role==='TICKET_VERIFIER'&&<p><a href="/verify-ticket">Verify demo tickets</a></p>}{profile.role==='CINEMA_MANAGER'&&<p><a href="/cinema-manager">Manage auditorium photos and 360° tours</a></p>}
      <form onSubmit={save}><label>Display name<input name="displayName" defaultValue={profile.display_name} maxLength={80} required/></label>
        <label>Preferred category<select name="category" defaultValue={profile.category||''}><option value="">All categories</option>{['MOVIES','EVENTS','DINING','SPORTS'].map(c=><option key={c}>{c}</option>)}</select></label>
        <fieldset><legend>Favourite cities</legend>{cities.map(c=><label key={c}><input name="city" value={c} type="checkbox" defaultChecked={profile.favouriteCities.includes(c)}/>{c.replaceAll('-',' ')}</label>)}</fieldset>
        <label><input name="marketing" type="checkbox" defaultChecked={profile.marketing}/>Receive offers</label>
        <button disabled={busy}>Save preferences</button></form>
      <h2>Active sessions</h2>{sessions.map(s=><p key={s.id}>Started {new Date(s.created_at).toLocaleString()} <button disabled={busy} onClick={()=>void act(async()=>{
        await api('/me/sessions/'+s.id,'DELETE')
        if(await restore()) await load(); else {setProfile(null);setMode('login')}
      })}>Revoke</button></p>)}
      <button disabled={busy} onClick={()=>void act(async()=>{await api('/auth/logout','POST');remember('');setProfile(null);setMode('login')})}>Sign out</button>
      <details><summary>Delete account</summary><form onSubmit={e=>{
        e.preventDefault(); const password=new FormData(e.currentTarget).get('password')
        void act(async()=>{await api('/me','DELETE',{password});remember('');setProfile(null);setMode('login');setMessage('Account deleted.')})
      }}><label>Confirm your password<input name="password" type="password" autoComplete="current-password" required/></label>
      <button disabled={busy}>Permanently delete my account</button></form></details>
    </> : <>
      <form key={mode} onSubmit={submit}>
        {mode==='register'&&<label>Display name<input name="displayName" autoComplete="nickname" required maxLength={80}/></label>}
        {['login','register','forgot','resend'].includes(mode)&&<label>Email<input type="email" name="email" autoComplete="email" required maxLength={254}/></label>}
        {['verify','reset'].includes(mode)&&<label>Email code<input name="token" autoComplete="one-time-code" required maxLength={128}/></label>}
        {['login','register','reset'].includes(mode)&&<label>Password<input type="password" name="password" autoComplete={mode==='login'?'current-password':'new-password'} minLength={mode==='login'?1:12} maxLength={72} required/></label>}
        <button disabled={busy}>{modes[mode]}</button>
      </form>
      {mode==='login'&&<GoogleSignIn onError={()=>setMessage('Google sign-in is unavailable. You can use email.')}
        onCredential={credential=>void act(async()=>{
          const res=await api('/auth/google','POST',{credential})
          remember((await res.json()).accessToken);await load()
        })}/>}
      <nav aria-label="Account options">{(mode==='login'?['register','forgot','verify']:mode==='verify'?['resend','login']:['login']).map(k=>
        <button key={k} disabled={busy} onClick={()=>switchMode(k as Mode)}>{modes[k as Mode]}</button>)}</nav>
    </>}
  </main></>
}
