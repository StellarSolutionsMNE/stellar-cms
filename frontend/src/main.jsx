import { useEffect, useState } from 'react'
import { createRoot } from 'react-dom/client'
import { Braces, Check, ChevronDown, Files, Globe2, LogOut, Plus, UsersRound } from 'lucide-react'
import '@fontsource-variable/inter'
import '@fontsource-variable/manrope'
import './style.css'
import { request, session } from './api'
import { initials } from './utils'
import { Brand } from './Brand'
import { AddForm, Dialog } from './Common'
import Auth from './Auth'
import Pages from './Pages'
import { Members, Integrations } from './Settings'

const sections = [
  ['pages', 'Stranice', Files],
  ['members', 'Članovi', UsersRound],
  ['keys', 'Integracije', Braces]
]

function Dashboard({ profile, setProfile, signOut }) {
  const [siteId, setSiteId] = useState(profile.sites[0].id)
  const [section, setSection] = useState('pages')
  const [switching, setSwitching] = useState(false)
  const [toast, setToast] = useState(null)
  const site = profile.sites.find(item => item.id === siteId)
  const owner = site.role === 'OWNER'
  const notify = message => setToast({message})
  useEffect(() => {
    if (!toast) return
    const timer = window.setTimeout(() => setToast(null), 3200)
    return () => clearTimeout(timer)
  }, [toast])
  useEffect(() => {
    document.title = site.name + ' · Stellar CMS'
    return () => { document.title = 'Stellar CMS' }
  }, [site.name])

  function changeSite(id) {
    setSiteId(id)
    setSection('pages')
    setSwitching(false)
  }
  async function addSite(name) {
    const newSite = await request('/sites', 'POST', {name})
    setProfile({...profile, sites: [...profile.sites, newSite]})
    changeSite(newSite.id)
    notify('Sajt je kreiran.')
  }
  const props = { base: '/sites/' + siteId, owner, notify }
  return <div className="workspace">
    <aside className="sidebar">
      <Brand/>
      <button className="picker" onClick={() => setSwitching(true)} aria-label={'Promijeni sajt, ' + site.name}>
        <span className="tile"><Globe2/></span>
        <span className="truncate">{site.name}<small>{owner ? 'Vlasnik' : 'Urednik'}</small></span>
        <ChevronDown/>
      </button>
      <nav aria-label="Glavni meni">
        {sections.filter(([id]) => owner || id === 'pages').map(([id, name, Icon]) =>
          <button key={id} aria-current={id === section ? 'page' : undefined}
            onClick={() => setSection(id)}><Icon/>{name}</button>)}
      </nav>
      <div className="account">
        <span className="avatar">{initials(profile.user.displayName)}</span>
        <span className="truncate">{profile.user.displayName}<small>{profile.user.email}</small></span>
        <button className="icon" title="Odjavi se" aria-label="Odjavi se" onClick={signOut}><LogOut/></button>
      </div>
    </aside>
    <main className="workspace-main" key={siteId}>
      {section === 'pages' && <Pages {...props}/>}
      {section === 'members' && <Members {...props}/>}
      {section === 'keys' && <Integrations {...props}/>}
    </main>
    {switching && <Dialog title="Moji sajtovi" close={() => setSwitching(false)}>
      <div className="site-list">
        {profile.sites.map(item =>
          <button type="button" key={item.id} onClick={() => changeSite(item.id)}>
            <Globe2/><span className="truncate">{item.name}</span>
            {item.id === siteId && <Check/>}
          </button>)}
      </div>
      <AddForm label="Naziv novog sajta" maxLength={100} placeholder="Moj sajt" submit={addSite}
        action={<><Plus/>Kreiraj</>}/>
    </Dialog>}
    {toast && <div className="toast" role="status"><Check/>{toast.message}</div>}
  </div>
}

function App() {
  const [profile, setProfile] = useState(null)
  const [enabled, setEnabled] = useState(null)
  const [error, setError] = useState('')
  const [reason, setReason] = useState('')

  async function start() {
    try {
      const data = await session()
      if (data.signedIn) setProfile(await request('/auth/me'))
      setEnabled(data.signupEnabled)
    } catch (e) { setError(e.message) }
  }
  useEffect(() => {
    const expired = () => {
      setReason('Sesija je istekla. Prijavi se ponovo.')
      setProfile(null)
    }
    window.addEventListener('session-expired', expired)
    start()
    return () => window.removeEventListener('session-expired', expired)
  }, [])
  async function signOut() {
    try {
      await request('/auth/logout', 'POST')
      setReason('')
      setProfile(null)
      setEnabled(null)
      await start()
    } catch (e) { setError(e.message) }
  }
  if (error) return <main className="loading"><Brand/><p role="alert">{error}</p>
    <button className="secondary" onClick={() => window.location.reload()}>Pokušaj ponovo</button></main>
  if (enabled === null) return <main className="loading"><Brand/><p>Učitavam…</p></main>
  return profile ? <Dashboard profile={profile} setProfile={setProfile} signOut={signOut}/>
    : <Auth enabled={enabled} onLogin={setProfile} reason={reason}/>
}

createRoot(document.getElementById('root')).render(<App/>)
