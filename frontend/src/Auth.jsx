import { useState } from 'react'
import { ArrowRight, Eye, EyeOff, Globe2, LockKeyhole, Mail, UserRound } from 'lucide-react'
import { Brand, Skyline } from './Brand'
import { login, request } from './api'

export default function Auth({ enabled, onLogin, reason }) {
  const [register, setRegister] = useState(false)
  const [visible, setVisible] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState(reason)

  async function submit(event) {
    event.preventDefault()
    const fields = Object.fromEntries(new FormData(event.currentTarget))
    fields.email = fields.email.trim()
    setBusy(true)
    setError('')
    try {
      if (register) await request('/auth/signup', 'POST', fields)
      onLogin(await login(fields.email, fields.password))
    } catch (e) { setError(e.message) }
    finally { setBusy(false) }
  }

  return <div className="auth">
    <aside className="illustration"><Skyline/><Brand/>
      <div className="signature">Stellar Solutions</div>
    </aside>
    <main className="access">
      <div className="access-inner">
        <Brand/>
        <h1>{register ? 'Kreiraj nalog' : 'Prijava'}</h1>
        <p>{register ? 'Napravi svoj prvi sajt u Stellar CMS-u.' : 'Upravljaj sadržajem svojih sajtova.'}</p>
        <form onSubmit={submit} key={String(register)}>
          {register && <label>Ime i prezime<span className="input-icon"><UserRound/>
            <input required maxLength={80} autoComplete="name" name="displayName" placeholder="Ime i prezime"/></span></label>}
          <label>E-mail adresa<span className="input-icon"><Mail/>
            <input name="email" type="email" required maxLength={254} autoComplete="email" placeholder="ime@kompanija.me"/></span></label>
          <label>Lozinka<span className="input-icon"><LockKeyhole/>
            <input name="password" className="password" type={visible ? 'text' : 'password'} required
              minLength={register ? 12 : 1} maxLength={128} autoComplete={register ? 'new-password' : 'current-password'}
              placeholder={register ? 'Najmanje 12 znakova' : 'Unesi lozinku'}/>
            <button type="button" className="icon eye" aria-label={visible ? 'Sakrij lozinku' : 'Prikaži lozinku'}
              onClick={() => setVisible(!visible)}>{visible ? <EyeOff/> : <Eye/>}</button>
          </span></label>
          {register && <label>Naziv sajta<span className="input-icon"><Globe2/>
            <input name="siteName" required maxLength={100} placeholder="Stellar Solutions"/></span></label>}
          {error && <p role="alert">{error}</p>}
          <button className="primary" disabled={busy}>{busy ? 'Sačekaj…' : register ? 'Kreiraj nalog' : 'Prijavi se'}<ArrowRight/></button>
        </form>
        {enabled && <div className="switch-auth">{register ? 'Već imaš nalog?' : 'Nemaš nalog?'}{' '}
          <button className="link" disabled={busy} onClick={() => { setRegister(!register); setVisible(false); setError('') }}>
            {register ? 'Prijavi se' : 'Registruj se'}
          </button>
        </div>}
      </div>
    </main>
  </div>
}
