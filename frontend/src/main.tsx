import { lazy, Suspense } from 'react'
const Business=lazy(()=>import('./Business'))
const Operations=lazy(()=>import('./Operations'))
const Verifier=lazy(()=>import('./Verifier'))
const Bookings=lazy(()=>import('./Bookings'))
const Discovery=lazy(()=>import('./Discovery'))
const CinemaMediaManager=lazy(()=>import('./CinemaMediaManager'))
import Account from './Account'
import { useEffect, useState } from 'react'
import { createRoot } from 'react-dom/client'
import './style.css'

function ServiceStatus() {
  const [state, setState] = useState<'checking' | 'online' | 'offline'>('checking')
  const [attempt, setAttempt] = useState(0)
  useEffect(() => {
    const controller = new AbortController()
    const timer = setTimeout(() => controller.abort(), 8000)
    let active = true
    async function check() {
      try {
        const response = await fetch('/api/v1/health', {signal: controller.signal, cache: 'no-store'})
        const data = await response.json()
        if (active) setState(response.ok && data.status === 'UP' ? 'online' : 'offline')
      } catch {
        if (active) setState('offline')
      } finally {
        clearTimeout(timer)
      }
    }
    void check()
    return () => { active = false; controller.abort(); clearTimeout(timer) }
  }, [attempt])
  const message = { checking: 'Checking the connection…', online: 'API and database connected', offline: 'Connection unavailable' }[state]
  return <><header className="dx-secondary-head"><a className="dx-home-link" href="/" aria-label="DistrictX home">district<span>x</span></a><a href="/account">Account</a></header><main>
    <p className="eyebrow">Developer preview</p><h1>Service status</h1>
    <section aria-label="Service connection"><div><p className="label">Booking platform</p>
    <p role="status" className="status" data-state={state}>{message}</p></div>
    <button disabled={state === 'checking'} onClick={() => { setState('checking'); setAttempt(n => n + 1) }}>Check again</button></section>
    </main></>
}
const Saved=lazy(()=>import('./SavedExperiences'))
const Reports=lazy(()=>import('./Reports'))
function NotFound(){
  return <main><p className="eyebrow">DistrictX · 404</p><h1>Page not found</h1><a href="/">Explore your city</a></main>
}
const routes:Record<string,[string,React.ComponentType]>={
  '/':['Explore',Discovery], '/account':['Account',Account], '/status':['Service status',ServiceStatus],
  '/business':['Business',Business], '/operations':['Admin and support',Operations],
  '/verify-ticket':['Ticket verification',Verifier], '/bookings':['My bookings',Bookings],
  '/cinema-manager':['Cinema media',CinemaMediaManager], '/saved':['Your picks',Saved], '/reports':['Reports',Reports]
}
const [title,Page]=routes[location.pathname.replace(/\/+$/,'')||'/']??['Page not found',NotFound]
document.title='DistrictX · '+title
createRoot(document.getElementById('root')!).render(<Suspense fallback={<p role="status">Loading…</p>}><Page/></Suspense>)
